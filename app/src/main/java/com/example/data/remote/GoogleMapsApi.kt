package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Query

interface GoogleMapsApi {

    @GET("maps/api/geocode/json")
    suspend fun reverseGeocode(
        @Query("latlng") latLng: String,
        @Query("result_type") resultType: String = "locality|postal_town|administrative_area_level_3|administrative_area_level_2",
        @Query("key") apiKey: String
    ): GeocodeResponse

    @GET("maps/api/place/nearbysearch/json")
    suspend fun nearbyPlaces(
        @Query("location") location: String,
        @Query("radius") radiusMeters: Int = 15_000,
        @Query("type") type: String = "locality",
        @Query("key") apiKey: String
    ): NearbyPlacesResponse
}

@JsonClass(generateAdapter = true)
data class GeocodeResponse(
    val status: String = "",
    @Json(name = "error_message") val errorMessage: String? = null,
    val results: List<GeocodeResult> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GeocodeResult(
    val types: List<String> = emptyList(),
    @Json(name = "formatted_address") val formattedAddress: String = "",
    @Json(name = "address_components") val addressComponents: List<AddressComponent> = emptyList(),
    val geometry: GeocodeGeometry? = null
)

@JsonClass(generateAdapter = true)
data class AddressComponent(
    @Json(name = "long_name") val longName: String = "",
    @Json(name = "short_name") val shortName: String = "",
    val types: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GeocodeGeometry(
    val location: LatLngDto? = null
)

@JsonClass(generateAdapter = true)
data class LatLngDto(
    val lat: Double = 0.0,
    val lng: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class NearbyPlacesResponse(
    val status: String = "",
    @Json(name = "error_message") val errorMessage: String? = null,
    val results: List<PlaceResult> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PlaceResult(
    val name: String = "",
    val types: List<String> = emptyList(),
    val vicinity: String? = null,
    val geometry: GeocodeGeometry? = null
)
