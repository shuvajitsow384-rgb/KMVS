package com.example.util

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.AggregateQuery
import com.google.firebase.firestore.AggregateQuerySnapshot
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit reason explaining why one or more Firestore snapshot listeners were started or restarted.
 */
enum class ListenerRestartReason(val label: String) {
    APP_START("app start"),
    RESUME_SYNC("Resume Sync"),
    PULL_FROM_CLOUD("Pull from Cloud"),
    AUTH_CHANGE("auth change"),
    QUOTA_ERROR_RETRY("quota-error retry"),
    RECONNECT("reconnect"),
    MANUAL_SYNC("manual sync"),
    DATA_WIPE("data wipe"),
    DATA_TRANSFER("data transfer");

    companion object {
        fun fromCodeOrLabel(raw: String?): ListenerRestartReason {
            val cleaned = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.name.equals(cleaned, ignoreCase = true) ||
                    it.label.equals(cleaned, ignoreCase = true)
            } ?: APP_START
        }
    }
}

/**
 * Per-listener read & lifecycle telemetry for the current Firebase Spark billing day and current app session.
 */
data class ListenerReadStat(
    val listenerName: String,
    val readsToday: Int = 0,
    val serverSnapshotsToday: Int = 0,
    val cacheSnapshotsToday: Int = 0,
    val startsToday: Int = 0,
    val lastRestartReason: String = "",
    val lastStartedAtMillis: Long = 0L,
    val lastReadAtMillis: Long = 0L,
    val readsSession: Int = 0,
    val startsSession: Int = 0
)

/**
 * Immutable audit record for an individual listener start / restart event.
 */
data class ListenerRestartEvent(
    val listenerName: String,
    val reason: ListenerRestartReason,
    val timestampMillis: Long,
    val detail: String = ""
)

/**
 * Snapshot of daily & per-session Firestore read telemetry, getDocument() lookup counts, and listener restarts.
 */
data class FirestoreReadTelemetryState(
    val billingDayKey: String = "",
    val totalReadsToday: Int = 0,
    val listenerReadsToday: Int = 0,
    val getDocumentLookupsToday: Int = 0,
    val getDocumentReadsToday: Int = 0,
    val queryGetLookupsToday: Int = 0,
    val queryGetReadsToday: Int = 0,
    val listenerStatsByName: Map<String, ListenerReadStat> = emptyMap(),
    val recentRestarts: List<ListenerRestartEvent> = emptyList(),
    val totalReadsSession: Int = 0,
    val listenerReadsSession: Int = 0,
    val getDocumentReadsSession: Int = 0,
    val queryGetReadsSession: Int = 0,
    val sessionStartedAtMillis: Long = 0L
) {
    /**
     * Top 5 listeners sorted by billed reads today (tie-broken by start count, then name).
     */
    val topListenersToday: List<ListenerReadStat>
        get() = listenerStatsByName.values
            .filter { it.readsToday > 0 || it.startsToday > 0 }
            .sortedWith(
                compareByDescending<ListenerReadStat> { it.readsToday }
                    .thenByDescending { it.startsToday }
                    .thenBy { it.listenerName }
            )
            .take(5)

    /**
     * All listeners active in the current app session sorted by session reads descending.
     */
    val topListenersSession: List<ListenerReadStat>
        get() = listenerStatsByName.values
            .filter { it.readsSession > 0 || it.startsSession > 0 }
            .sortedWith(
                compareByDescending<ListenerReadStat> { it.readsSession }
                    .thenByDescending { it.startsSession }
                    .thenBy { it.listenerName }
            )

    val isHighReadWarning: Boolean
        get() = totalReadsToday >= FirestoreReadTelemetryEngine.READ_WARNING_THRESHOLD ||
            totalReadsSession >= FirestoreReadTelemetryEngine.READ_WARNING_THRESHOLD

    val latestRestart: ListenerRestartEvent?
        get() = recentRestarts.firstOrNull()
}

/**
 * Pure Kotlin state-transition engine for Firestore read & listener restart telemetry.
 * Rolls over daily counters automatically at Spark daily reset (00:00 America/Los_Angeles)
 * while keeping current-session counters intact for the live process.
 */
object FirestoreReadTelemetryEngine {

