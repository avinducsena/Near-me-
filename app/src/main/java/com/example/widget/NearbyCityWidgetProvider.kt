package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.NearbyCityApp
import com.example.R
import com.example.data.model.GpsStatus
import com.example.data.model.TrackingSnapshot
import com.example.domain.GeoMath
import com.example.service.TrackingForegroundService
import com.example.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NearbyCityWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? NearbyCityApp ?: return@launch
                val snapshot = app.repository.dataStore.getSnapshot()
                appWidgetIds.forEach { widgetId ->
                    updateSingleWidget(context, appWidgetManager, widgetId, snapshot)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_STOP -> {
                TrackingForegroundService.stop(context)
                com.example.service.TrackingNotificationHelper.cancelTrackingNotification(context)
                com.example.service.TrackingWatchdogWorker.cancel(context)
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val app = context.applicationContext as? NearbyCityApp ?: return@launch
                        app.repository.dataStore.setTrackingState(
                            isTracking = false,
                            gpsStatus = GpsStatus.IDLE,
                            message = null
                        )
                        updateAllWidgets(context)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_WIDGET_START -> {
                if (PermissionHelper.hasAnyLocationPermission(context)) {
                    TrackingForegroundService.start(context)
                } else {
                    val launchIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(EXTRA_REQUEST_START_TRACKING, true)
                    }
                    runCatching { context.startActivity(launchIntent) }
                }
            }
            ACTION_WIDGET_REFRESH -> {
                if (PermissionHelper.hasAnyLocationPermission(context)) {
                    TrackingForegroundService.refresh(context)
                }
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_STOP = "com.example.ACTION_WIDGET_STOP"
        const val ACTION_WIDGET_START = "com.example.ACTION_WIDGET_START"
        const val ACTION_WIDGET_REFRESH = "com.example.ACTION_WIDGET_REFRESH"
        const val EXTRA_REQUEST_START_TRACKING = "extra_request_start_tracking"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, NearbyCityWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            CoroutineScope(Dispatchers.IO).launch {
                val app = context.applicationContext as? NearbyCityApp ?: return@launch
                val snapshot = app.repository.dataStore.getSnapshot()
                ids.forEach { widgetId ->
                    updateSingleWidget(context, manager, widgetId, snapshot)
                }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int,
            snapshot: TrackingSnapshot
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_nearby_city)
            val city = snapshot.currentCity

            val cityDisplay = when {
                city != null && city.name.isNotBlank() -> city.name.uppercase()
                snapshot.isTracking && snapshot.gpsStatus == GpsStatus.DISABLED -> "GPS OFF"
                snapshot.isTracking -> "LOCATING..."
                else -> "NO CITY YET"
            }
            views.setTextViewText(R.id.widget_city_name, cityDisplay)

            val subtitleText = when {
                city != null && city.name.isNotBlank() -> {
                    val dist = city.distanceMeters?.let { GeoMath.formatDistance(it) }
                    when {
                        city.isOfflineFallback -> "Last known city"
                        dist != null -> "Nearest town · $dist"
                        else -> context.getString(R.string.widget_subtitle_detected)
                    }
                }
                snapshot.isTracking && snapshot.gpsStatus == GpsStatus.DISABLED ->
                    "Enable GPS to detect city"
                snapshot.isTracking -> "Acquiring GPS signal..."
                else -> context.getString(R.string.widget_subtitle_idle)
            }
            views.setTextViewText(R.id.widget_subtitle, subtitleText)

            val isOffline = snapshot.isOffline || city?.isOfflineFallback == true
            val (statusLabel, statusColorRes, dotRes) = when {
                snapshot.isTracking && isOffline -> Triple(
                    context.getString(R.string.widget_status_offline),
                    R.color.widget_status_offline,
                    R.drawable.widget_dot_offline
                )
                snapshot.isTracking -> Triple(
                    context.getString(R.string.widget_status_active),
                    R.color.widget_status_active,
                    R.drawable.widget_dot_active
                )
                else -> Triple(
                    context.getString(R.string.widget_status_inactive),
                    R.color.widget_status_inactive,
                    R.drawable.widget_dot_inactive
                )
            }
            views.setTextViewText(R.id.widget_status_text, statusLabel)
            views.setTextColor(
                R.id.widget_status_text,
                ContextCompat.getColor(context, statusColorRes)
            )
            views.setImageViewResource(R.id.widget_status_dot, dotRes)

            val updatedTime = when {
                city != null && city.timestampMillis > 0L -> "Updated ${GeoMath.formatTime(city.timestampMillis)}"
                snapshot.lastLocationUpdateMillis > 0L -> "Updated ${GeoMath.formatTime(snapshot.lastLocationUpdateMillis)}"
                else -> ""
            }
            views.setTextViewText(R.id.widget_updated_text, updatedTime)

            // Root click opens main app
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                appWidgetId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)

            // Action button toggles tracking directly
            if (snapshot.isTracking) {
                views.setTextViewText(
                    R.id.widget_action_button,
                    context.getString(R.string.widget_action_stop)
                )
                views.setTextColor(
                    R.id.widget_action_button,
                    ContextCompat.getColor(context, R.color.widget_btn_stop_text)
                )
                views.setInt(
                    R.id.widget_action_button,
                    "setBackgroundResource",
                    R.drawable.widget_btn_stop
                )
                val stopIntent = Intent(context, NearbyCityWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_STOP
                }
                val stopPending = PendingIntent.getBroadcast(
                    context,
                    100 + appWidgetId,
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_action_button, stopPending)
            } else {
                views.setTextViewText(
                    R.id.widget_action_button,
                    context.getString(R.string.widget_action_start)
                )
                views.setTextColor(
                    R.id.widget_action_button,
                    ContextCompat.getColor(context, R.color.widget_btn_start_text)
                )
                views.setInt(
                    R.id.widget_action_button,
                    "setBackgroundResource",
                    R.drawable.widget_btn_start
                )
                val startIntent = Intent(context, NearbyCityWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_START
                }
                val startPending = PendingIntent.getBroadcast(
                    context,
                    200 + appWidgetId,
                    startIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_action_button, startPending)
            }

            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
