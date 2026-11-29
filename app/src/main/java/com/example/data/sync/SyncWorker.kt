package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.auth.AuthManager
import com.example.data.repository.StoreRepository
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.i(TAG, "SyncWorker started execution")
        return try {
            val authManager = AuthManager.getInstance(applicationContext)
            if (!authManager.verifyAuthorizedStaff()) {
                Log.i(TAG, "SyncWorker skipped: user is not signed in or not authorized staff.")
                return Result.success()
            }
            val repository = StoreRepository.getInstance(applicationContext)
            val success = repository.pushPendingLocalChanges()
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

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancelPeriodicSync(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
