package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.auth.AuthManager
import com.example.data.repository.StoreRepository
import com.example.util.QuotaCircuitBreaker
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.i(TAG, "SyncWorker started execution")
        return try {
            QuotaCircuitBreaker.init(applicationContext)
            if (QuotaCircuitBreaker.isQuotaPaused(applicationContext)) {
                Log.i(TAG, "SyncWorker skipped: Firebase Spark daily quota circuit breaker is paused until reset.")
                return Result.success()
            }
            if (QuotaCircuitBreaker.remainingDailyBackgroundWrites(applicationContext) <= 0) {
                Log.i(TAG, "SyncWorker skipped: daily background write budget already completed for today.")
                return Result.success()
            }
            val repository = StoreRepository.getInstance(applicationContext)
            if (repository.countPendingLocalChanges() == 0) {
                Log.i(TAG, "SyncWorker skipped: 0 pending local changes (0 Firestore reads used).")
                return Result.success()
            }
            val authManager = AuthManager.getInstance(applicationContext)
            if (!authManager.verifyAuthorizedStaff()) {
                Log.i(TAG, "SyncWorker skipped: user is not signed in or not authorized staff.")
                return Result.success()
            }
            val success = repository.pushPendingLocalChanges()
            if (QuotaCircuitBreaker.isQuotaPaused(applicationContext)) {
                // Do not trigger WorkManager exponential retry storm once quota is exhausted
                Log.w(TAG, "SyncWorker paused cleanly because Firebase daily quota was exceeded.")
                return Result.success()
            }
            if (success) {
                Log.i(TAG, "SyncWorker finished successfully")
                Result.success()
            } else {
                Log.w(TAG, "SyncWorker could not push all changes; will retry")
                Result.retry()
            }
        } catch (e: Exception) {
            Log.e(TAG, "SyncWorker failed", e)
            DataSyncManager.recordError("Background SyncWorker error: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "AmarDukanSyncWorker"
        private const val WORK_NAME = "amar_dukan_periodic_sync"
        private const val ONE_TIME_WORK_NAME = "amar_dukan_immediate_sync"

        fun enqueueOneTimeSync(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val request = OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(constraints)
                    .build()

                WorkManager.getInstance(context).enqueueUniqueWork(
                    ONE_TIME_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }.onFailure {
                Log.w(TAG, "enqueueOneTimeSync skipped: ${it.message}")
            }
        }

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<SyncWorker>(60, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancelPeriodicSync(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
                WorkManager.getInstance(context).cancelUniqueWork(ONE_TIME_WORK_NAME)
            }
        }
    }
}
