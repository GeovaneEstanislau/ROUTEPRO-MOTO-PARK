package com.contextual.navigation.logic

import android.location.Location
import android.util.Log
import com.contextual.navigation.data.NavigationDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import org.osmdroid.util.GeoPoint
import java.net.URLEncoder

/**
 * ORVIO ADDRESS RESOLVER PRO - V3
 * Solução de busca dinâmica para todo o território nacional.
 * Prioriza resultados baseados na localização atual do usuário (GPS).
 */
class AddressResolver(private val dao: NavigationDao) {

    companion object {
        private const val GLOBAL_TIMEOUT = 12000L 
    }

    private val photonService = PhotonService()
    private val nominatimService = NominatimService()
    private val localService = LocalGeoJsonService(dao)

    /**
     * Resolve uma busca de endereço para um GeoPoint específico.
     */
    suspend fun resolveAddress(
        query: String,
        userLocation: Location?
    ): GeoPoint? = withContext(Dispatchers.IO) {
        val suggestions = resolve(query, null) // Não passamos mais GPS local, foco na string.
        suggestions.firstOrNull()?.let { GeoPoint(it.lat, it.lon) }
    }

    /**
     * Busca endereços com mecanismo de fallback estruturado, priorizando os resultados
     * mais próximos à localização atual do usuário (GPS).
     */
    suspend fun resolve(
        query: String,
        userLocation: GeoPoint?
    ): List<LocationSuggestion> = withContext(Dispatchers.IO) {
        
        if (query.isBlank()) return@withContext emptyList()

        val normalizedQuery = query.trim()
        val attempts = listOf(
            if (!normalizedQuery.contains("Brasil", true)) "$normalizedQuery, Brasil" else normalizedQuery,
            normalizedQuery
        )

        Log.d("ORVIO_RESOLVER", "Buscando endereço com prioridade local para: $normalizedQuery")

        try {
            val rawResults = withTimeoutOrNull(GLOBAL_TIMEOUT) {
                var found: List<LocationSuggestion> = emptyList()
                for (queryStr in attempts) {
                    // 1. Nominatim
                    val nominatimResults = nominatimService.search(queryStr)
                    if (nominatimResults.isNotEmpty()) {
                        found = nominatimResults
                        break
                    }

                    // 2. Fallback: Photon
                    val photonResults = photonService.search(queryStr)
                    if (photonResults.isNotEmpty()) {
                        found = photonResults
                        break
                    }
                }
                
                if (found.isEmpty()) {
                    found = localService.search(normalizedQuery)
                }
                found
            } ?: emptyList()

            // Ordenação Inteligente por Distância
            return@withContext if (userLocation != null && rawResults.isNotEmpty()) {
                rawResults.sortedBy { suggestion ->
                    val results = FloatArray(1)
                    android.location.Location.distanceBetween(
                        userLocation.latitude, userLocation.longitude,
                        suggestion.lat, suggestion.lon,
                        results
                    )
                    results[0] // Distância em metros
                }
            } else {
                rawResults
            }

        } catch (e: Exception) {
            Log.e("ORVIO_RESOLVER", "Erro na resolução de endereço: ${e.message}")
            emptyList()
        }
    }
}
