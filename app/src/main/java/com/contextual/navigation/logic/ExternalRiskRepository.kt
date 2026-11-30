package com.contextual.navigation.logic

import android.util.Log
import com.contextual.navigation.data.ExternalRiskEntity
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.SafetyEventSupabase
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * REPOSITÓRIO DE RISCO EXTERNO - Orvio Evolution
 * Requisito #3: Consulta eventos externos e gerencia cache local.
 */
class ExternalRiskRepository(
    private val dao: NavigationDao,
    private val supabase: SupabaseClient
) {
    private val tag = "ExternalRiskRepo"

    /**
     * Sincroniza eventos do Supabase para o banco local.
     */
    suspend fun syncExternalEvents() = withContext(Dispatchers.IO) {
        try {
            val now = System.currentTimeMillis()
            
            // 1. Limpa expirados
            dao.clearExpiredExternalEvents(now)

            // 2. Busca novos eventos (external_security_events no Supabase)
            // Nota: Usando SafetyEventSupabase como modelo, mas na tabela 'external_security_events'
            val remoteEvents = supabase.from("external_security_events").select {
                filter {
                    gt("expires_at", now)
                }
            }.decodeList<SafetyEventSupabase>()

            val entities = remoteEvents.map { event ->
                ExternalRiskEntity(
                    id = "ext_${event.id}",
                    latitude = event.lat,
                    longitude = event.lng,
                    severity = event.severity,
                    description = event.description,
                    type = event.type,
                    source = event.source,
                    expiresAt = event.expires_at ?: (now + 3600000) // Default 1h
                )
            }

            // 3. Salva no cache
            dao.saveExternalEvents(entities)
            Log.d(tag, "Sincronizados ${entities.size} eventos externos.")
        } catch (e: Exception) {
            Log.e(tag, "Falha ao sincronizar eventos externos: ${e.message}")
        }
    }

    /**
     * Retorna eventos ativos próximos a uma localização.
     */
    suspend fun getNearbyExternalRisks(lat: Double, lng: Double, radiusDegrees: Double = 0.05): List<ExternalRiskEntity> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        return@withContext dao.getActiveExternalEvents(now).filter {
            val dLat = Math.abs(it.latitude - lat)
            val dLng = Math.abs(it.longitude - lng)
            dLat < radiusDegrees && dLng < radiusDegrees
        }
    }
}
