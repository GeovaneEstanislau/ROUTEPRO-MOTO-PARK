package com.contextual.navigation.logic

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class PhotonService {
    companion object {
        private const val CONNECT_TIMEOUT = 5000  // 5 segundos
        private const val READ_TIMEOUT = 10000    // 10 segundos
    }
    
    suspend fun search(query: String): List<LocationSuggestion> {
        return try {
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val urlString = "https://photon.komoot.io/api/?q=$encodedQuery&limit=10"
            
            val connection = URL(urlString).openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "OrvioAddressResolver/1.0")
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = READ_TIMEOUT
            
            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(response)
                val features = root.getJSONArray("features")
                val results = mutableListOf<LocationSuggestion>()
                
                for (i in 0 until features.length()) {
                    val feature = features.getJSONObject(i)
                    val geometry = feature.getJSONObject("geometry")
                    val coords = geometry.getJSONArray("coordinates")
                    val properties = feature.getJSONObject("properties")
                    
                    val name = properties.optString("name", "")
                    val street = properties.optString("street", "")
                    val city = properties.optString("city", "")
                    val state = properties.optString("state", "")
                    
                    val displayTitle = if (name.isNotEmpty()) name else street
                    val displaySubtitle = listOfNotNull(street.takeIf { it != name }, city, state).joinToString(", ")
                    
                    results.add(LocationSuggestion(
                        displayTitle = displayTitle,
                        displaySubtitle = displaySubtitle,
                        lat = coords.getDouble(1),
                        lon = coords.getDouble(0)
                    ))
                }
                results
            } else emptyList()
        } catch (e: Exception) {
            Log.e("PHOTON_SERVICE", "Error: ${e.message}")
            emptyList()
        }
    }
}