    const val MAX_RECENT_RESTARTS = 60
    const val READ_WARNING_THRESHOLD = 30_000

    fun normalizeForNow(
        state: FirestoreReadTelemetryState,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val todayKey = QuotaResetCalculator.pacificBillingDayKey(nowMillis)
        val rolledOverDay = state.billingDayKey.isNotBlank() && state.billingDayKey != todayKey
        val lSession = state.listenerReadsSession.coerceAtLeast(0)
        val dSession = state.getDocumentReadsSession.coerceAtLeast(0)
        val qSession = state.queryGetReadsSession.coerceAtLeast(0)
        val totalSession = (lSession + dSession + qSession).coerceAtLeast(0)
        val sessionStart = state.sessionStartedAtMillis.takeIf { it > 0L } ?: nowMillis

        return if (rolledOverDay) {
            val sessionOnlyStats = state.listenerStatsByName
                .mapValues { (_, stat) ->
                    stat.copy(
                        readsToday = 0,
                        serverSnapshotsToday = 0,
                        cacheSnapshotsToday = 0,
                        startsToday = 0,
                        lastRestartReason = "",
                        lastStartedAtMillis = 0L,
                        lastReadAtMillis = 0L
                    )
                }
                .filterValues { it.readsSession > 0 || it.startsSession > 0 }
            FirestoreReadTelemetryState(
                billingDayKey = todayKey,
                listenerStatsByName = sessionOnlyStats,
                totalReadsSession = totalSession,
                listenerReadsSession = lSession,
                getDocumentReadsSession = dSession,
                queryGetReadsSession = qSession,
                sessionStartedAtMillis = sessionStart
            )
        } else {
            val lReads = state.listenerReadsToday.coerceAtLeast(0)
            val dReads = state.getDocumentReadsToday.coerceAtLeast(0)
            val qReads = state.queryGetReadsToday.coerceAtLeast(0)
            state.copy(
                billingDayKey = todayKey,
                totalReadsToday = (lReads + dReads + qReads).coerceAtLeast(0),
                listenerReadsToday = lReads,
                getDocumentLookupsToday = state.getDocumentLookupsToday.coerceAtLeast(0),
                getDocumentReadsToday = dReads,
                queryGetLookupsToday = state.queryGetLookupsToday.coerceAtLeast(0),
                queryGetReadsToday = qReads,
                totalReadsSession = totalSession,
                listenerReadsSession = lSession,
                getDocumentReadsSession = dSession,
                queryGetReadsSession = qSession,
                sessionStartedAtMillis = sessionStart
            )
        }
    }

    fun recordListenerRestart(
        state: FirestoreReadTelemetryState,
        listenerName: String,
        reason: ListenerRestartReason,
        detail: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val cleanName = listenerName.trim().ifBlank { "unknown_listener" }
        val normalized = normalizeForNow(state, nowMillis)
        val existing = normalized.listenerStatsByName[cleanName]
            ?: ListenerReadStat(listenerName = cleanName)
        val updatedStat = existing.copy(
            startsToday = existing.startsToday + 1,
            startsSession = existing.startsSession + 1,
            lastRestartReason = reason.label,
            lastStartedAtMillis = nowMillis
        )
        val updatedMap = normalized.listenerStatsByName.toMutableMap().apply {
            put(cleanName, updatedStat)
        }
        val event = ListenerRestartEvent(
            listenerName = cleanName,
            reason = reason,
            timestampMillis = nowMillis,
            detail = detail.trim().take(120)
        )
        val updatedRestarts = (listOf(event) + normalized.recentRestarts).take(MAX_RECENT_RESTARTS)
        return normalized.copy(
            listenerStatsByName = updatedMap,
            recentRestarts = updatedRestarts
        )
    }

