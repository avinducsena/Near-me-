package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.DarkThemeMode
import com.example.data.model.DetectedCity
import com.example.data.model.GpsStatus
import com.example.data.model.NetworkSource
import com.example.data.model.TrackingSettings
import com.example.data.model.TrackingSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nearbyCityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nearby_city_prefs"
)

class TrackingDataStore(private val context: Context) {

    private object Keys {
        val IS_TRACKING = booleanPreferencesKey("is_tracking")
        val GPS_STATUS = stringPreferencesKey("gps_status")

        val CITY_NAME = stringPreferencesKey("city_name")
        val CITY_ADMIN_AREA = stringPreferencesKey("city_admin_area")
        val CITY_COUNTRY_CODE = stringPreferencesKey("city_country_code")
        val CITY_LAT = doublePreferencesKey("city_lat")
        val CITY_LON = doublePreferencesKey("city_lon")
        val CITY_DISTANCE_M = doublePreferencesKey("city_distance_m")
        val HAS_CITY_DISTANCE = booleanPreferencesKey("has_city_distance")
        val CITY_TIMESTAMP = longPreferencesKey("city_timestamp")
        val CITY_SOURCE = stringPreferencesKey("city_source")
        val CITY_PLACE_TYPE = stringPreferencesKey("city_place_type")
        val CITY_OFFLINE_FALLBACK = booleanPreferencesKey("city_offline_fallback")

        val LAST_LAT = doublePreferencesKey("last_lat")
        val LAST_LON = doublePreferencesKey("last_lon")
        val HAS_LAST_COORD = booleanPreferencesKey("has_last_coord")
        val LAST_ACCURACY = floatPreferencesKey("last_accuracy")
        val HAS_LAST_ACCURACY = booleanPreferencesKey("has_last_accuracy")
        val LAST_LOC_UPDATE = longPreferencesKey("last_loc_update")

        val LAST_QUERY_LAT = doublePreferencesKey("last_query_lat")
        val LAST_QUERY_LON = doublePreferencesKey("last_query_lon")
        val HAS_LAST_QUERY_COORD = booleanPreferencesKey("has_last_query_coord")
        val LAST_QUERY_TIME = longPreferencesKey("last_query_time")

        val STATUS_MESSAGE = stringPreferencesKey("status_message")
        val IS_OFFLINE = booleanPreferencesKey("is_offline")
        val API_ERROR = stringPreferencesKey("api_error")
        val API_CALL_COUNT = intPreferencesKey("api_call_count")

        // Settings
        val UPDATE_INTERVAL_MIN = intPreferencesKey("update_interval_min")
        val DISPLACEMENT_M = intPreferencesKey("displacement_m")
        val ACCURACY_THRESHOLD_M = intPreferencesKey("accuracy_threshold_m")
        val HYSTERESIS_M = intPreferencesKey("hysteresis_m")
        val BATTERY_SAVING = booleanPreferencesKey("battery_saving")
        val AUTO_RESTART_BOOT = booleanPreferencesKey("auto_restart_boot")
        val SHOW_COORDINATES = booleanPreferencesKey("show_coordinates")
        val DARK_THEME_MODE = stringPreferencesKey("dark_theme_mode")
    }

    val snapshotFlow: Flow<TrackingSnapshot> = context.nearbyCityDataStore.data.map { prefs ->
        mapSnapshot(prefs)
    }

    val settingsFlow: Flow<TrackingSettings> = context.nearbyCityDataStore.data.map { prefs ->
        mapSettings(prefs)
    }

    suspend fun getSnapshot(): TrackingSnapshot = snapshotFlow.first()

    suspend fun getSettings(): TrackingSettings = settingsFlow.first()

    suspend fun setTrackingState(isTracking: Boolean, gpsStatus: GpsStatus, message: String? = null) {
        context.nearbyCityDataStore.edit { prefs ->
            prefs[Keys.IS_TRACKING] = isTracking
            prefs[Keys.GPS_STATUS] = gpsStatus.name
            if (message != null) {
                prefs[Keys.STATUS_MESSAGE] = message
            } else {
                prefs.remove(Keys.STATUS_MESSAGE)
            }
            if (!isTracking) {
                prefs[Keys.API_CALL_COUNT] = 0
            }
        }
    }

