package com.example.data.model

enum class GpsStatus {
    IDLE,
    SEARCHING,
    ACTIVE,
    LOW_ACCURACY,
    DISABLED,
    PERMISSION_REQUIRED
}

enum class NetworkSource(val label: String) {
    GOOGLE_MAPS_PLACES("Google Places"),
    GOOGLE_MAPS_GEOCODING("Google Geocoding"),
    ANDROID_GEOCODER("Device Geocoder"),
    CACHED("Cached"),
    OFFLINE("Offline"),
    NONE("None")
}

enum class DarkThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class DetectedCity(
    val name: String,
    val adminArea: String = "",
    val countryCode: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val distanceMeters: Double? = null,
    val timestampMillis: Long = 0L,
    val source: NetworkSource = NetworkSource.NONE,
    val placeType: String = "locality",
    val isOfflineFallback: Boolean = false
)

data class CityCandidate(
    val name: String,
    val adminArea: String = "",
    val countryCode: String = "",
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Double,
    val priorityTier: Int,
    val placeType: String,
    val source: NetworkSource
)

data class TrackingSnapshot(
    val isTracking: Boolean = false,
    val currentCity: DetectedCity? = null,
    val gpsStatus: GpsStatus = GpsStatus.IDLE,
    val lastLatitude: Double? = null,
    val lastLongitude: Double? = null,
    val lastAccuracyMeters: Float? = null,
    val lastLocationUpdateMillis: Long = 0L,
    val lastQueryLatitude: Double? = null,
    val lastQueryLongitude: Double? = null,
    val lastQueryTimestampMillis: Long = 0L,
    val statusMessage: String? = null,
    val isOffline: Boolean = false,
    val apiError: String? = null,
    val apiCallCountSession: Int = 0
)

data class TrackingSettings(
    val updateIntervalMinutes: Int = 2,
    val displacementMeters: Int = 500,
    val accuracyThresholdMeters: Int = 100,
    val hysteresisMeters: Int = 300,
    val batterySavingMode: Boolean = false,
    val autoRestartOnBoot: Boolean = false,
    val showCoordinates: Boolean = true,
    val darkThemeMode: DarkThemeMode = DarkThemeMode.SYSTEM
)
