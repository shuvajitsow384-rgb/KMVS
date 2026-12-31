package com.example.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of the local Firebase Spark quota circuit breaker and daily write telemetry.
 * Writes are no longer throttled by an artificial client cap; instead batches are paced
 * cleanly (~40 ops / ~320 KB with short inter-batch pauses) and only pause on real server
 * `RESOURCE_EXHAUSTED` / HTTP 429 / billing responses.
 */
data class QuotaCircuitState(
    val isQuotaPaused: Boolean = false,
    val pausedUntilMillis: Long = 0L,
    val lastQuotaError: String? = null,
    val billingDayKey: String = "",
    val dailyBackgroundWritesUsed: Int = 0,
    val dailyBackgroundWriteBudget: Int = QuotaBudgetEngine.DEFAULT_DAILY_BACKGROUND_WRITE_BUDGET,
    val lastChunkSummary: String? = null,
    val remainingPendingAfterLastRun: Int = 0,
    val scopeKey: String = ""
) {
    val remainingDailyBackgroundWrites: Int
        get() = Int.MAX_VALUE

    val isDailyBudgetReached: Boolean
        get() = false
}

/**
 * Pure Kotlin state-transition engine for Spark server-error quota pausing, DB-scoped write
 * telemetry, and round-robin multi-collection batch planning. Kept framework-free for JVM tests.
 */
object QuotaBudgetEngine {

    /**
     * Client-side daily write cap has been retired; kept as [Int.MAX_VALUE] for binary/test
     * compatibility while actual uploads rely on batch pacing + real server quota responses.
     */
    const val DEFAULT_DAILY_BACKGROUND_WRITE_BUDGET = Int.MAX_VALUE

    /**
     * Number of items taken per collection per round when interleaving pending records across
     * all collections so Products, Batches, Customers, POS Bills, Ledger, Purchases, Expenses,
     * Returns, Stock-Out, and Suppliers advance together in small batches.
     */
    const val DEFAULT_INTERLEAVE_SLICE = 15

    fun buildScopeKey(projectId: String, databaseId: String): String {
        val proj = projectId.trim().ifBlank { "default_project" }
        val db = databaseId.trim().ifBlank { "(default)" }
        return "$proj|$db"
    }

    fun normalizeForNow(
        state: QuotaCircuitState,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        val todayKey = QuotaResetCalculator.pacificBillingDayKey(nowMillis)
        val resetPause = state.isQuotaPaused && state.pausedUntilMillis > 0L && nowMillis >= state.pausedUntilMillis
        val rolledOverDay = state.billingDayKey.isNotBlank() && state.billingDayKey != todayKey
        return state.copy(
            isQuotaPaused = if (resetPause) false else state.isQuotaPaused,
            pausedUntilMillis = if (resetPause) 0L else state.pausedUntilMillis,
            lastQuotaError = if (resetPause) null else state.lastQuotaError,
            billingDayKey = todayKey,
            dailyBackgroundWritesUsed = if (rolledOverDay) 0 else state.dailyBackgroundWritesUsed.coerceAtLeast(0),
            lastChunkSummary = if (rolledOverDay || resetPause) null else state.lastChunkSummary
        )
    }

    fun tripQuotaPause(
        state: QuotaCircuitState,
        rawError: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        val normalized = normalizeForNow(state, nowMillis)
        val nextReset = QuotaResetCalculator.computeNextReset(nowMillis)
        return normalized.copy(
            isQuotaPaused = true,
            pausedUntilMillis = nextReset.resetAtMillis,
            lastQuotaError = rawError?.trim()?.take(320).takeIf { !it.isNullOrBlank() }
                ?: "RESOURCE_EXHAUSTED: Quota limit exceeded."
        )
    }

    fun clearQuotaPause(
        state: QuotaCircuitState,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        val normalized = normalizeForNow(state, nowMillis)
        return normalized.copy(
            isQuotaPaused = false,
            pausedUntilMillis = 0L,
            lastQuotaError = null
        )
    }

    fun recordWrites(
        state: QuotaCircuitState,
        writesCommitted: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        val normalized = normalizeForNow(state, nowMillis)
        val delta = writesCommitted.coerceAtLeast(0)
        return normalized.copy(
            dailyBackgroundWritesUsed = normalized.dailyBackgroundWritesUsed + delta
        )
    }

    /**
     * Interleaves queues from multiple collections in small slices so all collections progress
     * together instead of one large collection (e.g., 3,442 historical POS bills) starving
     * smaller collections (Products, Batches, Customers, Ledger, Suppliers, Expenses).
     */
    fun <T> interleaveRoundRobin(
        buckets: List<List<T>>,
        slicePerBucket: Int = DEFAULT_INTERLEAVE_SLICE
    ): List<T> {
        val safeSlice = slicePerBucket.coerceAtLeast(1)
        val indices = IntArray(buckets.size)
        val total = buckets.sumOf { it.size }
        val result = ArrayList<T>(total)
        var progressed = true
        while (progressed) {
            progressed = false
            for (bIdx in buckets.indices) {
                val list = buckets[bIdx]
                val start = indices[bIdx]
                if (start < list.size) {
                    val end = (start + safeSlice).coerceAtMost(list.size)
                    for (i in start until end) {
                        result.add(list[i])
                    }
                    indices[bIdx] = end
                    progressed = true
                }
            }
        }
        return result
    }