    suspend fun updateGpsFix(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        timestampMillis: Long,
        gpsStatus: GpsStatus,
        statusMessage: String? = null
    ) {
        context.nearbyCityDataStore.edit { prefs ->
            prefs[Keys.HAS_LAST_COORD] = true
            prefs[Keys.LAST_LAT] = latitude
            prefs[Keys.LAST_LON] = longitude
            if (accuracyMeters != null && accuracyMeters > 0f) {
                prefs[Keys.HAS_LAST_ACCURACY] = true
                prefs[Keys.LAST_ACCURACY] = accuracyMeters
            }
            prefs[Keys.LAST_LOC_UPDATE] = timestampMillis
            prefs[Keys.GPS_STATUS] = gpsStatus.name
            if (statusMessage != null) {
                prefs[Keys.STATUS_MESSAGE] = statusMessage
            } else {
                prefs.remove(Keys.STATUS_MESSAGE)
            }
        }
    }

    suspend fun saveDetectedCity(
        city: DetectedCity,
        queryLat: Double,
        queryLon: Double,
        queryTimeMillis: Long,
        isOffline: Boolean,
        apiError: String? = null,
        incrementApiCount: Boolean = false
    ) {
        context.nearbyCityDataStore.edit { prefs ->
            prefs[Keys.CITY_NAME] = city.name
            prefs[Keys.CITY_ADMIN_AREA] = city.adminArea
            prefs[Keys.CITY_COUNTRY_CODE] = city.countryCode
            prefs[Keys.CITY_LAT] = city.latitude
            prefs[Keys.CITY_LON] = city.longitude
            if (city.distanceMeters != null) {
                prefs[Keys.HAS_CITY_DISTANCE] = true
                prefs[Keys.CITY_DISTANCE_M] = city.distanceMeters
            } else {
                prefs[Keys.HAS_CITY_DISTANCE] = false
            }
            prefs[Keys.CITY_TIMESTAMP] = city.timestampMillis
            prefs[Keys.CITY_SOURCE] = city.source.name
            prefs[Keys.CITY_PLACE_TYPE] = city.placeType
            prefs[Keys.CITY_OFFLINE_FALLBACK] = city.isOfflineFallback

            if (!isOffline) {
                prefs[Keys.HAS_LAST_QUERY_COORD] = true
                prefs[Keys.LAST_QUERY_LAT] = queryLat
                prefs[Keys.LAST_QUERY_LON] = queryLon
                prefs[Keys.LAST_QUERY_TIME] = queryTimeMillis
            }

            prefs[Keys.IS_OFFLINE] = isOffline
            if (apiError != null) {
                prefs[Keys.API_ERROR] = apiError
            } else {
                prefs.remove(Keys.API_ERROR)
            }
            if (incrementApiCount) {
                val current = prefs[Keys.API_CALL_COUNT] ?: 0
                prefs[Keys.API_CALL_COUNT] = current + 1
            }
        }
    }

    suspend fun saveLookupFailure(
        isOffline: Boolean,
        apiError: String?,
        statusMessage: String?,
        markCityOffline: Boolean
    ) {
        context.nearbyCityDataStore.edit { prefs ->
            prefs[Keys.IS_OFFLINE] = isOffline
            if (apiError != null) {
                prefs[Keys.API_ERROR] = apiError
            } else {
                prefs.remove(Keys.API_ERROR)
            }
            if (statusMessage != null) {
                prefs[Keys.STATUS_MESSAGE] = statusMessage
            } else {
                prefs.remove(Keys.STATUS_MESSAGE)
            }
            if (markCityOffline && !prefs[Keys.CITY_NAME].isNullOrBlank()) {
                prefs[Keys.CITY_OFFLINE_FALLBACK] = true
            }
        }
    }

    suspend fun updateSettings(settings: TrackingSettings) {
        context.nearbyCityDataStore.edit { prefs ->
            prefs[Keys.UPDATE_INTERVAL_MIN] = settings.updateIntervalMinutes
            prefs[Keys.DISPLACEMENT_M] = settings.displacementMeters
            prefs[Keys.ACCURACY_THRESHOLD_M] = settings.accuracyThresholdMeters
            prefs[Keys.HYSTERESIS_M] = settings.hysteresisMeters
            prefs[Keys.BATTERY_SAVING] = settings.batterySavingMode
            prefs[Keys.AUTO_RESTART_BOOT] = settings.autoRestartOnBoot
            prefs[Keys.SHOW_COORDINATES] = settings.showCoordinates
            prefs[Keys.DARK_THEME_MODE] = settings.darkThemeMode.name
        }
    }