    fun recordListenerSnapshot(
        state: FirestoreReadTelemetryState,
        listenerName: String,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val cleanName = listenerName.trim().ifBlank { "unknown_listener" }
        val normalized = normalizeForNow(state, nowMillis)
        val safeReads = if (isFromCache) 0 else billedReads.coerceAtLeast(0)
        val existing = normalized.listenerStatsByName[cleanName]
            ?: ListenerReadStat(listenerName = cleanName)
        val updatedStat = existing.copy(
            readsToday = existing.readsToday + safeReads,
            readsSession = existing.readsSession + safeReads,
            serverSnapshotsToday = existing.serverSnapshotsToday + if (isFromCache) 0 else 1,
            cacheSnapshotsToday = existing.cacheSnapshotsToday + if (isFromCache) 1 else 0,
            lastReadAtMillis = if (safeReads > 0) nowMillis else existing.lastReadAtMillis
        )
        val updatedMap = normalized.listenerStatsByName.toMutableMap().apply {
            put(cleanName, updatedStat)
        }
        val nextListenerReads = normalized.listenerReadsToday + safeReads
        val nextListenerSession = normalized.listenerReadsSession + safeReads
        return normalized.copy(
            totalReadsToday = nextListenerReads + normalized.getDocumentReadsToday + normalized.queryGetReadsToday,
            listenerReadsToday = nextListenerReads,
            listenerStatsByName = updatedMap,
            totalReadsSession = nextListenerSession + normalized.getDocumentReadsSession + normalized.queryGetReadsSession,
            listenerReadsSession = nextListenerSession
        )
    }

    fun recordGetDocumentLookup(
        state: FirestoreReadTelemetryState,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val normalized = normalizeForNow(state, nowMillis)
        val safeReads = if (isFromCache) 0 else billedReads.coerceAtLeast(0)
        val nextDocReads = normalized.getDocumentReadsToday + safeReads
        val nextDocSession = normalized.getDocumentReadsSession + safeReads
        return normalized.copy(
            totalReadsToday = normalized.listenerReadsToday + nextDocReads + normalized.queryGetReadsToday,
            getDocumentLookupsToday = normalized.getDocumentLookupsToday + 1,
            getDocumentReadsToday = nextDocReads,
            totalReadsSession = normalized.listenerReadsSession + nextDocSession + normalized.queryGetReadsSession,
            getDocumentReadsSession = nextDocSession
        )
    }

    fun recordQueryGet(
        state: FirestoreReadTelemetryState,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val normalized = normalizeForNow(state, nowMillis)
        val safeReads = if (isFromCache) 0 else billedReads.coerceAtLeast(0)
        val nextQueryReads = normalized.queryGetReadsToday + safeReads
        val nextQuerySession = normalized.queryGetReadsSession + safeReads
        return normalized.copy(
            totalReadsToday = normalized.listenerReadsToday + normalized.getDocumentReadsToday + nextQueryReads,
            queryGetLookupsToday = normalized.queryGetLookupsToday + 1,
            queryGetReadsToday = nextQueryReads,
            totalReadsSession = normalized.listenerReadsSession + normalized.getDocumentReadsSession + nextQuerySession,
            queryGetReadsSession = nextQuerySession
        )
    }
}

/**
 * Persistent thread-safe Android coordinator for Firestore read accounting, getDocument() lookup
 * tracking, Top-5 listener attribution, per-session tracking, and listener (re)start reason logging.
 */
object FirestoreReadTelemetry {

    const val READ_WARNING_THRESHOLD = FirestoreReadTelemetryEngine.READ_WARNING_THRESHOLD

    private const val TAG = "FirestoreTelemetry"
    private const val PREFS_NAME = "amar_dukan_firestore_read_telemetry"
    private const val KEY_BILLING_DAY = "billing_day_key"
    private const val KEY_LISTENER_READS = "listener_reads_today"
    private const val KEY_GET_DOC_LOOKUPS = "get_doc_lookups_today"
    private const val KEY_GET_DOC_READS = "get_doc_reads_today"
    private const val KEY_QUERY_LOOKUPS = "query_lookups_today"
    private const val KEY_QUERY_READS = "query_reads_today"
    private const val KEY_LISTENER_STATS_JSON = "listener_stats_json"
    private const val KEY_RECENT_RESTARTS_JSON = "recent_restarts_json"

    private val lock = Any()
    @Volatile
    private var initialized = false
    @Volatile
    private var appContextRef: Context? = null

    private val _state = MutableStateFlow(FirestoreReadTelemetryState())
    val state: StateFlow<FirestoreReadTelemetryState> = _state.asStateFlow()

