package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.database.AppDatabase
import com.example.ui.screens.StorePreferences
import com.example.util.CustomerNotificationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Automatically retries FAILED Khata SMS entries up to 3 times (after 2 min, 10 min, and 1 hour)
 * only when the device has cellular service.
 *
 * Guarantees:
 * - Never double-sends: re-checks Room immediately before sending and ONLY retries entries still in FAILED status.
 * - Sends ONE combined SMS per customer with the customer's live current total due instead of
 *   multiple stale messages with old balances.
 * - Marks entries SENT only when SmsManager's sent PendingIntent callback returns Activity.RESULT_OK.
 */
class KhataSmsRetryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val appCtx = applicationContext
        clearScheduledRunTimestamp(appCtx)

        if (!StorePreferences.isAutoSendKhataSmsEnabled(appCtx)) {
            Log.d(TAG, "Auto-send Khata SMS is disabled; skipping background retry.")
            return Result.success()
        }
        if (!CustomerNotificationService.hasSendSmsPermission(appCtx)) {
            Log.d(TAG, "SEND_SMS permission missing; skipping background retry.")
            return Result.success()
        }

        val db = AppDatabase.getDatabase(appCtx)
        val ledgerDao = db.ledgerDao()
        val customerDao = db.customerDao()

        val failedEntries = ledgerDao.getFailedSmsLedgerEntriesSync().filter {
            it.smsStatus.equals(CustomerNotificationService.SMS_STATUS_FAILED, ignoreCase = true) &&
                it.smsRetryCount < MAX_AUTO_RETRIES
        }
        if (failedEntries.isEmpty()) {
            return Result.success()
        }

        if (!CustomerNotificationService.hasDeviceCellularService(appCtx)) {
            Log.i(TAG, "Device has no cellular service; deferring SMS auto-retry without consuming retry attempt.")
            enqueueDelayedWork(appCtx, NO_SERVICE_RECHECK_DELAY_MINUTES)
            return Result.success()
        }

        val entriesByCustomer = failedEntries
            .filter { it.partyId.isNotBlank() }
            .groupBy { it.partyId }

        var earliestNextDelayMinutes: Long? = null

        for ((customerId, _) in entriesByCustomer) {
            val customer = customerDao.getCustomerById(customerId) ?: continue
            if (customer.dontSendSms || StorePreferences.isCustomerSmsDisabled(appCtx, customer.id)) {
                continue
            }
            if (CustomerNotificationService.normalizePhoneNumber(customer.phone) == null) {
                continue
            }

            // Re-read from Room immediately before dispatch so we NEVER double-send an entry
            // that was already retried manually or marked SENT while this worker was running.
            val stillFailed = ledgerDao.getFailedSmsLedgerEntriesForCustomerSync(customerId).filter {
                it.smsStatus.equals(CustomerNotificationService.SMS_STATUS_FAILED, ignoreCase = true) &&
                    it.smsRetryCount < MAX_AUTO_RETRIES
            }
            if (stillFailed.isEmpty()) continue

            val nextAttemptCount = (stillFailed.maxOf { it.smsRetryCount } + 1).coerceAtMost(MAX_AUTO_RETRIES)
            val targetIds = stillFailed.map { it.id }
            ledgerDao.updateLedgerEntriesSmsRetryCount(targetIds, nextAttemptCount)

            Log.i(
                TAG,
                "Auto-retrying ${stillFailed.size} failed Khata SMS for ${customer.name} (attempt $nextAttemptCount/$MAX_AUTO_RETRIES)"
            )

            val outcome = CustomerNotificationService.retryAllFailedSmsForCustomerAndAwait(
                context = appCtx,
                customer = customer,
                failedEntries = stillFailed,
                currentTotalDueOverride = customer.balance,
                isBn = false,
                isAutoRetry = true
            )

            if (!outcome.succeeded && nextAttemptCount < MAX_AUTO_RETRIES) {
                val nextDelay = delayMinutesForNextAttempt(nextAttemptCount)
                if (nextDelay != null) {
                    earliestNextDelayMinutes = if (earliestNextDelayMinutes == null) {
                        nextDelay
                    } else {
                        minOf(earliestNextDelayMinutes, nextDelay)
                    }
                }
            }

            // Pace SMS dispatches between different customers to avoid Android's per-minute SMS rate limiter.
            delay(1_500L)
        }

        if (earliestNextDelayMinutes != null) {
            enqueueDelayedWork(appCtx, earliestNextDelayMinutes)
        }

        return Result.success()
    }

    companion object {
        private const val TAG = "KhataSmsRetryWorker"
        const val UNIQUE_WORK_NAME = "khata_sms_auto_retry_work"
        const val MAX_AUTO_RETRIES = 3

        /** Retry schedule after failure: attempt 1 -> 2 min, attempt 2 -> 10 min, attempt 3 -> 1 hour (60 min). */
        val RETRY_DELAYS_MINUTES: List<Long> = listOf(2L, 10L, 60L)

        private const val NO_SERVICE_RECHECK_DELAY_MINUTES = 2L
        private const val PREFS_NAME = "khata_sms_retry_scheduler_prefs"
        private const val KEY_NEXT_RUN_AT_MS = "next_run_at_ms"
        private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun delayMinutesForNextAttempt(currentRetryCount: Int): Long? {
            if (currentRetryCount < 0) return RETRY_DELAYS_MINUTES.firstOrNull()
            if (currentRetryCount >= MAX_AUTO_RETRIES) return null
            return RETRY_DELAYS_MINUTES.getOrNull(currentRetryCount)
        }

        fun scheduleNextRetry(context: Context, currentRetryCount: Int) {
            val delayMinutes = delayMinutesForNextAttempt(currentRetryCount) ?: return
            enqueueDelayedWork(context, delayMinutes)
        }

        fun enqueueDelayedWork(context: Context, delayMinutes: Long) {
            val safeDelay = delayMinutes.coerceAtLeast(1L)
            val appCtx = context.applicationContext
            val now = System.currentTimeMillis()
            val desiredRunAt = now + TimeUnit.MINUTES.toMillis(safeDelay)

            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existingRunAt = prefs.getLong(KEY_NEXT_RUN_AT_MS, 0L)
            if (existingRunAt > now + 15_000L && existingRunAt <= desiredRunAt) {
                // An earlier retry is already scheduled — keep it so we don't delay it further.
                return
            }

            prefs.edit().putLong(KEY_NEXT_RUN_AT_MS, desiredRunAt).apply()
            runCatching {
                val request = OneTimeWorkRequestBuilder<KhataSmsRetryWorker>()
                    .setInitialDelay(safeDelay, TimeUnit.MINUTES)
                    .build()
                WorkManager.getInstance(appCtx).enqueueUniqueWork(
                    UNIQUE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
                Log.i(TAG, "Scheduled Khata SMS auto-retry in $safeDelay min.")
            }.onFailure { e ->
                Log.e(TAG, "Failed to enqueue KhataSmsRetryWorker", e)
            }
        }

        fun scheduleIfPendingFailuresExist(context: Context) {
            val appCtx = context.applicationContext
            backgroundScope.launch {
                runCatching {
                    val failed = AppDatabase.getDatabase(appCtx)
                        .ledgerDao()
                        .getFailedSmsLedgerEntriesSync()
                        .filter {
                            it.smsStatus.equals(CustomerNotificationService.SMS_STATUS_FAILED, ignoreCase = true) &&
                                it.smsRetryCount < MAX_AUTO_RETRIES
                        }
                    val minRetryCount = failed.minOfOrNull { it.smsRetryCount } ?: return@launch
                    scheduleNextRetry(appCtx, minRetryCount)
                }.onFailure { e ->
                    Log.w(TAG, "Could not inspect pending failed SMS on startup: ${e.message}")
                }
            }
        }

        private fun clearScheduledRunTimestamp(context: Context) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_NEXT_RUN_AT_MS)
                .apply()
        }
    }
}
