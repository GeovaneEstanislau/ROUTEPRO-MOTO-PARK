package com.contextual.navigation.logic

import com.contextual.navigation.data.NavigationDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalGeoJsonService(private val dao: NavigationDao) {
    
    suspend fun search(query: String): List<LocationSuggestion> = withContext(Dispatchers.IO) {
        try {
            // Search in learned routes (cached addresses)
            val routes = dao.getAllRoutes()
                .filter { it.name.contains(query, ignoreCase = true) }
                .map { 
                    LocationSuggestion(
                        displayTitle = it.name,
                        displaySubtitle = "Endereço Salvo",
                        lat = it.destLat,
                        lon = it.destLng,
                        confidenceScore = 1.0f
                    )
                }
            
            // We could also search in crime hotspots or establishments if they have names
            routes
        } catch (e: Exception) {
            emptyList()
        }
    }
}
