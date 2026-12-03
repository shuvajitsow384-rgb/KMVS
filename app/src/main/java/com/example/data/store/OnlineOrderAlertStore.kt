package com.example.data.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.OnlineOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.onlineOrderAlertDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "amar_dukan_online_order_alerts"
)

interface OnlineOrderAlertStorage {
    suspend fun getSeenPendingOrderIds(): Set<String>
    suspend fun addSeenPendingOrderIds(orderIds: Set<String>)
    suspend fun clearSeenPendingOrderIds() {}
}

class DataStoreOnlineOrderAlertStorage(
    private val dataStore: DataStore<Preferences>
) : OnlineOrderAlertStorage {

    constructor(context: Context) : this(context.applicationContext.onlineOrderAlertDataStore)

    override suspend fun getSeenPendingOrderIds(): Set<String> {
        val prefs = dataStore.data.first()
        return prefs[KEY_SEEN_PENDING_ORDER_IDS] ?: emptySet()
    }

    override suspend fun addSeenPendingOrderIds(orderIds: Set<String>) {
        val cleanIds = orderIds.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (cleanIds.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SEEN_PENDING_ORDER_IDS] ?: emptySet()
            prefs[KEY_SEEN_PENDING_ORDER_IDS] = current + cleanIds
        }
    }

    override suspend fun clearSeenPendingOrderIds() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SEEN_PENDING_ORDER_IDS)
        }
    }

    companion object {
        private val KEY_SEEN_PENDING_ORDER_IDS = stringSetPreferencesKey("seen_pending_order_ids")
    }
}

/**
 * Tracks incoming PENDING online orders across live Firestore snapshots:
 * - Never alerts on the initial snapshot load (seeds all currently-pending IDs into DataStore).
 * - On subsequent snapshots, emits only newly-arrived PENDING orders whose IDs are not yet in DataStore.
 * - Persists every seen ID in DataStore so restarts or reconnections never re-alert for seen orders.
 */
class OnlineOrderAlertTracker(
    private val storage: OnlineOrderAlertStorage
) {
    private val mutex = Mutex()
    private var hasReceivedInitialSnapshot = false

    suspend fun processSnapshot(orders: List<OnlineOrder>): List<OnlineOrder> = mutex.withLock {
        val pendingOrders = orders.filter { it.isPendingTab && it.id.isNotBlank() }
        val pendingIds = pendingOrders.map { it.id.trim() }.toSet()

        if (!hasReceivedInitialSnapshot) {
            hasReceivedInitialSnapshot = true
            if (pendingIds.isNotEmpty()) {
                storage.addSeenPendingOrderIds(pendingIds)
            }
            return@withLock emptyList()
        }

        if (pendingOrders.isEmpty()) {
            return@withLock emptyList()
        }

        val seenIds = storage.getSeenPendingOrderIds()
        val unseenOrders = pendingOrders
            .filter { it.id.trim() !in seenIds }
            .sortedBy { it.createdAt }

        if (unseenOrders.isNotEmpty()) {
            storage.addSeenPendingOrderIds(unseenOrders.map { it.id.trim() }.toSet())
        }

        unseenOrders
    }

    suspend fun markOrdersSeen(orderIds: Collection<String>) = mutex.withLock {
        val clean = orderIds.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (clean.isNotEmpty()) {
            storage.addSeenPendingOrderIds(clean)
        }
    }

    fun resetSession() {
        hasReceivedInitialSnapshot = false
    }

    suspend fun clearAll() = mutex.withLock {
        hasReceivedInitialSnapshot = false
        storage.clearSeenPendingOrderIds()
    }
}
