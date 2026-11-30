package com.contextual.navigation.data

import com.google.gson.annotations.SerializedName

// 1. Clima (OpenWeather/Tomorrow.io)
data class WeatherResponse(
    val main: WeatherMain,
    val weather: List<WeatherDescription>,
    val wind: Wind,
    val rain: Rain? = null
)

data class WeatherMain(
    val temp: Double,
    val pressure: Int,
    val humidity: Int
)

data class WeatherDescription(
    val id: Int,
    val main: String, // Rain, Snow, Clear, Clouds, Fog, Mist...
    val description: String
)

data class Wind(val speed: Double)
data class Rain(@SerializedName("1h") val oneHour: Double? = null)

// 2. Trânsito e Dados Municipais (Simulado ou OSRM/TomTom/Here)
data class TrafficEvent(
    val type: String, // Jam, Accident, Construction, Blockage
    val severity: Int,
    val latitude: Double,
    val longitude: Double,
    val description: String
)

// 3. Limite de Velocidade (OSM Overpass API)
data class OSMSpeedLimit(
    val lat: Double,
    val lon: Double,
    val maxspeed: String?,
    val roadType: String?,
    val surface: String?
)
