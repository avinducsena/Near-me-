package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.NearbyCityApp
import com.example.util.PermissionHelper
import com.example.widget.NearbyCityWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? NearbyCityApp ?: return@launch
                val settings = app.repository.dataStore.getSettings()
                val snapshot = app.repository.dataStore.getSnapshot()

                if (settings.autoRestartOnBoot && snapshot.isTracking &&
                    PermissionHelper.hasAnyLocationPermission(context)
                ) {
                    val serviceIntent = Intent(context, TrackingForegroundService::class.java).apply {
                        this.action = TrackingForegroundService.ACTION_BOOT_RESTART
                    }
                    runCatching {
                        ContextCompat.startForegroundService(context, serviceIntent)
                    }.onFailure { err ->
                        Log.w(TAG, "OS blocked automatic FGS start after boot; prompting user", err)
                        TrackingNotificationHelper.showResumeAfterBootNotification(context)
                    }
                }
                NearbyCityWidgetProvider.updateAllWidgets(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
    }
}
