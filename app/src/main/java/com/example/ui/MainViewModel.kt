package com.example.ui

import android.app.Application
import android.annotation.SuppressLint
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NearbyCityApp
import com.example.data.model.GpsStatus
import com.example.data.model.TrackingSettings
import com.example.data.model.TrackingSnapshot
import com.example.service.TrackingForegroundService
import com.example.service.TrackingNotificationHelper
import com.example.service.TrackingWatchdogWorker
import com.example.util.PermissionHelper
import com.example.widget.NearbyCityWidgetProvider
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SystemStatus(
    val hasLocationPermission: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasBackgroundLocation: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isGpsEnabled: Boolean = true,
    val isOnline: Boolean = true,
    val isBatterySaverOn: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isMapsApiKeyConfigured: Boolean = false
)

data class MainUiState(
    val snapshot: TrackingSnapshot = TrackingSnapshot(),
    val settings: TrackingSettings = TrackingSettings(),
    val system: SystemStatus = SystemStatus(),
    val isRefreshing: Boolean = false,
    val showBackgroundRationaleDialog: Boolean = false,
    val feedbackBanner: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NearbyCityApp
    private val repository = app.repository
    private val fusedClient = LocationServices.getFusedLocationProviderClient(application)

    private val _systemStatus = MutableStateFlow(readSystemStatus())
    private val _isRefreshing = MutableStateFlow(false)
    private val _showBgRationale = MutableStateFlow(false)
    private val _feedbackBanner = MutableStateFlow<String?>(null)

    private val _uiState = MutableStateFlow(MainUiState(system = _systemStatus.value))
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.dataStore.snapshotFlow,
                repository.dataStore.settingsFlow,
                _systemStatus,
                _isRefreshing,
                _showBgRationale
            ) { snapshot, settings, system, refreshing, showRationale ->
                MainUiState(
                    snapshot = snapshot,
                    settings = settings,
                    system = system,
                    isRefreshing = refreshing,
                    showBackgroundRationaleDialog = showRationale,
                    feedbackBanner = _feedbackBanner.value
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun refreshSystemStatus() {
        val status = readSystemStatus()
        _systemStatus.value = status
        NearbyCityWidgetProvider.updateAllWidgets(getApplication())
    }

    fun startTracking() {
        refreshSystemStatus()
        val ctx = getApplication<Application>()
        if (!PermissionHelper.hasAnyLocationPermission(ctx)) {
            _feedbackBanner.value = "Grant location permission to start tracking."
            return
        }
        _feedbackBanner.value = null
        TrackingForegroundService.start(ctx)
    }

    fun stopTracking() {
        val ctx = getApplication<Application>()
        TrackingForegroundService.stop(ctx)
        TrackingWatchdogWorker.cancel(ctx)
        TrackingNotificationHelper.cancelTrackingNotification(ctx)
        viewModelScope.launch {
            repository.dataStore.setTrackingState(
                isTracking = false,
                gpsStatus = GpsStatus.IDLE,
                message = null
            )
            NearbyCityWidgetProvider.updateAllWidgets(ctx)
        }
        _feedbackBanner.value = null
    }

    @SuppressLint("MissingPermission")
    fun manualRefresh() {
        refreshSystemStatus()
        val ctx = getApplication<Application>()
        if (!PermissionHelper.hasAnyLocationPermission(ctx)) {
            _feedbackBanner.value = "Location permission is required to refresh."
            return
        }
        if (!PermissionHelper.isGpsEnabled(ctx)) {
            _feedbackBanner.value = "GPS is disabled. Turn on location services first."
            return
        }

        _isRefreshing.value = true
        _feedbackBanner.value = null

        if (_uiState.value.snapshot.isTracking) {
            TrackingForegroundService.refresh(ctx)
            viewModelScope.launch {
                kotlinx.coroutines.delay(1_200L)
                _isRefreshing.value = false
            }
            return
        }

        // Single one-shot fix when tracking is OFF
        val priority = if (PermissionHelper.hasFineLocation(ctx)) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        fusedClient.getCurrentLocation(priority, null)
            .addOnSuccessListener { location ->
                viewModelScope.launch {
                    if (location != null) {
                        repository.dataStore.updateGpsFix(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
                            timestampMillis = System.currentTimeMillis(),
                            gpsStatus = GpsStatus.ACTIVE
                        )
                        repository.resolveNearestCity(
                            userLat = location.latitude,
                            userLon = location.longitude,
                            forceRefresh = true
                        )
                        NearbyCityWidgetProvider.updateAllWidgets(ctx)
                    } else {
                        _feedbackBanner.value = "Location temporarily unavailable. Try moving outdoors."
                    }
                    _isRefreshing.value = false
                }
            }
            .addOnFailureListener {
                _feedbackBanner.value = "Could not obtain GPS fix right now."
                _isRefreshing.value = false
            }
    }

    fun updateSettings(transform: (TrackingSettings) -> TrackingSettings) {
        viewModelScope.launch {
            val updated = transform(_uiState.value.settings)
            repository.dataStore.updateSettings(updated)
        }
    }

    fun clearSavedCity() {
        viewModelScope.launch {
            repository.dataStore.clearLastCity()
            NearbyCityWidgetProvider.updateAllWidgets(getApplication())
            _feedbackBanner.value = "Cleared last detected city."
        }
    }

    fun setShowBackgroundRationale(show: Boolean) {
        _showBgRationale.value = show
    }

    fun dismissFeedbackBanner() {
        _feedbackBanner.value = null
        _uiState.update { it.copy(feedbackBanner = null) }
    }

    fun setFeedback(message: String) {
        _feedbackBanner.value = message
        _uiState.update { it.copy(feedbackBanner = message) }
    }

    private fun readSystemStatus(): SystemStatus {
        val ctx = getApplication<Application>()
        return SystemStatus(
            hasLocationPermission = PermissionHelper.hasAnyLocationPermission(ctx),
            hasFineLocation = PermissionHelper.hasFineLocation(ctx),
            hasBackgroundLocation = PermissionHelper.hasBackgroundLocation(ctx),
            hasNotificationPermission = PermissionHelper.hasNotificationPermission(ctx),
            isGpsEnabled = PermissionHelper.isGpsEnabled(ctx),
            isOnline = PermissionHelper.isOnline(ctx),
            isBatterySaverOn = PermissionHelper.isBatterySaverEnabled(ctx),
            isIgnoringBatteryOptimizations = PermissionHelper.isIgnoringBatteryOptimizations(ctx),
            isMapsApiKeyConfigured = PermissionHelper.isMapsApiKeyConfigured()
        )
    }
}
