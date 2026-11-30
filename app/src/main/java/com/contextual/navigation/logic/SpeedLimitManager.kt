package com.contextual.navigation.logic

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * ORVIO SPEED LIMIT INTELLIGENCE
 * Fetches or infers speed limits based on road type and OSM data.
 */
class SpeedLimitManager {

    /**
     * Attempts to fetch speed limit for a coordinate or infers it based on road type.
     */
    suspend fun getSpeedLimit(lat: Double, lng: Double, roadType: String): Double = withContext(Dispatchers.IO) {
        // Step 1: Real OSM Overpass API call with larger radius for rural/highways
        val radius = if (roadType == "highway" || roadType == "motorway") 50 else 25
        val osmSpeed = fetchFromOverpass(lat, lng, radius)
        if (osmSpeed != null) return@withContext osmSpeed

        // Step 2: Inference based on road type / name inference
        return@withContext when (roadType.lowercase()) {
            "motorway", "highway", "rodovia" -> 110.0
            "trunk", "primary", "avenida" -> 80.0
            "secondary", "rua" -> 60.0
            "tertiary", "residential" -> 40.0
            "living_street" -> 20.0
            else -> 60.0 // Default urban limit in Brazil
        }
    }

    private fun fetchFromOverpass(lat: Double, lng: Double, radius: Int = 25): Double? {
        return try {
            val query = "[out:json];way(around:$radius,$lat,$lng)[maxspeed];out;"
            val url = URL("https://overpass-api.de/api/interpreter?data=${java.net.URLEncoder.encode(query, "UTF-8")}")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            
            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(response)
                val elements = json.getJSONArray("elements")
                if (elements.length() > 0) {
                    val tags = elements.getJSONObject(0).getJSONObject("tags")
                    val maxspeed = tags.optString("maxspeed")
                    // Extrair apenas números (lidar com "60 km/h" ou "60")
                    val speed = maxspeed.filter { it.isDigit() }.toDoubleOrNull()
                    Log.d("SPEED_LIMIT", "Limite real detectado: $speed km/h")
                    return speed
                }
            }
            null
        } catch (e: Exception) {
            Log.e("SPEED_LIMIT", "Erro ao buscar na Overpass: ${e.message}")
            null
        }
    }

    /**
     * Detects telemetry anomalies by comparing user speed with the limit.
     */
    fun detectAnomaly(currentSpeed: Double, limit: Double): Float {
        if (currentSpeed > limit * 1.5) return 0.8f // High speed anomaly
        if (currentSpeed < limit * 0.2 && limit > 40) return 0.5f // Suspicious slow speed on fast road
        return 0.0f
    }
}
