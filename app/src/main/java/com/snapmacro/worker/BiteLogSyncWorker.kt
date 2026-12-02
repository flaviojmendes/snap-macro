package com.snapmacro.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.snapmacro.SnapMacroApp
import java.util.concurrent.TimeUnit

/**
 * Lightweight periodic background worker that:
 * 1. Auto-retries any offline-queued meals to MyFitnessPal once connectivity returns.
 * 2. Pulls today's fresh diary from MyFitnessPal.
 * 3. Reads today's calories burned from Health Connect.
 * 4. Refreshes both BiteLog home-screen widgets so they stay live throughout the day.
 */
class BiteLogSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? SnapMacroApp ?: return Result.success()
        runCatching {
            app.mealRepository.retryAllPending()
        }
        runCatching {
            app.mealRepository.syncTodayFromMfp(refreshWidgets = false)
        }
        runCatching {
            app.healthConnectRepository.syncTodayFromHealthConnect()
        }
        runCatching {
            app.mealRepository.refreshAllWidgets()
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "bitelog_periodic_sync"

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<BiteLogSyncWorker>(
                repeatInterval = 30,
                repeatIntervalTimeUnit = TimeUnit.MINUTES,
            )
                .setConstraints(constraints)
                .build()

            runCatching {
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }
        }
    }
}