    fun init(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val safeContext = context.applicationContext
        appContextRef = safeContext
        synchronized(lock) {
            if (initialized) {
                val normalized = FirestoreReadTelemetryEngine.normalizeForNow(_state.value, nowMillis)
                if (normalized != _state.value) {
                    _state.value = normalized
                    persistLocked(safeContext, normalized)
                }
                return
            }
            val prefs = safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val loaded = FirestoreReadTelemetryState(
                billingDayKey = prefs.getString(KEY_BILLING_DAY, "") ?: "",
                listenerReadsToday = prefs.getInt(KEY_LISTENER_READS, 0),
                getDocumentLookupsToday = prefs.getInt(KEY_GET_DOC_LOOKUPS, 0),
                getDocumentReadsToday = prefs.getInt(KEY_GET_DOC_READS, 0),
                queryGetLookupsToday = prefs.getInt(KEY_QUERY_LOOKUPS, 0),
                queryGetReadsToday = prefs.getInt(KEY_QUERY_READS, 0),
                listenerStatsByName = decodeStatsMap(prefs.getString(KEY_LISTENER_STATS_JSON, null)),
                recentRestarts = decodeRestartsList(prefs.getString(KEY_RECENT_RESTARTS_JSON, null)),
                sessionStartedAtMillis = nowMillis
            )
            val normalized = FirestoreReadTelemetryEngine.normalizeForNow(loaded, nowMillis)
            _state.value = normalized
            persistLocked(safeContext, normalized)
            initialized = true
        }
    }

