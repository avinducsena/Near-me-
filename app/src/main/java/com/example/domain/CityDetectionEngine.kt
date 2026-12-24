package com.example.domain

import com.example.data.model.CityCandidate
import com.example.data.model.DetectedCity
import com.example.data.model.TrackingSettings
import com.example.data.model.TrackingSnapshot
import java.util.Locale

object CityDetectionEngine {

    private const val MIN_API_QUERY_INTERVAL_FLOOR_MS = 60_000L
    private const val MAX_REASONABLE_FALLBACK_DISTANCE_METERS = 150_000.0

    /**
     * Determines whether we should hit Google Maps / Geocoder again for this GPS fix.
     * Avoids redundant API calls when the user is stationary or within the update interval.
     */
    fun shouldPerformRemoteLookup(
        userLat: Double,
        userLon: Double,
        nowMillis: Long,
        snapshot: TrackingSnapshot,
        settings: TrackingSettings,
        forceRefresh: Boolean
    ): Boolean {
        if (forceRefresh) return true
        val currentCity = snapshot.currentCity ?: return true
        if (currentCity.name.isBlank()) return true

        val lastQueryLat = snapshot.lastQueryLatitude
        val lastQueryLon = snapshot.lastQueryLongitude
        val lastQueryTime = snapshot.lastQueryTimestampMillis

        if (lastQueryLat == null || lastQueryLon == null || lastQueryTime <= 0L) {
            return true
        }

        val elapsedMillis = nowMillis - lastQueryTime
        val minIntervalMillis = (settings.updateIntervalMinutes * 60_000L)
            .coerceAtLeast(MIN_API_QUERY_INTERVAL_FLOOR_MS)
        val movedMeters = GeoMath.distanceMeters(userLat, userLon, lastQueryLat, lastQueryLon)

        // Refresh if user moved significantly OR if current city is offline fallback and interval elapsed
        if (movedMeters >= settings.displacementMeters) {
            return true
        }

        if (currentCity.isOfflineFallback && elapsedMillis >= MIN_API_QUERY_INTERVAL_FLOOR_MS) {
            return true
        }

        // Only refresh on timer if user also drifted meaningfully (> 20% of threshold) or data is stale (> 2x interval)
        return elapsedMillis >= minIntervalMillis * 2L ||
            (elapsedMillis >= minIntervalMillis && movedMeters >= settings.displacementMeters * 0.25)
    }

    /**
     * Returns priority tier (lower is better) for Google Place / Geocode types.
     * Rejects roads, shops, buildings, and minor non-settlement features by returning null.
     */
    fun classifyPlaceTier(types: List<String>): Pair<Int, String>? {
        val lower = types.map { it.lowercase(Locale.ROOT) }.toSet()
        return when {
            "locality" in lower -> 1 to "locality"
            "postal_town" in lower -> 1 to "postal_town"
            "administrative_area_level_3" in lower -> 2 to "town"
            "sublocality_level_1" in lower -> 2 to "sublocality"
            "administrative_area_level_2" in lower -> 3 to "district"
            "administrative_area_level_1" in lower -> 4 to "region"
            else -> null
        }
    }

    /**
     * Selects the best recognized town or city from all candidates, applying distance ranking,
     * priority tiers, and hysteresis to prevent rapid switching between neighbouring settlements.
     */
    fun selectBestCity(
        userLat: Double,
        userLon: Double,
        candidates: List<CityCandidate>,
        previousCity: DetectedCity?,
        hysteresisMeters: Int,
        nowMillis: Long,
        forceSwitch: Boolean = false
    ): DetectedCity? {
        val valid = candidates
            .filter { it.name.isNotBlank() && it.distanceMeters <= MAX_REASONABLE_FALLBACK_DISTANCE_METERS }
            .distinctBy { normalizeName(it.name) }

        if (valid.isEmpty()) return null

        // Prefer recognized cities/towns (tier 1 & 2) before district/region fallbacks.
        // Within comparable tiers, sort by closest geographical distance.
        val tierOneOrTwo = valid.filter { it.priorityTier <= 2 }
        val pool = if (tierOneOrTwo.isNotEmpty()) tierOneOrTwo else valid

        val bestCandidate = pool.minWithOrNull(
            compareBy<CityCandidate>(
                { candidateScoreMeters(it) },
                { it.priorityTier },
                { it.distanceMeters }
            )
        ) ?: return null

        val recalculatedBestDistance = GeoMath.distanceMeters(
            userLat,
            userLon,
            bestCandidate.latitude,
            bestCandidate.longitude
        )

        if (previousCity != null && !forceSwitch && previousCity.name.isNotBlank()) {
            val prevNormalized = normalizeName(previousCity.name)
            val bestNormalized = normalizeName(bestCandidate.name)

            if (prevNormalized == bestNormalized) {
                // Same city — update distance and metadata without unnecessary flickering
                return DetectedCity(
                    name = bestCandidate.name,
                    adminArea = bestCandidate.adminArea.ifBlank { previousCity.adminArea },
                    countryCode = bestCandidate.countryCode.ifBlank { previousCity.countryCode },
                    latitude = bestCandidate.latitude,
                    longitude = bestCandidate.longitude,
                    distanceMeters = recalculatedBestDistance,
                    timestampMillis = nowMillis,
                    source = bestCandidate.source,
                    placeType = bestCandidate.placeType,
                    isOfflineFallback = false
                )
            }

            // Hysteresis: check if the previous city is still close enough that we shouldn't jump back and forth.
            val prevMatch = valid.firstOrNull { normalizeName(it.name) == prevNormalized }
            val distanceToPrevious = when {
                prevMatch != null -> GeoMath.distanceMeters(
                    userLat,
                    userLon,
                    prevMatch.latitude,
                    prevMatch.longitude
                )
                previousCity.latitude != 0.0 || previousCity.longitude != 0.0 -> GeoMath.distanceMeters(
                    userLat,
                    userLon,
                    previousCity.latitude,
                    previousCity.longitude
                )
                else -> Double.MAX_VALUE
            }

            // Require the new candidate to be meaningfully closer than the current city by at least hysteresisMeters
            // (unless the user moved far away from a tier-1/tier-2 switch).
            val advantageMeters = distanceToPrevious - recalculatedBestDistance
            if (distanceToPrevious < MAX_REASONABLE_FALLBACK_DISTANCE_METERS &&
                advantageMeters < hysteresisMeters.toDouble()
            ) {
                return previousCity.copy(
                    distanceMeters = distanceToPrevious,
                    timestampMillis = nowMillis,
                    isOfflineFallback = false
                )
            }
        }

        return DetectedCity(
            name = bestCandidate.name,
            adminArea = bestCandidate.adminArea,
            countryCode = bestCandidate.countryCode,
            latitude = bestCandidate.latitude,
            longitude = bestCandidate.longitude,
            distanceMeters = recalculatedBestDistance,
            timestampMillis = nowMillis,
            source = bestCandidate.source,
            placeType = bestCandidate.placeType,
            isOfflineFallback = false
        )
    }

    /**
     * Adds a small penalty to lower-tier administrative areas so recognized towns/cities
     * win over broad districts unless the broad area center is dramatically closer.
     */
    private fun candidateScoreMeters(candidate: CityCandidate): Double {
        val tierPenalty = when (candidate.priorityTier) {
            1 -> 0.0
            2 -> 600.0
            3 -> 5_000.0
            else -> 12_000.0
        }
        return candidate.distanceMeters + tierPenalty
    }

    private fun normalizeName(raw: String): String {
        return raw.trim().lowercase(Locale.ROOT)
    }
}
