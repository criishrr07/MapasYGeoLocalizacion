package com.example.mapasygeolocalizacion.api

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface OpenRouteServiceApi {
    @GET("route/v1/driving/{coordinates}")
    suspend fun getRoute(
        @Path("coordinates", encoded = true) coordinates: String,
        @Query("overview") overview: String = "full",
        @Query("geometries") geometries: String = "geojson"
    ): RouteResponse
}
