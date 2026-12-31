package com.example.data.sync

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.syncWatermarkDataStore by preferencesDataStore(name = "firestore_sync_watermarks")

/**
 * DataStore-backed per-(uid, databaseId, collection) `updatedAt` sync watermarks and
 * anchored 30-day window cutoffs so app restarts resume incremental queries without
 * re-reading unchanged documents or invalidating Firestore's persistent cache.
 */
class SyncWatermarkStore private constructor(private val context: Context) {

    private val mutex = Mutex()

    private fun scopePrefix(uid: String, databaseId: String): String {
        val cleanUid = uid.trim().ifBlank { "anon" }
        val cleanDb = databaseId.trim().ifBlank { "(default)" }
        return "${cleanUid}_${cleanDb}"
    }

    private fun watermarkKey(uid: String, dbId: String, col: IncrementalSyncWatermarkLogic.SyncCollection) =
        longPreferencesKey("wm_${scopePrefix(uid, dbId)}_${col.firestoreName}")

    private fun seedDoneKey(uid: String, dbId: String, col: IncrementalSyncWatermarkLogic.SyncCollection) =
        booleanPreferencesKey("seed_${scopePrefix(uid, dbId)}_${col.firestoreName}")

    private fun anchoredWindowKey(uid: String, dbId: String) =
        longPreferencesKey("win30_${scopePrefix(uid, dbId)}")

    suspend fun getPlan(
        uid: String,
        databaseId: String,
        collection: IncrementalSyncWatermarkLogic.SyncCollection,
        nowMs: Long = System.currentTimeMillis()
    ): IncrementalSyncWatermarkLogic.IncrementalQueryPlan {
        val prefs = context.syncWatermarkDataStore.data.first()
        val wm = prefs[watermarkKey(uid, databaseId, collection)] ?: 0L
        val seedDone = prefs[seedDoneKey(uid, databaseId, collection)] ?: false
        val anchored = prefs[anchoredWindowKey(uid, databaseId)] ?: 0L
        val (resolvedWindow, needsUpdate) = IncrementalSyncWatermarkLogic.resolveAnchoredWindowStartMs(
            storedAnchorMs = anchored,
            nowMs = nowMs
        )
        if (needsUpdate && collection.isSalesBounded) {
            context.syncWatermarkDataStore.edit { mutable ->
                mutable[anchoredWindowKey(uid, databaseId)] = resolvedWindow
            }
        }
        return IncrementalSyncWatermarkLogic.buildQueryPlan(
            collection = collection,
            storedWatermarkMs = wm,
            initialSeedDone = seedDone,
            anchoredSalesWindowStartMs = resolvedWindow,
            nowMs = nowMs
        )
    }

    suspend fun getOrAnchorRecentWindowStartMs(
        uid: String,
        databaseId: String,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        return mutex.withLock {
            val prefs = context.syncWatermarkDataStore.data.first()
            val stored = prefs[anchoredWindowKey(uid, databaseId)] ?: 0L
            val (resolved, needsSave) = IncrementalSyncWatermarkLogic.resolveAnchoredWindowStartMs(
                storedAnchorMs = stored,
                nowMs = nowMs
            )
            if (needsSave) {
                context.syncWatermarkDataStore.edit { mutable ->
                    mutable[anchoredWindowKey(uid, databaseId)] = resolved
                }
            }
            resolved
        }
    }

    suspend fun markInitialSeedCompleted(
        uid: String,
        databaseId: String,
        collection: IncrementalSyncWatermarkLogic.SyncCollection,
        watermarkMs: Long
    ) {
        val safeWm = watermarkMs.coerceAtLeast(1L)
        mutex.withLock {
            context.syncWatermarkDataStore.edit { mutable ->
                val cur = mutable[watermarkKey(uid, databaseId, collection)] ?: 0L
                mutable[watermarkKey(uid, databaseId, collection)] = maxOf(cur, safeWm)
                mutable[seedDoneKey(uid, databaseId, collection)] = true
            }
        }
    }

    suspend fun advanceWatermark(
        uid: String,
        databaseId: String,
        collection: IncrementalSyncWatermarkLogic.SyncCollection,
        observedUpdatedAtMs: Iterable<Long>,
        serverNowMs: Long? = null
    ): Long {
        return mutex.withLock {
            var updated = 0L
            context.syncWatermarkDataStore.edit { mutable ->
                val key = watermarkKey(uid, databaseId, collection)
                val cur = mutable[key] ?: 0L
                updated = IncrementalSyncWatermarkLogic.advanceWatermark(
                    currentWatermarkMs = cur,
                    observedUpdatedAtMs = observedUpdatedAtMs,
                    serverNowMs = serverNowMs
                )
                if (updated > cur) {
                    mutable[key] = updated
                    mutable[seedDoneKey(uid, databaseId, collection)] = true
                }
            }
            updated
        }
    }

    suspend fun repairWatermark(
        uid: String,
        databaseId: String,
        collection: IncrementalSyncWatermarkLogic.SyncCollection,
        repairedWatermarkMs: Long
    ) {
        val safeWm = repairedWatermarkMs.coerceAtLeast(1L)
        mutex.withLock {
            context.syncWatermarkDataStore.edit { mutable ->
                mutable[watermarkKey(uid, databaseId, collection)] = safeWm
                mutable[seedDoneKey(uid, databaseId, collection)] = true
            }
        }
    }

    suspend fun clearAll() {
        mutex.withLock {
            context.syncWatermarkDataStore.edit { it.clear() }
        }
    }

    suspend fun clearForScope(uid: String, databaseId: String) {
        val prefix = scopePrefix(uid, databaseId)
        mutex.withLock {
            context.syncWatermarkDataStore.edit { mutable ->
                val toRemove = mutable.asMap().keys.filter { key ->
                    key.name.contains(prefix)
                }
                toRemove.forEach { mutable.remove(it) }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: SyncWatermarkStore? = null

        fun getInstance(context: Context): SyncWatermarkStore {
            return INSTANCE ?: synchronized(this) {
                val created = SyncWatermarkStore(context.applicationContext)
                INSTANCE = created
                created
            }
        }
    }
}
