package com.contextual.navigation.logic

import android.util.Log
import com.contextual.navigation.data.ExternalRiskEntity
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.SafetyEventSupabase
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * ORVIO EXTERNAL DATA INTEGRATOR
 * Integrates with public safety APIs using GeoJSON standard.
 * Support for Fogo Cruzado, SSP and other open data sources.
 */
class ExternalDataIntegrator(
    private val dao: NavigationDao,
    private val supabase: SupabaseClient
) {

    /**
     * Synchronizes external safety data and merges with local database.
     * Integrates with Fogo Cruzado (Shooting reports) and Supabase (SSP aggregated data).
     */
    suspend fun syncExternalEvents() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val events = mutableListOf<ExternalRiskEntity>()

        try {
            // 1. Fetch from Fogo Cruzado (Simulating anonymous access for Beta)
            // Note: In a production environment, we'd use a dedicated service for this.
            val fogoCruzadoResults = fetchFogoCruzadoOccurrences()
            events.addAll(fogoCruzadoResults)

            // 2. Fetch from our Global Safety Cache (Supabase / SSP)
            // This represents data already aggregated from various public sources.
            val sspResults = fetchSSPEventsFromSupabase()
            events.addAll(sspResults)

            // Save all to local cache
            if (events.isNotEmpty()) {
                dao.saveExternalEvents(events)
                Log.d("ORVIO_SYNC", "Synchronized ${events.size} live safety events.")
            }
            
            dao.clearExpiredExternalEvents(now)
        } catch (e: Exception) {
            Log.e("ORVIO_SYNC", "Error syncing external safety data", e)
        }
    }

    private suspend fun fetchFogoCruzadoOccurrences(): List<ExternalRiskEntity> = withContext(Dispatchers.IO) {
        val results = mutableListOf<ExternalRiskEntity>()
        try {
            // Note: Fogo Cruzado API usually requires an AUTH header.
            // For public anonymous token, it's often a fixed UUID provided by their service.
            val url = URL("https://api.focuz.com.br/v2/occurrences?idState=2") // Example state 2 (RJ)
            val connection = url.openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "OrvioNavigation/1.0")
            // connection.setRequestProperty("Authorization", "Bearer PUBLIC_TOKEN") // If needed
            
            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(response)
                val data = root.getJSONArray("data")
                
                for (i in 0 until data.length()) {
                    val occ = data.getJSONObject(i)
                    results.add(ExternalRiskEntity(
                        id = "fc_${occ.getString("id")}",
                        latitude = occ.getString("latitude").toDouble(),
                        longitude = occ.getString("longitude").toDouble(),
                        severity = if (occ.getBoolean("policeAction")) "critical" else "high",
                        description = occ.optString("address", "Tiroteio relatado") + 
                                     (if (occ.optBoolean("massacre")) " [CHACINA]" else ""),
                        type = "shooting",
                        source = "Fogo Cruzado",
                        expiresAt = System.currentTimeMillis() + 10800000 // 3h
                    ))
                }
            }
        } catch (e: Exception) {
            Log.e("EXTERNAL_SYNC", "Error fetching Fogo Cruzado data: ${e.message}")
        }
        results
    }

    private suspend fun fetchSSPEventsFromSupabase(): List<ExternalRiskEntity> = withContext(Dispatchers.IO) {
        val results = mutableListOf<ExternalRiskEntity>()
        try {
            // Buscando eventos do Supabase unificado
            val events = supabase.from("safety_events")
                .select()
                .decodeList<SafetyEventSupabase>()
            
            events.forEach { event ->
                results.add(ExternalRiskEntity(
                    id = "sb_${event.id}",
                    latitude = event.lat,
                    longitude = event.lng,
                    severity = event.severity,
                    description = event.description,
                    type = event.type,
                    source = event.source,
                    expiresAt = event.expires_at ?: (System.currentTimeMillis() + 86400000) // 24h default
                ))
            }
        } catch (e: Exception) {
            Log.e("EXTERNAL_SYNC", "Error fetching Supabase data: ${e.message}")
        }
        results
    }



    /**
     * Returns currently active external events for risk calculation.
     */
    fun getActiveEvents(): List<ExternalRiskEntity> {
        return dao.getActiveExternalEvents(System.currentTimeMillis())
    }
}
