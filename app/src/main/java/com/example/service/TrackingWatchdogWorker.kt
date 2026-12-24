package com.example.service

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NearbyCityApp
import com.example.data.model.GpsStatus
import com.example.util.PermissionHelper
import com.example.widget.NearbyCityWidgetProvider
import java.util.concurrent.TimeUnit

class TrackingWatchdogWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NearbyCityApp ?: return Result.success()
        val snapshot = app.repository.dataStore.getSnapshot()

        if (!snapshot.isTracking) {
            return Result.success()
        }

        val gpsEnabled = PermissionHelper.isGpsEnabled(applicationContext)
        val hasPermission = PermissionHelper.hasAnyLocationPermission(applicationContext)

        if (!hasPermission) {
            app.repository.dataStore.setTrackingState(
                isTracking = false,
                gpsStatus = GpsStatus.PERMISSION_REQUIRED,
                message = "Location permission was revoked. Tracking paused."
            )
            TrackingNotificationHelper.cancelTrackingNotification(applicationContext)
        } else if (!gpsEnabled) {
            app.repository.dataStore.setTrackingState(
                isTracking = true,
                gpsStatus = GpsStatus.DISABLED,
                message = "GPS is disabled. Turn on location services to resume updates."
            )
            TrackingNotificationHelper.updateNotification(
                applicationContext,
                app.repository.dataStore.getSnapshot()
            )
        } else {
            Log.d(TAG, "Watchdog confirmed tracking healthy; refreshing widget state")
        }

        NearbyCityWidgetProvider.updateAllWidgets(applicationContext)
        return Result.success()
    }

    companion object {
        private const val TAG = "TrackingWatchdog"
        private const val UNIQUE_WORK_NAME = "nearby_city_watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrackingWatchdogWorker>(
                15,
                TimeUnit.MINUTES
            ).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
