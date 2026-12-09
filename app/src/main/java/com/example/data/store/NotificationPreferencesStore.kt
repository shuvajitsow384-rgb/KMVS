package com.example.data.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.PaymentClaim
import com.example.util.KhataLinkHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.notificationPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "amar_dukan_notification_prefs"
)

enum class AppNotificationCategory(
    val channelId: String,
    val titleEn: String,
    val titleBn: String,
    val descriptionEn: String,
    val descriptionBn: String,
    val defaultEnabled: Boolean = true
) {
    ONLINE_ORDERS(
        channelId = "channel_online_orders",
        titleEn = "New Online Orders",
        titleBn = "নতুন অনলাইন অর্ডার",
        descriptionEn = "Instant alert with sound when a customer places a new online order",
        descriptionBn = "গ্রাহক নতুন অনলাইন অর্ডার করলে শব্দসহ তাৎক্ষণিক সতর্কতা"
    ),
    PAYMENT_CLAIMS(
        channelId = "channel_payment_claims",
        titleEn = "Payment Claims",
        titleBn = "পেমেন্ট দাবি",
        descriptionEn = "Alert when a customer submits an I've Paid Khata claim",
        descriptionBn = "গ্রাহক খাতা পেমেন্ট দাবি পাঠালে তাৎক্ষণিক সতর্কতা"
    ),
    LOW_STOCK(
        channelId = "channel_low_stock",
        titleEn = "Low Stock",
        titleBn = "কম স্টক",
        descriptionEn = "Daily ~9 AM local inventory check when items hit low stock threshold",
        descriptionBn = "প্রতিদিন সকাল ৯টায় কম স্টক পণ্যের স্থানীয় সারাংশ"
    ),
    KHATA_ALERTS(
        channelId = "channel_khata_alerts",
        titleEn = "Khata Dues & Alerts",
        titleBn = "বাকি সতর্কতা",
        descriptionEn = "Overdue customer balance and khata reminder alerts",
        descriptionBn = "মেয়াদোত্তীর্ণ কাস্টমার বাকি ও খাতা সতর্কতা"
    ),
    SYNC_BACKUP(
        channelId = "channel_sync_backup",
        titleEn = "Sync & Backup",
        titleBn = "সিঙ্ক",
        descriptionEn = "Silent background cloud sync and backup notifications",
        descriptionBn = "নীরব ব্যাকগ্রাউন্ড ক্লাউড সিঙ্ক ও ব্যাকআপ বিজ্ঞপ্তি"
    );

    companion object {
        fun fromChannelId(id: String): AppNotificationCategory? =
            entries.firstOrNull { it.channelId == id }
    }
}

data class NotificationSettingsState(
    val loaded: Boolean = false,
    val onlineOrdersEnabled: Boolean = true,
    val paymentClaimsEnabled: Boolean = true,
    val lowStockEnabled: Boolean = true,
    val khataAlertsEnabled: Boolean = true,
    val syncBackupEnabled: Boolean = true,
    val permissionPromptHandled: Boolean = false,
    val xiaomiTipDismissed: Boolean = false
) {
    fun isCategoryEnabled(category: AppNotificationCategory): Boolean = when (category) {
        AppNotificationCategory.ONLINE_ORDERS -> onlineOrdersEnabled
        AppNotificationCategory.PAYMENT_CLAIMS -> paymentClaimsEnabled
        AppNotificationCategory.LOW_STOCK -> lowStockEnabled
        AppNotificationCategory.KHATA_ALERTS -> khataAlertsEnabled
        AppNotificationCategory.SYNC_BACKUP -> syncBackupEnabled
    }
}

interface PaymentClaimAlertStorage {
    suspend fun getSeenPendingClaimIds(): Set<String>
    suspend fun addSeenPendingClaimIds(claimIds: Set<String>)
    suspend fun clearSeenPendingClaimIds()
}

/**
 * Tracks incoming PENDING "I've Paid" PaymentClaims across Firestore snapshots:
 * - Never alerts on the initial snapshot load (seeds pending IDs into DataStore).
 * - Never alerts on non-pending claims (CONFIRMED/APPROVED/REJECTED).
 * - Persists seen claim IDs in DataStore so restarts or reconnects never duplicate alerts.
 */
class PaymentClaimAlertTracker(
    private val storage: PaymentClaimAlertStorage
) {
    private val mutex = Mutex()
    private var hasReceivedInitialSnapshot = false

    suspend fun processSnapshot(claims: List<PaymentClaim>): List<PaymentClaim> = mutex.withLock {
        val pendingClaims = claims.filter {
            it.id.isNotBlank() && KhataLinkHelper.isClaimPending(it.status)
        }
        val pendingIds = pendingClaims.map { it.id.trim() }.toSet()

        if (!hasReceivedInitialSnapshot) {
            hasReceivedInitialSnapshot = true
            if (pendingIds.isNotEmpty()) {
                storage.addSeenPendingClaimIds(pendingIds)
            }
            return@withLock emptyList()
        }

        if (pendingClaims.isEmpty()) {
            return@withLock emptyList()
        }

        val seenIds = storage.getSeenPendingClaimIds()
        val unseenClaims = pendingClaims
            .filter { it.id.trim() !in seenIds }
            .sortedBy { it.timestamp }

        if (unseenClaims.isNotEmpty()) {
            storage.addSeenPendingClaimIds(unseenClaims.map { it.id.trim() }.toSet())
        }

        unseenClaims
    }

    suspend fun markClaimsSeen(claimIds: Collection<String>) = mutex.withLock {
        val clean = claimIds.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (clean.isNotEmpty()) {
            storage.addSeenPendingClaimIds(clean)
        }
    }

    fun resetSession() {
        hasReceivedInitialSnapshot = false
    }

    suspend fun clearAll() = mutex.withLock {
        hasReceivedInitialSnapshot = false
        storage.clearSeenPendingClaimIds()
    }
}

