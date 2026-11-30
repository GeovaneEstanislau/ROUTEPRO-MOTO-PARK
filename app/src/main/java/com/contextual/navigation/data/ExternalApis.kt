package com.contextual.navigation.data

import retrofit2.Response
import retrofit2.http.*

interface ExternalApis {
    // 1. Clima (OpenWeatherMap)
    @GET("data/2.5/weather")
    suspend fun getWeather(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("appid") apiKey: String,
        @Query("units") units: String = "metric",
        @Query("lang") lang: String = "pt_br"
    ): Response<WeatherResponse>

    // 2. Limite de Velocidade (OSM Overpass API - Simulado via consulta direta ou OSRM)
    // OSRM retorna o tipo de via e às vezes o limite se configurado
    @GET("route/v1/driving/{lon},{lat};{targetLon},{targetLat}")
    suspend fun getSpeedAndRoute(
        @Path("lon") lon: Double,
        @Path("lat") lat: Double,
        @Path("targetLon") tLon: Double,
        @Path("targetLat") tLat: Double,
        @Query("overview") overview: String = "full"
    ): Response<Map<String, Any>>
}
