package com.contextual.navigation.logic

import android.util.Log
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.SafetyEventSupabase
import com.contextual.navigation.data.UserProfileEntity
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SERVIÇO DE INTELIGÊNCIA URBANA - Orvio Evolution
 */
class SafetyDataService(
    private val dao: NavigationDao,
    private val supabase: SupabaseClient
) {
    private val TAG = "SafetyDataService"

    /**
     * Busca eventos de segurança em tempo real com fusão de dados.
     */
    suspend fun fetchRealTimeSafetyContext(lat: Double, lng: Double): List<SafetyEventSupabase> = withContext(Dispatchers.IO) {
        val mergedEvents = mutableListOf<SafetyEventSupabase>()
        val now = System.currentTimeMillis()

        try {
            // Busca no Supabase (Filtragem básica de coordenadas)
            val response = supabase.from("safety_events").select {
                filter {
                    // Nota: A sintaxe exata depende da versão do supabase-kt. 
                    // Se gte/lte falharem, usamos rpc ou filtros manuais.
                    gte("lat", lat - 0.05)
                    lte("lat", lat + 0.05)
                    gte("lng", lng - 0.05)
                    lte("lng", lng + 0.05)
                }
                order("created_at", Order.DESCENDING)
            }
            
            val supabaseEvents = response.decodeList<SafetyEventSupabase>()
            val activeEvents = supabaseEvents.filter { it.expires_at == null || it.expires_at > now }
            mergedEvents.addAll(activeEvents)
        } catch (e: Exception) {
            Log.e(TAG, "Erro Supabase fetch: ${e.message}")
        }

        // Cache Local (SSP)
        val localIncidents = dao.findHotspotsNearby(lat - 0.01, lat + 0.01, lng - 0.01, lng + 0.01)
        localIncidents.forEach { incident ->
            mergedEvents.add(SafetyEventSupabase(
                type = incident.type,
                title = incident.description,
                lat = incident.latitude,
                lng = incident.longitude,
                severity = incident.riskLevel,
                source = "ssp",
                description = incident.description,
                created_at = incident.timestamp,
                expires_at = incident.expiresAt
            ))
        }

        return@withContext mergedEvents.distinctBy { "${it.type}_${it.lat}_${it.lng}" }
    }

    suspend fun reportSafetyEvent(event: SafetyEventSupabase, userProfile: UserProfileEntity) = withContext(Dispatchers.IO) {
        if (userProfile.reputationScore < 0.3f) return@withContext
        try {
            supabase.from("safety_events").insert(event)
            dao.saveUserProfile(userProfile.copy(reportsSent = userProfile.reportsSent + 1))
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao reportar: ${e.message}")
        }
    }

    fun getExpirationForType(type: String): Long {
        val hour = 3600000L
        return System.currentTimeMillis() + when (type.lowercase()) {
            "assault", "robbery" -> 6 * hour
            "traffic" -> 1 * hour
            "weather" -> 2 * hour
            else -> 3 * hour
        }
    }
}

/**
 * Legado para evitar quebras em outras partes do código.
 */
data class UrbanContextEvent(
    val type: String,
    val title: String,
    val lat: Double,
    val lng: Double,
    val severity: String,
    val description: String
)
