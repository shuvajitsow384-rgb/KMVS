package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.auth.AuthManager
import com.example.data.database.AppDatabase
import com.example.data.store.AppNotificationCategory
import com.example.data.store.NotificationPreferencesStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Daily ~9 AM local-only low stock summary worker.
 * Queries Room SQLite only (zero Firestore reads) and notifies only on the owner/admin device
 * once per calendar day when low-stock products exist.
 */
class LowStockSummaryWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val ctx = applicationContext
            if (!AppNotificationHelper.hasNotificationPermission(ctx)) {
                return Result.success()
            }
            val authManager = AuthManager.getInstance(ctx)
            if (!authManager.verifyOwnerOrAdminDevice()) {
                return Result.success()
            }
            val prefs = NotificationPreferencesStore.getInstance(ctx)
            if (!prefs.isCategoryEnabled(AppNotificationCategory.LOW_STOCK)) {
                return Result.success()
            }

            val todayKey = currentDayKey()
            if (prefs.getLastLowStockNotifiedDay() == todayKey) {
                return Result.success()
            }

            // Local Room query only — zero Firestore reads
            val allProducts = AppDatabase.getDatabase(ctx).productDao().getAllProductsSync()
            val lowStockProducts = allProducts
                .filter { com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(it) }
                .sortedWith(
                    compareBy<com.example.data.model.Product> { if (it.currentStock <= 0.0) 0 else 1 }
                        .thenBy { it.currentStock }
                        .thenBy { it.nameEn.lowercase(Locale.US) }
                )

            if (lowStockProducts.isNotEmpty()) {
                val posted = AppNotificationHelper.notifyLowStockSummaryIfAllowed(ctx, lowStockProducts)
                if (posted) {
                    prefs.setLastLowStockNotifiedDay(todayKey)
                }
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "LowStockSummaryWorker error", e)
            Result.success()
        }
    }

    companion object {
        private const val TAG = "LowStockSummaryWorker"
        private const val WORK_NAME = "amar_dukan_daily_low_stock_alert"

        internal fun currentDayKey(nowMillis: Long = System.currentTimeMillis()): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))

        internal fun computeInitialDelayMillisUntilHour(
            nowMillis: Long,
            targetHour: Int = 9,
            targetMinute: Int = 0,
            timeZone: TimeZone = TimeZone.getDefault()
        ): Long {
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, targetHour)
                set(Calendar.MINUTE, targetMinute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis <= nowMillis) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return (cal.timeInMillis - nowMillis).coerceAtLeast(60_000L)
        }

        fun scheduleDaily(context: Context) {
            val initialDelayMs = computeInitialDelayMillisUntilHour(System.currentTimeMillis())
            val request = PeriodicWorkRequestBuilder<LowStockSummaryWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancelDaily(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
