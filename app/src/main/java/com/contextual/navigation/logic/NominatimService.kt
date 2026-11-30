package com.contextual.navigation.logic

import android.util.Log
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class NominatimService {
    companion object {
        private const val CONNECT_TIMEOUT = 5000  // 5 segundos
        private const val READ_TIMEOUT = 10000    // 10 segundos
    }
    
    suspend fun search(query: String): List<LocationSuggestion> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val urlBuilder = StringBuilder("https://nominatim.openstreetmap.org/search?q=$encodedQuery&format=json&addressdetails=1&limit=5&countrycodes=br")

            val connection = URL(urlBuilder.toString()).openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "OrvioAddressResolver/1.0")
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = READ_TIMEOUT
            
            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(response)
                val results = mutableListOf<LocationSuggestion>()
                
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val displayName = obj.optString("display_name")
                    val parts = displayName.split(",")
                    
                    results.add(LocationSuggestion(
                        displayTitle = parts.first().trim(),
                        displaySubtitle = if (parts.size > 1) parts.drop(1).joinToString(",").trim() else displayName,
                        lat = obj.getDouble("lat"),
                        lon = obj.getDouble("lon")
                    ))
                }
                results
            } else emptyList()
        } catch (e: Exception) {
            Log.e("NOMINATIM_SERVICE", "Error: ${e.message}")
            emptyList()
        }
    }
}