    suspend fun clearLastCity() {
        context.nearbyCityDataStore.edit { prefs ->
            prefs.remove(Keys.CITY_NAME)
            prefs.remove(Keys.CITY_ADMIN_AREA)
            prefs.remove(Keys.CITY_COUNTRY_CODE)
            prefs.remove(Keys.CITY_LAT)
            prefs.remove(Keys.CITY_LON)
            prefs.remove(Keys.HAS_CITY_DISTANCE)
            prefs.remove(Keys.CITY_DISTANCE_M)
            prefs.remove(Keys.CITY_TIMESTAMP)
            prefs.remove(Keys.CITY_SOURCE)
            prefs.remove(Keys.CITY_PLACE_TYPE)
            prefs.remove(Keys.CITY_OFFLINE_FALLBACK)
            prefs.remove(Keys.HAS_LAST_QUERY_COORD)
            prefs.remove(Keys.LAST_QUERY_LAT)
            prefs.remove(Keys.LAST_QUERY_LON)
            prefs.remove(Keys.LAST_QUERY_TIME)
            prefs.remove(Keys.API_ERROR)
        }
    }

    private fun mapSnapshot(prefs: Preferences): TrackingSnapshot {
        val cityName = prefs[Keys.CITY_NAME]
        val city = if (!cityName.isNullOrBlank()) {
            DetectedCity(
                name = cityName,
                adminArea = prefs[Keys.CITY_ADMIN_AREA].orEmpty(),
                countryCode = prefs[Keys.CITY_COUNTRY_CODE].orEmpty(),
                latitude = prefs[Keys.CITY_LAT] ?: 0.0,
                longitude = prefs[Keys.CITY_LON] ?: 0.0,
                distanceMeters = if (prefs[Keys.HAS_CITY_DISTANCE] == true) {
                    prefs[Keys.CITY_DISTANCE_M]
                } else {
                    null
                },
                timestampMillis = prefs[Keys.CITY_TIMESTAMP] ?: 0L,
                source = runCatching {
                    NetworkSource.valueOf(prefs[Keys.CITY_SOURCE] ?: NetworkSource.NONE.name)
                }.getOrDefault(NetworkSource.NONE),
                placeType = prefs[Keys.CITY_PLACE_TYPE] ?: "locality",
                isOfflineFallback = prefs[Keys.CITY_OFFLINE_FALLBACK] ?: false
            )
        } else {
            null
        }

        val status = runCatching {
            GpsStatus.valueOf(prefs[Keys.GPS_STATUS] ?: GpsStatus.IDLE.name)
        }.getOrDefault(GpsStatus.IDLE)

        val hasLastCoord = prefs[Keys.HAS_LAST_COORD] == true
        val hasLastQuery = prefs[Keys.HAS_LAST_QUERY_COORD] == true

        return TrackingSnapshot(
            isTracking = prefs[Keys.IS_TRACKING] ?: false,
            currentCity = city,
            gpsStatus = status,
            lastLatitude = if (hasLastCoord) prefs[Keys.LAST_LAT] else null,
            lastLongitude = if (hasLastCoord) prefs[Keys.LAST_LON] else null,
            lastAccuracyMeters = if (prefs[Keys.HAS_LAST_ACCURACY] == true) {
                prefs[Keys.LAST_ACCURACY]
            } else {
                null
            },
            lastLocationUpdateMillis = prefs[Keys.LAST_LOC_UPDATE] ?: 0L,
            lastQueryLatitude = if (hasLastQuery) prefs[Keys.LAST_QUERY_LAT] else null,
            lastQueryLongitude = if (hasLastQuery) prefs[Keys.LAST_QUERY_LON] else null,
            lastQueryTimestampMillis = prefs[Keys.LAST_QUERY_TIME] ?: 0L,
            statusMessage = prefs[Keys.STATUS_MESSAGE],
            isOffline = prefs[Keys.IS_OFFLINE] ?: false,
            apiError = prefs[Keys.API_ERROR],
            apiCallCountSession = prefs[Keys.API_CALL_COUNT] ?: 0
        )
    }

    private fun mapSettings(prefs: Preferences): TrackingSettings {
        val themeMode = runCatching {
            DarkThemeMode.valueOf(prefs[Keys.DARK_THEME_MODE] ?: DarkThemeMode.SYSTEM.name)
        }.getOrDefault(DarkThemeMode.SYSTEM)

        return TrackingSettings(
            updateIntervalMinutes = prefs[Keys.UPDATE_INTERVAL_MIN] ?: 2,
            displacementMeters = prefs[Keys.DISPLACEMENT_M] ?: 500,
            accuracyThresholdMeters = prefs[Keys.ACCURACY_THRESHOLD_M] ?: 100,
            hysteresisMeters = prefs[Keys.HYSTERESIS_M] ?: 300,
            batterySavingMode = prefs[Keys.BATTERY_SAVING] ?: false,
            autoRestartOnBoot = prefs[Keys.AUTO_RESTART_BOOT] ?: false,
            showCoordinates = prefs[Keys.SHOW_COORDINATES] ?: true,
            darkThemeMode = themeMode
        )
    }
}