    /**
     * Partitions a sequence of weighted operations into Firestore-safe paced batches bounded by
     * [maxOpsPerBatch], [maxBytesPerBatch], and optional [remainingWriteBudget].
     * Returns `(chunks, truncatedByBudget)`.
     */
    fun <T> chunkWithWriteBudget(
        items: List<T>,
        remainingWriteBudget: Int = Int.MAX_VALUE,
        opsOf: (T) -> Int = { 1 },
        bytesOf: (T) -> Int = { TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES },
        maxOpsPerBatch: Int = TransferBatchPolicy.PACED_BATCH_MAX_OPS,
        maxBytesPerBatch: Int = TransferBatchPolicy.PACED_BATCH_MAX_BYTES
    ): Pair<List<List<T>>, Boolean> {
        if (items.isEmpty()) return emptyList<List<T>>() to false
        if (remainingWriteBudget <= 0) return emptyList<List<T>>() to true

        val safeMaxOps = maxOpsPerBatch.coerceAtLeast(1)
        val safeMaxBytes = maxBytesPerBatch.coerceAtLeast(TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES)

        val chunks = mutableListOf<List<T>>()
        var current = mutableListOf<T>()
        var currentOps = 0
        var currentBytes = 0
        var totalUsedOps = 0
        var truncated = false

        for (item in items) {
            val itemOps = opsOf(item).coerceAtLeast(1)
            val itemBytes = bytesOf(item).coerceAtLeast(TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES)

            if (totalUsedOps + itemOps > remainingWriteBudget) {
                if (totalUsedOps == 0 && remainingWriteBudget > 0 && itemOps <= safeMaxOps) {
                    // fall through to schedule this single unit
                } else {
                    truncated = true
                    break
                }
            }

            val wouldExceedChunk = current.isNotEmpty() &&
                (currentOps + itemOps > safeMaxOps || currentBytes + itemBytes > safeMaxBytes)
            if (wouldExceedChunk) {
                chunks.add(current)
                current = mutableListOf()
                currentOps = 0
                currentBytes = 0
            }

            current.add(item)
            currentOps += itemOps
            currentBytes += itemBytes
            totalUsedOps += itemOps
        }

        if (current.isNotEmpty()) {
            chunks.add(current)
        }
        return chunks to truncated
    }
}

/**
 * Persistent Android coordinator for real Firebase Spark quota pausing, `(projectId, databaseId)`-scoped
 * write telemetry, and one-time historical pull watermarks.
 */
object QuotaCircuitBreaker {

    private const val PREFS_NAME = "amar_dukan_quota_circuit_prefs"
    private const val KEY_IS_PAUSED = "is_quota_paused"
    private const val KEY_PAUSED_UNTIL_MS = "quota_paused_until_ms"
    private const val KEY_LAST_ERROR = "quota_last_error"
    private const val KEY_BILLING_DAY = "quota_billing_day_key"
    private const val KEY_WRITES_USED = "quota_daily_bg_writes_used"
    private const val KEY_LAST_CHUNK_SUMMARY = "quota_last_chunk_summary"
    private const val KEY_REMAINING_PENDING = "quota_remaining_pending"
    private const val KEY_HIST_CATCHUP_PREFIX = "hist_catchup_done_"

    private val lock = Any()
    @Volatile
    private var initializedScopeKey: String? = null

    private val _state = MutableStateFlow(QuotaCircuitState())
    val state: StateFlow<QuotaCircuitState> = _state.asStateFlow()

    private fun resolveActiveScopeKey(context: Context): String {
        val projectId = runCatching {
            com.example.data.firestore.FirestoreProvider.getConnectedProjectId()
        }.getOrDefault("kmvs-49221")
        val databaseId = runCatching {
            com.example.data.firestore.FirestoreProvider.resolveDatabaseId(context)
        }.getOrDefault("(default)")
        return QuotaBudgetEngine.buildScopeKey(projectId, databaseId)
    }

    private fun scopedKey(baseKey: String, scopeKey: String): String {
        val clean = scopeKey.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${baseKey}__${clean}"
    }

