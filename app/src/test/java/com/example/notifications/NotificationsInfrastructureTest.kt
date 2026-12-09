package com.example.notifications

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PaymentClaim
import com.example.data.store.AppNotificationCategory
import com.example.data.store.NotificationPreferencesStore
import com.example.data.store.PaymentClaimAlertStorage
import com.example.data.store.PaymentClaimAlertTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotificationsInfrastructureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryClaimStorage : PaymentClaimAlertStorage {
        private val seen = linkedSetOf<String>()

        override suspend fun getSeenPendingClaimIds(): Set<String> = seen.toSet()

        override suspend fun addSeenPendingClaimIds(claimIds: Set<String>) {
            seen.addAll(claimIds)
        }

        override suspend fun clearSeenPendingClaimIds() {
            seen.clear()
        }
    }

    @Test
    fun createNotificationChannels_registersAllFiveBilingualChannels() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        AppNotificationHelper.createNotificationChannels(context)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channels = manager.notificationChannels.associateBy { it.id }

        assertEquals(5, AppNotificationCategory.entries.size)

        val orders = channels["channel_online_orders"]
        assertNotNull(orders)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, orders!!.importance)
        assertTrue(orders.name.toString().contains("New Online Orders"))
        assertTrue(orders.name.toString().contains("নতুন অনলাইন অর্ডার"))

        val claims = channels["channel_payment_claims"]
        assertNotNull(claims)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, claims!!.importance)
        assertTrue(claims.name.toString().contains("Payment Claims"))

        val lowStock = channels["channel_low_stock"]
        assertNotNull(lowStock)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, lowStock!!.importance)

        val khata = channels["channel_khata_alerts"]
        assertNotNull(khata)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, khata!!.importance)

        val sync = channels["channel_sync_backup"]
        assertNotNull(sync)
        assertEquals(NotificationManager.IMPORTANCE_LOW, sync!!.importance)
    }

    @Test
    fun paymentClaimAlertTracker_skipsInitialSnapshotAndPreventsDuplicates() = runTest {
        val storage = InMemoryClaimStorage()
        val tracker = PaymentClaimAlertTracker(storage)

        val oldPending = PaymentClaim(id = "claim_1", customerName = "Raju", claimedAmount = 200.0, status = "PENDING")
        val oldApproved = PaymentClaim(id = "claim_2", customerName = "Mina", claimedAmount = 500.0, status = "CONFIRMED")

        // Initial snapshot must NEVER fire notifications
        val initialEmitted = tracker.processSnapshot(listOf(oldPending, oldApproved))
        assertTrue(initialEmitted.isEmpty())

        // Subsequent snapshot with a newly arrived pending claim fires once
        val newPending = PaymentClaim(id = "claim_3", customerName = "Suman", claimedAmount = 350.0, status = "PENDING")
        val secondEmitted = tracker.processSnapshot(listOf(oldPending, oldApproved, newPending))
        assertEquals(listOf("claim_3"), secondEmitted.map { it.id })

        // Re-syncing the same claim does NOT emit again
        val repeatEmitted = tracker.processSnapshot(listOf(oldPending, oldApproved, newPending))
        assertTrue(repeatEmitted.isEmpty())

        // Simulated app restart: new tracker instance with persisted storage still suppresses claim_3
        val restartedTracker = PaymentClaimAlertTracker(storage)
        val afterRestartInitial = restartedTracker.processSnapshot(listOf(oldPending, newPending))
        assertTrue(afterRestartInitial.isEmpty())

        // Non-pending claim never triggers
        val rejected = PaymentClaim(id = "claim_4", customerName = "Tania", claimedAmount = 100.0, status = "REJECTED")
        val nonPendingEmitted = restartedTracker.processSnapshot(listOf(oldPending, newPending, rejected))
        assertTrue(nonPendingEmitted.isEmpty())
    }

    @Test
    fun notificationPreferencesStore_persistsTogglesAndFlags() = runTest {
        val ds = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { File(tempFolder.newFolder(), "notif_prefs.preferences_pb") }
        )
        val store = NotificationPreferencesStore(ds)

        val initial = store.settingsFlow.first()
        assertTrue(initial.loaded)
        assertTrue(initial.onlineOrdersEnabled)
        assertTrue(initial.lowStockEnabled)
        assertFalse(initial.permissionPromptHandled)
        assertFalse(initial.xiaomiTipDismissed)

        store.setCategoryEnabled(AppNotificationCategory.LOW_STOCK, false)
        store.markPermissionPromptHandled(true)
        store.dismissXiaomiTip()
        store.setLastLowStockNotifiedDay("2026-12-04")

        val updated = store.settingsFlow.first()
        assertFalse(updated.isCategoryEnabled(AppNotificationCategory.LOW_STOCK))
        assertTrue(updated.isCategoryEnabled(AppNotificationCategory.ONLINE_ORDERS))
        assertTrue(updated.permissionPromptHandled)
        assertTrue(updated.xiaomiTipDismissed)
        assertEquals("2026-12-04", store.getLastLowStockNotifiedDay())
    }

    @Test
    fun lowStockWorker_computeInitialDelay_targetsNext9Am() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val morningCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 4, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val delayBefore9 = LowStockSummaryWorker.computeInitialDelayMillisUntilHour(
            nowMillis = morningCal.timeInMillis,
            targetHour = 9,
            targetMinute = 0,
            timeZone = tz
        )
        assertEquals(60L * 60L * 1000L, delayBefore9)

        val afternoonCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 4, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val delayAfter9 = LowStockSummaryWorker.computeInitialDelayMillisUntilHour(
            nowMillis = afternoonCal.timeInMillis,
            targetHour = 9,
            targetMinute = 0,
            timeZone = tz
        )
        assertEquals(23L * 60L * 60L * 1000L, delayAfter9)
    }

    @Test
    fun appNotificationHelper_stableIdsAndXiaomiDetection() {
        val orderId1 = AppNotificationHelper.stableOrderNotificationId("ORD-101")
        val orderId2 = AppNotificationHelper.stableOrderNotificationId("ORD-101")
        val claimId1 = AppNotificationHelper.stableClaimNotificationId("ORD-101")

        assertEquals(orderId1, orderId2)
        assertTrue(orderId1 in 10_000..98_999)
        assertTrue(claimId1 in 110_000..198_999)
        assertNotEquals(orderId1, claimId1)

        assertTrue(AppNotificationHelper.isXiaomiOrMiuiDevice("Xiaomi", "Redmi"))
        assertTrue(AppNotificationHelper.isXiaomiOrMiuiDevice("Xiaomi", "POCO"))
        assertFalse(AppNotificationHelper.isXiaomiOrMiuiDevice("Samsung", "samsung"))
    }
}
