package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.GpsStatus
import com.example.data.model.TrackingSnapshot
import com.example.domain.GeoMath

object TrackingNotificationHelper {

    const val CHANNEL_ID_TRACKING = "nearby_city_tracking"
    const val NOTIFICATION_ID_TRACKING = 1001
    const val NOTIFICATION_ID_RESUME_PROMPT = 1002

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID_TRACKING)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID_TRACKING,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notification_channel_description)
                    setShowBadge(false)
                    enableVibration(false)
                    enableLights(false)
                    setSound(null, null)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun buildTrackingNotification(
        context: Context,
        snapshot: TrackingSnapshot
    ): Notification {
        ensureChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val city = snapshot.currentCity
        val cityTitle = when {
            city != null && city.name.isNotBlank() -> city.name.uppercase()
            snapshot.gpsStatus == GpsStatus.DISABLED -> "GPS DISABLED"
            snapshot.isOffline -> "OFFLINE · WAITING"
            else -> "LOCATING NEAREST CITY..."
        }

        val headerTitle = when {
            snapshot.gpsStatus == GpsStatus.DISABLED -> "Nearby City · GPS Off"
            snapshot.isOffline -> "Nearby City · Offline"
            else -> "Nearby City · Tracking Active"
        }

        val updatedLabel = if (city != null && city.timestampMillis > 0L) {
            GeoMath.formatTime(city.timestampMillis)
        } else if (snapshot.lastLocationUpdateMillis > 0L) {
            GeoMath.formatTime(snapshot.lastLocationUpdateMillis)
        } else {
            "—"
        }

        val subtitle = buildString {
            if (city != null && city.name.isNotBlank()) {
                val dist = city.distanceMeters?.let { "${GeoMath.formatDistance(it)} away" }
                append(if (city.isOfflineFallback) "Last known city" else "Nearest recognized city")
                if (dist != null) {
                    append(" · ")
                    append(dist)
                }
            } else if (snapshot.gpsStatus == GpsStatus.DISABLED) {
                append("Enable GPS to continue detection")
            } else if (snapshot.isOffline) {
                append("Connect to internet to resolve city")
            } else {
                append("Acquiring GPS signal")
            }
            append("\nLast updated: ")
            append(updatedLabel)
        }

        val singleLineText = if (city != null && city.name.isNotBlank()) {
            val statusPart = if (city.isOfflineFallback) "Last known" else "Updated $updatedLabel"
            "$cityTitle · $statusPart"
        } else {
            cityTitle
        }

        return NotificationCompat.Builder(context, CHANNEL_ID_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_nearby_city)
            .setContentTitle(headerTitle)
            .setContentText(singleLineText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(cityTitle)
                    .bigText(subtitle)
                    .setSummaryText(if (snapshot.isOffline) "Offline" else "Tracking active")
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppPendingIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0,
                context.getString(R.string.action_stop_tracking),
                stopPendingIntent
            )
            .build()
    }

    fun updateNotification(context: Context, snapshot: TrackingSnapshot) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        manager.notify(NOTIFICATION_ID_TRACKING, buildTrackingNotification(context, snapshot))
    }

    fun cancelTrackingNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        manager.cancel(NOTIFICATION_ID_TRACKING)
    }

    fun showResumeAfterBootNotification(context: Context) {
        ensureChannels(context)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            2,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_nearby_city)
            .setContentTitle("Nearby City")
            .setContentText("Device restarted. Tap to resume location tracking.")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(NOTIFICATION_ID_RESUME_PROMPT, notification)
    }
}
