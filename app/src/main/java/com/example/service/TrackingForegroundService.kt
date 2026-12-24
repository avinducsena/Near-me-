package com.example.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.NearbyCityApp
import com.example.data.model.GpsStatus
import com.example.data.model.TrackingSettings
import com.example.data.repository.LocationCityRepository
import com.example.util.PermissionHelper
import com.example.widget.NearbyCityWidgetProvider
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class TrackingForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var repository: LocationCityRepository
    private var locationCallback: LocationCallback? = null
    private var currentSettings: TrackingSettings = TrackingSettings()
    private var isLocationRegistered = false
    private var isProvidersReceiverRegistered = false

    private val providersChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == LocationManager.PROVIDERS_CHANGED_ACTION) {
                serviceScope.launch {
                    handleProviderStatusChange()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        repository = (application as NearbyCityApp).repository

        registerProvidersReceiver()

        // Reconfigure fused location requests dynamically whenever user updates settings
        serviceScope.launch {
            var firstEmission = true
            repository.dataStore.settingsFlow
                .distinctUntilChanged()
                .collect { updated ->
                    currentSettings = updated
                    if (firstEmission) {
                        firstEmission = false
                    } else if (isLocationRegistered) {
                        restartLocationUpdates(updated)
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTrackingAndSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                serviceScope.launch {
                    startForegroundSafe()
                    if (PermissionHelper.hasAnyLocationPermission(this@TrackingForegroundService)) {
                        requestImmediateFix(forceRefresh = true)
                    }
                }
                return START_STICKY
            }
            ACTION_START, ACTION_BOOT_RESTART, null -> {
                serviceScope.launch {
                    startTrackingFlow()
                }
                return START_STICKY
            }
        }
        return START_STICKY
    }

    private suspend fun startTrackingFlow() {
        if (!PermissionHelper.hasAnyLocationPermission(this)) {
            repository.dataStore.setTrackingState(
                isTracking = false,
                gpsStatus = GpsStatus.PERMISSION_REQUIRED,
                message = "Location permission is required to start tracking."
            )
            NearbyCityWidgetProvider.updateAllWidgets(this)
            stopSelf()
            return
        }

        val gpsEnabled = PermissionHelper.isGpsEnabled(this)
        val initialStatus = if (gpsEnabled) GpsStatus.SEARCHING else GpsStatus.DISABLED
        val initialMsg = if (gpsEnabled) null else "GPS is turned off. Enable location services."

        repository.dataStore.setTrackingState(
            isTracking = true,
            gpsStatus = initialStatus,
            message = initialMsg
        )

        startForegroundSafe()
        TrackingWatchdogWorker.schedule(this)
        NearbyCityWidgetProvider.updateAllWidgets(this)

        if (gpsEnabled) {
            currentSettings = repository.dataStore.getSettings()
            registerLocationUpdates(currentSettings)
            requestImmediateFix(forceRefresh = false)
        }
    }

    private suspend fun startForegroundSafe() {
        val snapshot = repository.dataStore.getSnapshot()
        val notification = TrackingNotificationHelper.buildTrackingNotification(this, snapshot)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                TrackingNotificationHelper.NOTIFICATION_ID_TRACKING,
                notification,
                serviceType
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to enter foreground state", err)
            stopSelf()
        }
    }

    private suspend fun handleProviderStatusChange() {
        val snapshot = repository.dataStore.getSnapshot()
        if (!snapshot.isTracking) return

        if (!PermissionHelper.isGpsEnabled(this)) {
            unregisterLocationUpdates()
            repository.dataStore.setTrackingState(
                isTracking = true,
                gpsStatus = GpsStatus.DISABLED,
                message = "GPS is disabled. Turn on location services to resume."
            )
        } else {
            repository.dataStore.setTrackingState(
                isTracking = true,
                gpsStatus = GpsStatus.SEARCHING,
                message = null
            )
            registerLocationUpdates(currentSettings)
            requestImmediateFix(forceRefresh = false)
        }
        val latest = repository.dataStore.getSnapshot()
        TrackingNotificationHelper.updateNotification(this, latest)
        NearbyCityWidgetProvider.updateAllWidgets(this)
    }

    @SuppressLint("MissingPermission")
    private fun registerLocationUpdates(settings: TrackingSettings) {
        if (!PermissionHelper.hasAnyLocationPermission(this)) return
        unregisterLocationUpdates()

        val batterySaverActive = settings.batterySavingMode || PermissionHelper.isBatterySaverEnabled(this)
        val intervalMillis = (settings.updateIntervalMinutes * 60_000L)
            .let { base -> if (batterySaverActive) maxOf(base, 180_000L) else base }
            .coerceAtLeast(60_000L)
        val minIntervalMillis = if (batterySaverActive) 120_000L else 60_000L
        val displacementMeters = if (batterySaverActive) {
            maxOf(settings.displacementMeters, 750).toFloat()
        } else {
            settings.displacementMeters.toFloat()
        }

        val priority = if (batterySaverActive) {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        } else if (PermissionHelper.hasFineLocation(this)) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val request = LocationRequest.Builder(priority, intervalMillis)
            .setMinUpdateIntervalMillis(minIntervalMillis)
            .setMinUpdateDistanceMeters(displacementMeters)
            .setWaitForAccurateLocation(false)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val location = result.lastLocation ?: return
                serviceScope.launch {
                    handleNewLocation(location, forceRefresh = false)
                }
            }
        }
        locationCallback = callback

        runCatching {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            isLocationRegistered = true
        }.onFailure { err ->
            Log.e(TAG, "Unable to register location updates", err)
        }
    }

    private fun restartLocationUpdates(settings: TrackingSettings) {
        unregisterLocationUpdates()
        registerLocationUpdates(settings)
    }

    private fun unregisterLocationUpdates() {
        locationCallback?.let { cb ->
            runCatching { fusedClient.removeLocationUpdates(cb) }
        }
        locationCallback = null
        isLocationRegistered = false
    }

    @SuppressLint("MissingPermission")
    private fun requestImmediateFix(forceRefresh: Boolean) {
        if (!PermissionHelper.hasAnyLocationPermission(this)) return
        val priority = if (PermissionHelper.hasFineLocation(this) && !currentSettings.batterySavingMode) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        fusedClient.getCurrentLocation(priority, null)
            .addOnSuccessListener { location ->
                if (location != null) {
                    serviceScope.launch {
                        handleNewLocation(location, forceRefresh = forceRefresh)
                    }
                } else {
                    fusedClient.lastLocation.addOnSuccessListener { fallback ->
                        if (fallback != null) {
                            serviceScope.launch {
                                handleNewLocation(fallback, forceRefresh = forceRefresh)
                            }
                        }
                    }
                }
            }
            .addOnFailureListener { err ->
                Log.w(TAG, "getCurrentLocation failed, trying lastLocation", err)
                fusedClient.lastLocation.addOnSuccessListener { fallback ->
                    if (fallback != null) {
                        serviceScope.launch {
                            handleNewLocation(fallback, forceRefresh = forceRefresh)
                        }
                    }
                }
            }
    }

    private suspend fun handleNewLocation(location: Location, forceRefresh: Boolean) {
        val now = System.currentTimeMillis()
        val accuracy = if (location.hasAccuracy()) location.accuracy else null
        val isLowAccuracy = accuracy != null && accuracy > currentSettings.accuracyThresholdMeters

        val gpsStatus = if (isLowAccuracy) GpsStatus.LOW_ACCURACY else GpsStatus.ACTIVE
        val statusMsg = if (isLowAccuracy) {
            "Low GPS accuracy (±${accuracy.toInt()} m). Showing best estimate."
        } else {
            null
        }

        repository.dataStore.updateGpsFix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = accuracy,
            timestampMillis = now,
            gpsStatus = gpsStatus,
            statusMessage = statusMsg
        )

        repository.resolveNearestCity(
            userLat = location.latitude,
            userLon = location.longitude,
            forceRefresh = forceRefresh
        )

        val updatedSnapshot = repository.dataStore.getSnapshot()
        TrackingNotificationHelper.updateNotification(this, updatedSnapshot)
        NearbyCityWidgetProvider.updateAllWidgets(this)
    }

    private fun stopTrackingAndSelf() {
        unregisterLocationUpdates()
        TrackingWatchdogWorker.cancel(this)
        serviceScope.launch {
            repository.dataStore.setTrackingState(
                isTracking = false,
                gpsStatus = GpsStatus.IDLE,
                message = null
            )
            TrackingNotificationHelper.cancelTrackingNotification(this@TrackingForegroundService)
            NearbyCityWidgetProvider.updateAllWidgets(this@TrackingForegroundService)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun registerProvidersReceiver() {
        if (isProvidersReceiverRegistered) return
        val filter = IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION)
        ContextCompat.registerReceiver(
            this,
            providersChangedReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isProvidersReceiverRegistered = true
    }

    override fun onDestroy() {
        unregisterLocationUpdates()
        if (isProvidersReceiverRegistered) {
            runCatching { unregisterReceiver(providersChangedReceiver) }
            isProvidersReceiverRegistered = false
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "TrackingFGS"

        const val ACTION_START = "com.example.ACTION_TRACKING_START"
        const val ACTION_STOP = "com.example.ACTION_TRACKING_STOP"
        const val ACTION_REFRESH = "com.example.ACTION_TRACKING_REFRESH"
        const val ACTION_BOOT_RESTART = "com.example.ACTION_TRACKING_BOOT_RESTART"

        fun start(context: Context) {
            val intent = Intent(context, TrackingForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, TrackingForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun refresh(context: Context) {
            val intent = Intent(context, TrackingForegroundService::class.java).apply {
                action = ACTION_REFRESH
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
