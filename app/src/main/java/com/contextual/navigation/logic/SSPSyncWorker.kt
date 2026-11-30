package com.contextual.navigation.logic

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.contextual.navigation.data.*
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from

/**
 * WORKER DE SINCRONIZAÇÃO DE DADOS - Orvio Evolution
 * Requisito #6: Mobile Performance Optimization.
 * Sincroniza dados da SSP (Fogo Cruzado) e Supabase em background.
 */
class SSPSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val tag = "SSPSyncWorker"
    
    // Configura cliente temporário para o Worker
    private val supabase = createSupabaseClient(
        supabaseUrl = "https://frvsbzelcypzlktoeiuu.supabase.co",
        supabaseKey = "sb_publishable_14daLR5pI2Ea0mexWiz7FQ_xwaJ8jx9"
    ) {
        install(Postgrest)
    }

    override suspend fun doWork(): Result {
        val db = AppDatabase.getInstance(applicationContext)
        val dao = db.navigationDao()


        return try {
            Log.d(tag, "Iniciando Sincronização em Background...")
            
            // 1. Limpa dados expirados do cache local
            dao.clearExpiredHotspots(System.currentTimeMillis())

            // 2. Sincroniza Reputação do Usuário do Supabase para o Local
            val localProfile = dao.getUserProfile()
            localProfile?.let { profile ->
                try {
                    val remoteUser = supabase.from("users").select {
                        filter { eq("id", profile.id) }
                    }.decodeSingleOrNull<UserSupabase>()
                    
                    remoteUser?.let {
                        val updated = profile.copy(
                            reportsConfirmed = it.reports_confirmed,
                            reportsDenied = it.reports_denied,
                            reputationScore = it.reputation
                        )
                        dao.saveUserProfile(updated)
                        Log.d(tag, "Reputação sincronizada: ${it.reputation}")
                    }
                } catch (e: Exception) { Log.e(tag, "Erro sync reputação", e) }
            }

            // 3. Busca eventos globais de alta severidade para cache offline
            try {
                val criticalEvents = supabase.from("safety_events").select {
                    filter { 
                        eq("severity", "critical")
                        // Filtros adicionais de tempo se necessário
                    }
                }.decodeList<SafetyEventSupabase>()
                
                criticalEvents.forEach { event ->
                    dao.saveHotspot(SafetyIncidentEntity(
                        id = "remote_${event.id}",
                        latitude = event.lat,
                        longitude = event.lng,
                        riskLevel = event.severity,
                        description = event.description,
                        type = event.type,
                        timestamp = event.created_at,
                        expiresAt = event.expires_at
                    ))
                }
            } catch (e: Exception) { Log.e(tag, "Erro sync eventos críticos", e) }

            Result.success()
        } catch (e: Exception) {
            Log.e(tag, "Erro crítico no Worker: ${e.message}")
            Result.retry()
        } finally {
            db.close()
        }
    }
}
