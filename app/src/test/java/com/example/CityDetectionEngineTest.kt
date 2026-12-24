package com.example

import com.example.data.model.CityCandidate
import com.example.data.model.DetectedCity
import com.example.data.model.NetworkSource
import com.example.data.model.TrackingSettings
import com.example.data.model.TrackingSnapshot
import com.example.domain.CityDetectionEngine
import com.example.domain.GeoMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CityDetectionEngineTest {

    @Test
    fun `distanceMeters calculates known Colombo to Negombo span accurately`() {
        val meters = GeoMath.distanceMeters(6.9271, 79.8612, 7.2008, 79.8737)
        assertTrue("Expected ~30.5 km, got $meters", meters in 29_000.0..32_000.0)
    }

    @Test
    fun `classifyPlaceTier rejects roads shops and buildings`() {
        assertNull(CityDetectionEngine.classifyPlaceTier(listOf("route", "street_address")))
        assertNull(CityDetectionEngine.classifyPlaceTier(listOf("point_of_interest", "store")))
        assertNull(CityDetectionEngine.classifyPlaceTier(listOf("premise")))
        assertEquals(1 to "locality", CityDetectionEngine.classifyPlaceTier(listOf("locality", "political")))
        assertEquals(1 to "postal_town", CityDetectionEngine.classifyPlaceTier(listOf("postal_town")))
    }

    @Test
    fun `selectBestCity picks closest recognized locality over closer broad district`() {
        val userLat = 7.2008
        val userLon = 79.8737
        val candidates = listOf(
            CityCandidate(
                name = "Gampaha District",
                latitude = 7.1900,
                longitude = 79.8700,
                distanceMeters = 1200.0,
                priorityTier = 3,
                placeType = "district",
                source = NetworkSource.GOOGLE_MAPS_GEOCODING
            ),
            CityCandidate(
                name = "Negombo",
                latitude = 7.2083,
                longitude = 79.8358,
                distanceMeters = 4200.0,
                priorityTier = 1,
                placeType = "locality",
                source = NetworkSource.GOOGLE_MAPS_PLACES
            )
        )

        val selected = CityDetectionEngine.selectBestCity(
            userLat = userLat,
            userLon = userLon,
            candidates = candidates,
            previousCity = null,
            hysteresisMeters = 300,
            nowMillis = 10_000L
        )
        assertNotNull(selected)
        assertEquals("Negombo", selected?.name)
    }

    @Test
    fun `selectBestCity applies hysteresis to prevent flickering near borders`() {
        val previous = DetectedCity(
            name = "Negombo",
            latitude = 7.2000,
            longitude = 79.8500,
            distanceMeters = 1000.0,
            timestampMillis = 1000L,
            source = NetworkSource.GOOGLE_MAPS_PLACES
        )
        // User is ~890m from Negombo and ~667m from Katunayake -> ~222m advantage (< 300m hysteresis)
        val candidates = listOf(
            CityCandidate(
                name = "Negombo",
                latitude = 7.2000,
                longitude = 79.8500,
                distanceMeters = 890.0,
                priorityTier = 1,
                placeType = "locality",
                source = NetworkSource.GOOGLE_MAPS_PLACES
            ),
            CityCandidate(
                name = "Katunayake",
                latitude = 7.1860,
                longitude = 79.8500,
                distanceMeters = 667.0,
                priorityTier = 1,
                placeType = "locality",
                source = NetworkSource.GOOGLE_MAPS_PLACES
            )
        )

        val selected = CityDetectionEngine.selectBestCity(
            userLat = 7.1920,
            userLon = 79.8500,
            candidates = candidates,
            previousCity = previous,
            hysteresisMeters = 300,
            nowMillis = 5000L
        )
        assertEquals("Negombo", selected?.name)
    }

    @Test
    fun `selectBestCity switches when new town exceeds hysteresis advantage`() {
        val previous = DetectedCity(
            name = "Negombo",
            latitude = 7.2008,
            longitude = 79.8737,
            distanceMeters = 1000.0,
            timestampMillis = 1000L,
            source = NetworkSource.GOOGLE_MAPS_PLACES
        )
        val candidates = listOf(
            CityCandidate(
                name = "Negombo",
                latitude = 7.2008,
                longitude = 79.8737,
                distanceMeters = 4000.0,
                priorityTier = 1,
                placeType = "locality",
                source = NetworkSource.GOOGLE_MAPS_PLACES
            ),
            CityCandidate(
                name = "Minuwangoda",
                latitude = 7.1667,
                longitude = 79.9500,
                distanceMeters = 800.0,
                priorityTier = 1,
                placeType = "locality",
                source = NetworkSource.GOOGLE_MAPS_PLACES
            )
        )

        val selected = CityDetectionEngine.selectBestCity(
            userLat = 7.1670,
            userLon = 79.9450,
            candidates = candidates,
            previousCity = previous,
            hysteresisMeters = 300,
            nowMillis = 5000L
        )
        assertEquals("Minuwangoda", selected?.name)
    }

    @Test
    fun `shouldPerformRemoteLookup skips redundant call when stationary`() {
        val settings = TrackingSettings(updateIntervalMinutes = 2, displacementMeters = 500)
        val snapshot = TrackingSnapshot(
            isTracking = true,
            currentCity = DetectedCity(
                name = "Negombo",
                latitude = 7.2008,
                longitude = 79.8737,
                timestampMillis = 100_000L
            ),
            lastQueryLatitude = 7.2008,
            lastQueryLongitude = 79.8737,
            lastQueryTimestampMillis = 100_000L
        )

        // User moved < 20m and only 30s elapsed
        val shouldLookup = CityDetectionEngine.shouldPerformRemoteLookup(
            userLat = 7.2009,
            userLon = 79.8738,
            nowMillis = 130_000L,
            snapshot = snapshot,
            settings = settings,
            forceRefresh = false
        )
        assertFalse(shouldLookup)
    }

    @Test
    fun `shouldPerformRemoteLookup triggers when user moves beyond displacement threshold`() {
        val settings = TrackingSettings(updateIntervalMinutes = 5, displacementMeters = 500)
        val snapshot = TrackingSnapshot(
            isTracking = true,
            currentCity = DetectedCity(
                name = "Negombo",
                latitude = 7.2008,
                longitude = 79.8737,
                timestampMillis = 100_000L
            ),
            lastQueryLatitude = 7.2008,
            lastQueryLongitude = 79.8737,
            lastQueryTimestampMillis = 100_000L
        )

        // Moved ~1.1 km
        val shouldLookup = CityDetectionEngine.shouldPerformRemoteLookup(
            userLat = 7.2108,
            userLon = 79.8737,
            nowMillis = 130_000L,
            snapshot = snapshot,
            settings = settings,
            forceRefresh = false
        )
        assertTrue(shouldLookup)
    }
}
