package com.example.data.repository

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.example.BuildConfig
import com.example.data.model.CityCandidate
import com.example.data.model.DetectedCity
import com.example.data.model.NetworkSource
import com.example.data.model.TrackingSettings
import com.example.data.model.TrackingSnapshot
import com.example.data.preferences.TrackingDataStore
import com.example.data.remote.GoogleMapsApi
import com.example.domain.CityDetectionEngine
import com.example.domain.GeoMath
import com.example.util.PermissionHelper
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed class CityLookupResult {
    data class Updated(val city: DetectedCity, val usedRemoteApi: Boolean) : CityLookupResult()
    data class Cached(val city: DetectedCity) : CityLookupResult()
    data class OfflineFallback(val lastCity: DetectedCity?, val message: String) : CityLookupResult()
    data class Error(val message: String, val lastCity: DetectedCity?) : CityLookupResult()
}

class LocationCityRepository(
    private val context: Context,
    val dataStore: TrackingDataStore = TrackingDataStore(context)
) {

    private val mapsApi: GoogleMapsApi by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()

        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        Retrofit.Builder()
            .baseUrl("https://maps.googleapis.com/")
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GoogleMapsApi::class.java)
    }

    suspend fun resolveNearestCity(
        userLat: Double,
        userLon: Double,
        forceRefresh: Boolean = false
    ): CityLookupResult = withContext(Dispatchers.IO) {
        val nowMillis = System.currentTimeMillis()
        val snapshot = dataStore.getSnapshot()
        val settings = dataStore.getSettings()

        if (!CityDetectionEngine.shouldPerformRemoteLookup(
                userLat = userLat,
                userLon = userLon,
                nowMillis = nowMillis,
                snapshot = snapshot,
                settings = settings,
                forceRefresh = forceRefresh
            )
        ) {
            val cached = snapshot.currentCity
            if (cached != null) {
                val updatedDist = if (cached.latitude != 0.0 || cached.longitude != 0.0) {
                    GeoMath.distanceMeters(userLat, userLon, cached.latitude, cached.longitude)
                } else {
                    cached.distanceMeters
                }
                val refreshed = cached.copy(distanceMeters = updatedDist)
                dataStore.saveDetectedCity(
                    city = refreshed,
                    queryLat = snapshot.lastQueryLatitude ?: userLat,
                    queryLon = snapshot.lastQueryLongitude ?: userLon,
                    queryTimeMillis = snapshot.lastQueryTimestampMillis,
                    isOffline = snapshot.isOffline,
                    apiError = snapshot.apiError,
                    incrementApiCount = false
                )
                return@withContext CityLookupResult.Cached(refreshed)
            }
        }

        if (!PermissionHelper.isOnline(context)) {
            val message = if (snapshot.currentCity != null) {
                "No internet connection. Showing last known city."
            } else {
                "No internet connection. Waiting for network to identify nearby city."
            }
            dataStore.saveLookupFailure(
                isOffline = true,
                apiError = null,
                statusMessage = message,
                markCityOffline = true
            )
            return@withContext CityLookupResult.OfflineFallback(snapshot.currentCity, message)
        }

        val candidates = mutableListOf<CityCandidate>()
        var apiErrorNote: String? = null
        var madeRemoteGoogleCall = false

        if (PermissionHelper.isMapsApiKeyConfigured()) {
            madeRemoteGoogleCall = true
            val apiKey = BuildConfig.MAPS_API_KEY
            val coordParam = String.format(Locale.US, "%.6f,%.6f", userLat, userLon)

            // 1. Places Nearby Search for recognized localities around the user
            val placesResult = runCatching {
                mapsApi.nearbyPlaces(
                    location = coordParam,
                    radiusMeters = 20_000,
                    type = "locality",
                    apiKey = apiKey
                )
            }

            placesResult.onSuccess { response ->
                when (response.status) {
                    "OK" -> {
                        response.results.forEach { place ->
                            val loc = place.geometry?.location ?: return@forEach
                            val tierInfo = CityDetectionEngine.classifyPlaceTier(place.types)
                                ?: if (place.types.contains("political")) 2 to "locality" else return@forEach
                            if (place.name.isBlank()) return@forEach
                            val dist = GeoMath.distanceMeters(userLat, userLon, loc.lat, loc.lng)
                            candidates.add(
                                CityCandidate(
                                    name = place.name.trim(),
                                    adminArea = place.vicinity.orEmpty(),
                                    countryCode = "",
                                    latitude = loc.lat,
                                    longitude = loc.lng,
                                    distanceMeters = dist,
                                    priorityTier = tierInfo.first,
                                    placeType = tierInfo.second,
                                    source = NetworkSource.GOOGLE_MAPS_PLACES
                                )
                            )
                        }
                    }
                    "OVER_QUERY_LIMIT" -> apiErrorNote = "Google Places quota exceeded"
                    "REQUEST_DENIED" -> apiErrorNote = response.errorMessage ?: "Places API request denied"
                    "ZERO_RESULTS" -> Unit
                    else -> apiErrorNote = response.errorMessage ?: "Places API status: ${response.status}"
                }
            }.onFailure { err ->
                apiErrorNote = err.localizedMessage ?: "Places API unavailable"
            }

            // 2. Reverse Geocoding filtered to settlement/city types
            val geocodeResult = runCatching {
                mapsApi.reverseGeocode(
                    latLng = coordParam,
                    apiKey = apiKey
                )
            }

            geocodeResult.onSuccess { response ->
                when (response.status) {
                    "OK" -> {
                        response.results.forEach { result ->
                            val loc = result.geometry?.location ?: return@forEach
                            val adminArea = result.addressComponents
                                .firstOrNull { it.types.contains("administrative_area_level_1") }
                                ?.longName.orEmpty()
                            val countryCode = result.addressComponents
                                .firstOrNull { it.types.contains("country") }
                                ?.shortName.orEmpty()

                            val settlementComponent = result.addressComponents.firstOrNull { comp ->
                                comp.types.contains("locality") ||
                                    comp.types.contains("postal_town") ||
                                    comp.types.contains("administrative_area_level_3") ||
                                    comp.types.contains("sublocality_level_1") ||
                                    comp.types.contains("administrative_area_level_2")
                            } ?: return@forEach

                            val tierInfo = CityDetectionEngine.classifyPlaceTier(settlementComponent.types)
                                ?: return@forEach
                            val dist = GeoMath.distanceMeters(userLat, userLon, loc.lat, loc.lng)
                            candidates.add(
                                CityCandidate(
                                    name = settlementComponent.longName.trim(),
                                    adminArea = adminArea,
                                    countryCode = countryCode,
                                    latitude = loc.lat,
                                    longitude = loc.lng,
                                    distanceMeters = dist,
                                    priorityTier = tierInfo.first,
                                    placeType = tierInfo.second,
                                    source = NetworkSource.GOOGLE_MAPS_GEOCODING
                                )
                            )
                        }
                        if (candidates.isNotEmpty()) {
                            apiErrorNote = null
                        }
                    }
                    "OVER_QUERY_LIMIT" -> apiErrorNote = "Google Geocoding quota exceeded"
                    "REQUEST_DENIED" -> apiErrorNote = response.errorMessage ?: "Geocoding API request denied"
                    "ZERO_RESULTS" -> Unit
                    else -> {
                        if (apiErrorNote == null) {
                            apiErrorNote = response.errorMessage ?: "Geocoding status: ${response.status}"
                        }
                    }
                }
            }.onFailure { err ->
                if (apiErrorNote == null) {
                    apiErrorNote = err.localizedMessage ?: "Geocoding API unavailable"
                }
            }
        }

        // 3. Fallback to Android built-in Geocoder when Maps API key isn't set or returned no candidates
        if (candidates.isEmpty()) {
            val deviceCandidates = queryAndroidGeocoder(userLat, userLon)
            candidates.addAll(deviceCandidates)
        }

        val bestCity = CityDetectionEngine.selectBestCity(
            userLat = userLat,
            userLon = userLon,
            candidates = candidates,
            previousCity = snapshot.currentCity,
            hysteresisMeters = settings.hysteresisMeters,
            nowMillis = nowMillis,
            forceSwitch = forceRefresh
        )

        return@withContext if (bestCity != null) {
            dataStore.saveDetectedCity(
                city = bestCity,
                queryLat = userLat,
                queryLon = userLon,
                queryTimeMillis = nowMillis,
                isOffline = false,
                apiError = apiErrorNote,
                incrementApiCount = madeRemoteGoogleCall
            )
            CityLookupResult.Updated(bestCity, usedRemoteApi = madeRemoteGoogleCall)
        } else {
            val errorMsg = apiErrorNote
                ?: "No recognized town or city found near your current coordinates."
            dataStore.saveLookupFailure(
                isOffline = false,
                apiError = apiErrorNote,
                statusMessage = errorMsg,
                markCityOffline = snapshot.currentCity != null
            )
            CityLookupResult.Error(errorMsg, snapshot.currentCity)
        }
    }

    private suspend fun queryAndroidGeocoder(userLat: Double, userLon: Double): List<CityCandidate> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context, Locale.getDefault())
        val addresses = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine<List<Address>> { cont ->
                    geocoder.getFromLocation(userLat, userLon, 5) { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(userLat, userLon, 5).orEmpty()
            }
        }.getOrDefault(emptyList())

        val candidates = mutableListOf<CityCandidate>()
        addresses.forEach { addr ->
            val lat = if (addr.hasLatitude()) addr.latitude else userLat
            val lon = if (addr.hasLongitude()) addr.longitude else userLon
            val dist = GeoMath.distanceMeters(userLat, userLon, lat, lon)
            val admin = addr.adminArea.orEmpty()
            val country = addr.countryCode.orEmpty()

            addr.locality?.takeIf { it.isNotBlank() }?.let { city ->
                candidates.add(
                    CityCandidate(
                        name = city.trim(),
                        adminArea = admin,
                        countryCode = country,
                        latitude = lat,
                        longitude = lon,
                        distanceMeters = dist,
                        priorityTier = 1,
                        placeType = "locality",
                        source = NetworkSource.ANDROID_GEOCODER
                    )
                )
            }

            addr.subAdminArea?.takeIf { it.isNotBlank() }?.let { town ->
                candidates.add(
                    CityCandidate(
                        name = town.trim(),
                        adminArea = admin,
                        countryCode = country,
                        latitude = lat,
                        longitude = lon,
                        distanceMeters = dist,
                        priorityTier = 2,
                        placeType = "town",
                        source = NetworkSource.ANDROID_GEOCODER
                    )
                )
            }

            addr.adminArea?.takeIf { it.isNotBlank() }?.let { region ->
                candidates.add(
                    CityCandidate(
                        name = region.trim(),
                        adminArea = admin,
                        countryCode = country,
                        latitude = lat,
                        longitude = lon,
                        distanceMeters = dist,
                        priorityTier = 4,
                        placeType = "region",
                        source = NetworkSource.ANDROID_GEOCODER
                    )
                )
            }
        }
        return candidates
    }
}
