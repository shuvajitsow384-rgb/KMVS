package com.example.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of the local Firebase Spark quota circuit breaker and daily background write budget.
 */
data class QuotaCircuitState(
    val isQuotaPaused: Boolean = false,
    val pausedUntilMillis: Long = 0L,
    val lastQuotaError: String? = null,
    val billingDayKey: String = "",
    val dailyBackgroundWritesUsed: Int = 0,
    val dailyBackgroundWriteBudget: Int = QuotaBudgetEngine.DEFAULT_DAILY_BACKGROUND_WRITE_BUDGET,
    val lastChunkSummary: String? = null,
    val remainingPendingAfterLastRun: Int = 0
) {
    val remainingDailyBackgroundWrites: Int
        get() = (dailyBackgroundWriteBudget - dailyBackgroundWritesUsed).coerceAtLeast(0)

    val isDailyBudgetReached: Boolean
        get() = remainingDailyBackgroundWrites <= 0
}

/**
 * Pure Kotlin state-transition engine for Spark daily quota protection and round-robin
 * multi-collection batch planning. Kept framework-free for deterministic JVM unit tests.
 */
object QuotaBudgetEngine {

    /**
     * Per-device daily background backlog catch-up allowance (out of Spark's 20,000 writes/day
     * project-wide limit). Even with phone + tablet syncing on the same day (11,000 writes),
     * 9,000 writes/day remain reserved for live POS billing, stock edits, and Khata updates.
     */
    const val DEFAULT_DAILY_BACKGROUND_WRITE_BUDGET = 5_500

    /**
     * Number of items taken per collection per round when interleaving pending records across
     * all collections so Products, Batches, Customers, POS Bills, Ledger, Purchases, Expenses,
     * Returns, Stock-Out, and Suppliers advance together in small batches.
     */
    const val DEFAULT_INTERLEAVE_SLICE = 15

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
     * Partitions a sequence of weighted operations into Firestore-safe chunks bounded by
     * [maxOpsPerBatch], [maxBytesPerBatch], and an overall [remainingWriteBudget].
     * Returns `(chunks, truncatedByBudget)`.
     */
    fun <T> chunkWithWriteBudget(
        items: List<T>,
        remainingWriteBudget: Int,
        opsOf: (T) -> Int = { 1 },
        bytesOf: (T) -> Int = { TransferBatchPolicy.BASE_DOC_OVERHEAD_BYTES },
        maxOpsPerBatch: Int = TransferBatchPolicy.TRANSFER_MAX_BATCH_OPS,
        maxBytesPerBatch: Int = TransferBatchPolicy.TRANSFER_MAX_BATCH_BYTES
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
                // Allow at least one single atomic unit if nothing has been scheduled yet and
                // remaining budget is positive (e.g. a customer with a share link = 2 ops)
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
 * Persistent Android coordinator for Firebase Spark daily quota pausing, daily write-budget
 * accounting, and one-time historical pull watermarks.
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
    private var initialized = false

    private val _state = MutableStateFlow(QuotaCircuitState())
    val state: StateFlow<QuotaCircuitState> = _state.asStateFlow()

    fun init(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val loaded = QuotaCircuitState(
                isQuotaPaused = prefs.getBoolean(KEY_IS_PAUSED, false),
                pausedUntilMillis = prefs.getLong(KEY_PAUSED_UNTIL_MS, 0L),
                lastQuotaError = prefs.getString(KEY_LAST_ERROR, null),
                billingDayKey = prefs.getString(KEY_BILLING_DAY, "") ?: "",
                dailyBackgroundWritesUsed = prefs.getInt(KEY_WRITES_USED, 0),
                lastChunkSummary = prefs.getString(KEY_LAST_CHUNK_SUMMARY, null),
                remainingPendingAfterLastRun = prefs.getInt(KEY_REMAINING_PENDING, 0)
            )
            val normalized = QuotaBudgetEngine.normalizeForNow(loaded, nowMillis)
            _state.value = normalized
            persistLocked(context, normalized)
            initialized = true
        }
    }

    private fun ensureInitLocked(context: Context, nowMillis: Long): QuotaCircuitState {
        if (!initialized) {
            init(context, nowMillis)
        }
        val normalized = QuotaBudgetEngine.normalizeForNow(_state.value, nowMillis)
        if (normalized != _state.value) {
            _state.value = normalized
            persistLocked(context, normalized)
        }
        return normalized
    }

    private fun persistLocked(context: Context, state: QuotaCircuitState) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_IS_PAUSED, state.isQuotaPaused)
            .putLong(KEY_PAUSED_UNTIL_MS, state.pausedUntilMillis)
            .putString(KEY_LAST_ERROR, state.lastQuotaError)
            .putString(KEY_BILLING_DAY, state.billingDayKey)
            .putInt(KEY_WRITES_USED, state.dailyBackgroundWritesUsed)
            .putString(KEY_LAST_CHUNK_SUMMARY, state.lastChunkSummary)
            .putInt(KEY_REMAINING_PENDING, state.remainingPendingAfterLastRun)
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
        return currentState(context, nowMillis).remainingDailyBackgroundWrites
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
            persistLocked(context, updated)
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
            persistLocked(context, updated)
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
            persistLocked(context, updated)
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
            persistLocked(context, updated)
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
