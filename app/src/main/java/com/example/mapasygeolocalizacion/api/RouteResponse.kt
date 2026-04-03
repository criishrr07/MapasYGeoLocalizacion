package com.example.mapasygeolocalizacion.api

import com.google.gson.annotations.SerializedName

data class RouteResponse(
    @SerializedName("routes") val routes: List<RouteModel>
)

data class RouteModel(
    @SerializedName("geometry") val geometry: Geometry
)

data class Geometry(
    @SerializedName("coordinates") val coordinates: List<List<Double>>
)