    fun resetSession(nowMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val cur = _state.value
            val clearedStats = cur.listenerStatsByName.mapValues { (_, stat) ->
                stat.copy(readsSession = 0, startsSession = 0)
            }
            _state.value = cur.copy(
                listenerStatsByName = clearedStats,
                totalReadsSession = 0,
                listenerReadsSession = 0,
                getDocumentReadsSession = 0,
                queryGetReadsSession = 0,
                sessionStartedAtMillis = nowMillis
            )
        }
    }

    private fun ensureInitLocked(context: Context, nowMillis: Long): FirestoreReadTelemetryState {
        val safeContext = context.applicationContext
        appContextRef = safeContext
        if (!initialized) {
            init(safeContext, nowMillis)
        }
        val normalized = FirestoreReadTelemetryEngine.normalizeForNow(_state.value, nowMillis)
        if (normalized != _state.value) {
            _state.value = normalized
            persistLocked(safeContext, normalized)
        }
        return normalized
    }

    private fun persistLocked(context: Context, state: FirestoreReadTelemetryState) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_BILLING_DAY, state.billingDayKey)
            .putInt(KEY_LISTENER_READS, state.listenerReadsToday)
            .putInt(KEY_GET_DOC_LOOKUPS, state.getDocumentLookupsToday)
            .putInt(KEY_GET_DOC_READS, state.getDocumentReadsToday)
            .putInt(KEY_QUERY_LOOKUPS, state.queryGetLookupsToday)
            .putInt(KEY_QUERY_READS, state.queryGetReadsToday)
            .putString(KEY_LISTENER_STATS_JSON, encodeStatsMap(state.listenerStatsByName))
            .putString(KEY_RECENT_RESTARTS_JSON, encodeRestartsList(state.recentRestarts))
            .apply()
    }

    fun currentState(context: Context, nowMillis: Long = System.currentTimeMillis()): FirestoreReadTelemetryState {
        synchronized(lock) {
            return ensureInitLocked(context, nowMillis)
        }
    }

    fun recordListenerRestart(
        context: Context,
        listenerName: String,
        reason: ListenerRestartReason,
        detail: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val suffix = if (detail.isNotBlank()) " ($detail)" else ""
        Log.i(TAG, "Listener (re)start [$listenerName] reason=${reason.label}$suffix")
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = FirestoreReadTelemetryEngine.recordListenerRestart(
                state = current,
                listenerName = listenerName,
                reason = reason,
                detail = detail,
                nowMillis = nowMillis
            )
            _state.value = updated
            persistLocked(context, updated)
            return updated
        }
    }

    fun recordListenerSnapshot(
        context: Context,
        listenerName: String,
        docCount: Int,
        changeCount: Int,
        isInitialServerSnapshot: Boolean,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        val billedReads = when {
            isFromCache -> 0
            isInitialServerSnapshot -> docCount.coerceAtLeast(0)
            else -> changeCount.coerceAtLeast(0)
        }
        if (!isFromCache && billedReads > 0) {
            Log.d(
                TAG,
                "Listener read [$listenerName] +$billedReads reads (${if (isInitialServerSnapshot) "initial" else "delta"}, docs=$docCount, changes=$changeCount)"
            )
        }
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = FirestoreReadTelemetryEngine.recordListenerSnapshot(
                state = current,
                listenerName = listenerName,
                billedReads = billedReads,
                isFromCache = isFromCache,
                nowMillis = nowMillis
            )
            _state.value = updated
            persistLocked(context, updated)
            return updated
        }
    }

    fun recordGetDocumentLookup(
        context: Context,
        targetLabel: String,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        Log.d(
            TAG,
            "getDocument() [$targetLabel] reads=${if (isFromCache) 0 else billedReads.coerceAtLeast(0)} cache=$isFromCache"
        )
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = FirestoreReadTelemetryEngine.recordGetDocumentLookup(
                state = current,
                billedReads = billedReads,
                isFromCache = isFromCache,
                nowMillis = nowMillis
            )
            _state.value = updated
            persistLocked(context, updated)
            return updated
        }
    }

    fun recordGetDocumentLookupIfInitialized(
        targetLabel: String,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val ctx = appContextRef ?: return
        recordGetDocumentLookup(ctx, targetLabel, billedReads, isFromCache, nowMillis)
    }

    fun recordQueryGet(
        context: Context,
        targetLabel: String,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): FirestoreReadTelemetryState {
        Log.d(
            TAG,
            "query.get() [$targetLabel] reads=${if (isFromCache) 0 else billedReads.coerceAtLeast(0)} cache=$isFromCache"
        )
        synchronized(lock) {
            val current = ensureInitLocked(context, nowMillis)
            val updated = FirestoreReadTelemetryEngine.recordQueryGet(
                state = current,
                billedReads = billedReads,
                isFromCache = isFromCache,
                nowMillis = nowMillis
            )
            _state.value = updated
            persistLocked(context, updated)
            return updated
        }
    }

    fun recordQueryGetIfInitialized(
        targetLabel: String,
        billedReads: Int,
        isFromCache: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val ctx = appContextRef ?: return
        recordQueryGet(ctx, targetLabel, billedReads, isFromCache, nowMillis)
    }

    private fun encodeStatsMap(stats: Map<String, ListenerReadStat>): String {
        val arr = JSONArray()
        stats.values.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("name", s.listenerName)
                    put("reads", s.readsToday)
                    put("serverSnaps", s.serverSnapshotsToday)
                    put("cacheSnaps", s.cacheSnapshotsToday)
                    put("starts", s.startsToday)
                    put("lastReason", s.lastRestartReason)
                    put("lastStartMs", s.lastStartedAtMillis)
                    put("lastReadMs", s.lastReadAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeStatsMap(raw: String?): Map<String, ListenerReadStat> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val result = linkedMapOf<String, ListenerReadStat>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                result[name] = ListenerReadStat(
                    listenerName = name,
                    readsToday = obj.optInt("reads", 0),
                    serverSnapshotsToday = obj.optInt("serverSnaps", 0),
                    cacheSnapshotsToday = obj.optInt("cacheSnaps", 0),
                    startsToday = obj.optInt("starts", 0),
                    lastRestartReason = obj.optString("lastReason", ""),
                    lastStartedAtMillis = obj.optLong("lastStartMs", 0L),
                    lastReadAtMillis = obj.optLong("lastReadMs", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeRestartsList(events: List<ListenerRestartEvent>): String {
        val arr = JSONArray()
        events.take(FirestoreReadTelemetryEngine.MAX_RECENT_RESTARTS).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("name", e.listenerName)
                    put("reason", e.reason.name)
                    put("ts", e.timestampMillis)
                    put("detail", e.detail)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeRestartsList(raw: String?): List<ListenerRestartEvent> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<ListenerRestartEvent>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                result.add(
                    ListenerRestartEvent(
                        listenerName = name,
                        reason = ListenerRestartReason.fromCodeOrLabel(obj.optString("reason")),
                        timestampMillis = obj.optLong("ts", 0L),
                        detail = obj.optString("detail", "")
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }
}

/**
 * Counts a single-document getDocument() lookup (both lookup count and server read cost).
 */
suspend fun DocumentReference.getDocumentTracked(
    context: Context,
    targetLabel: String = path,
    source: Source = Source.DEFAULT
): DocumentSnapshot {
    return try {
        val snap = get(source).await()
        val fromCache = snap.metadata.isFromCache
        FirestoreReadTelemetry.recordGetDocumentLookup(
            context = context,
            targetLabel = targetLabel,
            billedReads = if (fromCache) 0 else 1,
            isFromCache = fromCache
        )
        snap
    } catch (e: CancellationException) {
        if (e is TimeoutCancellationException) {
            FirestoreReadTelemetry.recordGetDocumentLookup(
                context = context,
                targetLabel = targetLabel,
                billedReads = 0,
                isFromCache = false
            )
        }
        throw e
    } catch (e: Exception) {
        FirestoreReadTelemetry.recordGetDocumentLookup(
            context = context,
            targetLabel = targetLabel,
            billedReads = 0,
            isFromCache = false
        )
        throw e
    }
}

/**
 * Counts a synchronous single-document Transaction.get(docRef) lookup inside runTransaction.
 */
fun Transaction.getDocumentTracked(
    context: Context,
    docRef: DocumentReference,
    targetLabel: String = docRef.path
): DocumentSnapshot {
    return try {
        val snap = get(docRef)
        FirestoreReadTelemetry.recordGetDocumentLookup(
            context = context,
            targetLabel = targetLabel,
            billedReads = 1,
            isFromCache = false
        )
        snap
    } catch (e: Exception) {
        FirestoreReadTelemetry.recordGetDocumentLookup(
            context = context,
            targetLabel = targetLabel,
            billedReads = 0,
            isFromCache = false
        )
        throw e
    }
}

/**
 * Counts a collection/query .get() call and its billed non-cache documents (minimum 1 read on server).
 */
suspend fun Query.getQueryTracked(
    context: Context,
    targetLabel: String,
    source: Source = Source.DEFAULT
): QuerySnapshot {
    return try {
        val snap = get(source).await()
        val fromCache = snap.metadata.isFromCache
        val billed = if (fromCache) 0 else snap.documents.size.coerceAtLeast(1)
        FirestoreReadTelemetry.recordQueryGet(
            context = context,
            targetLabel = targetLabel,
            billedReads = billed,
            isFromCache = fromCache
        )
        snap
    } catch (e: CancellationException) {
        if (e is TimeoutCancellationException) {
            FirestoreReadTelemetry.recordQueryGet(
                context = context,
                targetLabel = targetLabel,
                billedReads = 0,
                isFromCache = false
            )
        }
        throw e
    } catch (e: Exception) {
        FirestoreReadTelemetry.recordQueryGet(
            context = context,
            targetLabel = targetLabel,
            billedReads = 0,
            isFromCache = false
        )
        throw e
    }
}

/**
 * Counts a server-side count() aggregate query (1 read per 1,000 matched index entries, min 1).
 */
suspend fun AggregateQuery.getCountTracked(
    context: Context,
    targetLabel: String,
    source: AggregateSource = AggregateSource.SERVER
): AggregateQuerySnapshot {
    return try {
        val snap = get(source).await()
        val billed = if (snap.count <= 0L) 1 else ((snap.count + 999L) / 1000L).toInt().coerceAtLeast(1)
        FirestoreReadTelemetry.recordQueryGet(
            context = context,
            targetLabel = targetLabel,
            billedReads = billed,
            isFromCache = false
        )
        snap
    } catch (e: CancellationException) {
        if (e is TimeoutCancellationException) {
            FirestoreReadTelemetry.recordQueryGet(
                context = context,
                targetLabel = targetLabel,
                billedReads = 0,
                isFromCache = false
            )
        }
        throw e
    } catch (e: Exception) {
        FirestoreReadTelemetry.recordQueryGet(
            context = context,
            targetLabel = targetLabel,
            billedReads = 0,
            isFromCache = false
        )
        throw e
    }
}