    fun init(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val activeScope = resolveActiveScopeKey(context)
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val loaded = QuotaCircuitState(
                isQuotaPaused = prefs.getBoolean(scopedKey(KEY_IS_PAUSED, activeScope), false),
                pausedUntilMillis = prefs.getLong(scopedKey(KEY_PAUSED_UNTIL_MS, activeScope), 0L),
                lastQuotaError = prefs.getString(scopedKey(KEY_LAST_ERROR, activeScope), null),
                billingDayKey = prefs.getString(scopedKey(KEY_BILLING_DAY, activeScope), "") ?: "",
                dailyBackgroundWritesUsed = prefs.getInt(scopedKey(KEY_WRITES_USED, activeScope), 0),
                lastChunkSummary = prefs.getString(scopedKey(KEY_LAST_CHUNK_SUMMARY, activeScope), null),
                remainingPendingAfterLastRun = prefs.getInt(scopedKey(KEY_REMAINING_PENDING, activeScope), 0),
                scopeKey = activeScope
            )
            val normalized = QuotaBudgetEngine.normalizeForNow(loaded, nowMillis)
            _state.value = normalized
            persistLocked(context, normalized, activeScope)
            initializedScopeKey = activeScope
        }
    }

    private fun ensureInitLocked(context: Context, nowMillis: Long): QuotaCircuitState {
        val activeScope = resolveActiveScopeKey(context)
        if (initializedScopeKey != activeScope) {
            init(context, nowMillis)
        }
        val normalized = QuotaBudgetEngine.normalizeForNow(_state.value, nowMillis)
        if (normalized != _state.value) {
            _state.value = normalized
            persistLocked(context, normalized, activeScope)
        }
        return normalized
    }

    private fun persistLocked(context: Context, state: QuotaCircuitState, scopeKey: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(scopedKey(KEY_IS_PAUSED, scopeKey), state.isQuotaPaused)
            .putLong(scopedKey(KEY_PAUSED_UNTIL_MS, scopeKey), state.pausedUntilMillis)
            .putString(scopedKey(KEY_LAST_ERROR, scopeKey), state.lastQuotaError)
            .putString(scopedKey(KEY_BILLING_DAY, scopeKey), state.billingDayKey)
            .putInt(scopedKey(KEY_WRITES_USED, scopeKey), state.dailyBackgroundWritesUsed)
            .putString(scopedKey(KEY_LAST_CHUNK_SUMMARY, scopeKey), state.lastChunkSummary)
            .putInt(scopedKey(KEY_REMAINING_PENDING, scopeKey), state.remainingPendingAfterLastRun)
            .apply()
    }

    fun currentState(context: Context, nowMillis: Long = System.currentTimeMillis()): QuotaCircuitState {
        synchronized(lock) {
            return ensureInitLocked(context, nowMillis)
        }
    }

    fun isQuotaPaused(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return currentState(context, nowMillis).isQuotaPaused
    }

    fun remainingDailyBackgroundWrites(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        currentState(context, nowMillis)
        return Int.MAX_VALUE
    }

    fun tripOnQuotaError(
        context: Context,
        rawError: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = QuotaBudgetEngine.tripQuotaPause(current, rawError, nowMillis)
            _state.value = updated
            persistLocked(context, updated, updated.scopeKey.ifBlank { resolveActiveScopeKey(context) })
            return updated
        }
    }

    fun clearQuotaPause(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = QuotaBudgetEngine.clearQuotaPause(current, nowMillis)
            _state.value = updated
            persistLocked(context, updated, updated.scopeKey.ifBlank { resolveActiveScopeKey(context) })
            return updated
        }
    }

    fun recordBackgroundWrites(
        context: Context,
        writesCommitted: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        if (writesCommitted <= 0) return currentState(context, nowMillis)
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = QuotaBudgetEngine.recordWrites(current, writesCommitted, nowMillis)
            _state.value = updated
            persistLocked(context, updated, updated.scopeKey.ifBlank { resolveActiveScopeKey(context) })
            return updated
        }
    }

    fun recordChunkRunSummary(
        context: Context,
        summary: String?,
        remainingPending: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaCircuitState {
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = current.copy(
                lastChunkSummary = summary,
                remainingPendingAfterLastRun = remainingPending.coerceAtLeast(0)
            )
            _state.value = updated
            persistLocked(context, updated, updated.scopeKey.ifBlank { resolveActiveScopeKey(context) })
            return updated
        }
    }

    fun isHistoricalCatchUpDone(context: Context, accountDbKey: String): Boolean {
        if (accountDbKey.isBlank()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean("$KEY_HIST_CATCHUP_PREFIX$accountDbKey", false)
    }

    fun markHistoricalCatchUpDone(context: Context, accountDbKey: String) {
        if (accountDbKey.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean("$KEY_HIST_CATCHUP_PREFIX$accountDbKey", true).apply()
    }

    fun clearHistoricalCatchUpWatermarks(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (key in prefs.all.keys) {
            if (key.startsWith(KEY_HIST_CATCHUP_PREFIX)) {
                editor.remove(key)
            }
        }
        editor.apply()
    }
}