class NotificationPreferencesStore(
    private val dataStore: DataStore<Preferences>
) : PaymentClaimAlertStorage {

    constructor(context: Context) : this(context.applicationContext.notificationPrefsDataStore)

    val settingsFlow: Flow<NotificationSettingsState> = dataStore.data.map { prefs ->
        NotificationSettingsState(
            loaded = true,
            onlineOrdersEnabled = prefs[KEY_ONLINE_ORDERS] ?: true,
            paymentClaimsEnabled = prefs[KEY_PAYMENT_CLAIMS] ?: true,
            lowStockEnabled = prefs[KEY_LOW_STOCK] ?: true,
            khataAlertsEnabled = prefs[KEY_KHATA_ALERTS] ?: true,
            syncBackupEnabled = prefs[KEY_SYNC_BACKUP] ?: true,
            permissionPromptHandled = prefs[KEY_PERMISSION_PROMPT_HANDLED] ?: false,
            xiaomiTipDismissed = prefs[KEY_XIAOMI_TIP_DISMISSED] ?: false
        )
    }

    suspend fun isCategoryEnabled(category: AppNotificationCategory): Boolean {
        val prefs = dataStore.data.first()
        return prefs[keyForCategory(category)] ?: category.defaultEnabled
    }

    suspend fun setCategoryEnabled(category: AppNotificationCategory, enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[keyForCategory(category)] = enabled
        }
    }

    suspend fun isPermissionPromptHandled(): Boolean {
        val prefs = dataStore.data.first()
        return prefs[KEY_PERMISSION_PROMPT_HANDLED] ?: false
    }

    suspend fun markPermissionPromptHandled(handled: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[KEY_PERMISSION_PROMPT_HANDLED] = handled
        }
    }

    suspend fun dismissXiaomiTip() {
        dataStore.edit { prefs ->
            prefs[KEY_XIAOMI_TIP_DISMISSED] = true
        }
    }

    suspend fun getLastLowStockNotifiedDay(): String {
        val prefs = dataStore.data.first()
        return prefs[KEY_LAST_LOW_STOCK_DAY] ?: ""
    }

    suspend fun setLastLowStockNotifiedDay(dayKey: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_LOW_STOCK_DAY] = dayKey
        }
    }

    override suspend fun getSeenPendingClaimIds(): Set<String> {
        val prefs = dataStore.data.first()
        return prefs[KEY_SEEN_PENDING_CLAIM_IDS] ?: emptySet()
    }

    override suspend fun addSeenPendingClaimIds(claimIds: Set<String>) {
        val cleanIds = claimIds.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (cleanIds.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SEEN_PENDING_CLAIM_IDS] ?: emptySet()
            prefs[KEY_SEEN_PENDING_CLAIM_IDS] = current + cleanIds
        }
    }

    override suspend fun clearSeenPendingClaimIds() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SEEN_PENDING_CLAIM_IDS)
        }
    }

    private fun keyForCategory(category: AppNotificationCategory): Preferences.Key<Boolean> =
        when (category) {
            AppNotificationCategory.ONLINE_ORDERS -> KEY_ONLINE_ORDERS
            AppNotificationCategory.PAYMENT_CLAIMS -> KEY_PAYMENT_CLAIMS
            AppNotificationCategory.LOW_STOCK -> KEY_LOW_STOCK
            AppNotificationCategory.KHATA_ALERTS -> KEY_KHATA_ALERTS
            AppNotificationCategory.SYNC_BACKUP -> KEY_SYNC_BACKUP
        }

    companion object {
        private val KEY_ONLINE_ORDERS = booleanPreferencesKey("enabled_online_orders")
        private val KEY_PAYMENT_CLAIMS = booleanPreferencesKey("enabled_payment_claims")
        private val KEY_LOW_STOCK = booleanPreferencesKey("enabled_low_stock")
        private val KEY_KHATA_ALERTS = booleanPreferencesKey("enabled_khata_alerts")
        private val KEY_SYNC_BACKUP = booleanPreferencesKey("enabled_sync_backup")
        private val KEY_PERMISSION_PROMPT_HANDLED = booleanPreferencesKey("permission_prompt_handled")
        private val KEY_XIAOMI_TIP_DISMISSED = booleanPreferencesKey("xiaomi_tip_dismissed")
        private val KEY_LAST_LOW_STOCK_DAY = stringPreferencesKey("last_low_stock_alert_day")
        private val KEY_SEEN_PENDING_CLAIM_IDS = stringSetPreferencesKey("seen_pending_claim_ids")

        @Volatile
        private var INSTANCE: NotificationPreferencesStore? = null

        fun getInstance(context: Context): NotificationPreferencesStore {
            return INSTANCE ?: synchronized(this) {
                val created = NotificationPreferencesStore(context.applicationContext)
                INSTANCE = created
                created
            }
        }
    }
}
