package com.contextual.navigation.data

import kotlinx.serialization.Serializable

/**
 * Representação do usuário no Supabase com Sistema de Reputação.
 */
@Serializable
data class UserSupabase(
    val id: String,
    val name: String,
    val email: String,
    val reports_sent: Int = 0,
    val reports_confirmed: Int = 0,
    val reports_denied: Int = 0,
    val reputation: Float = 1.0f,
    val last_active: Long = System.currentTimeMillis()
)

/**
 * Tabela de corridas/trajetos.
 */
@Serializable
data class RideSupabase(
    val id: String? = null,
    val user_id: String,
    val start_lat: Double,
    val start_lng: Double,
    val end_lat: Double,
    val end_lng: Double,
    val start_time: Long,
    var end_time: Long? = null,
    var status: String = "active" // active, completed, cancelled
)

/**
 * Modelo Unificado de Inteligência Urbana (Safety Events).
 * Integra dados de usuários, APIs externas e histórico.
 */
@Serializable
data class SafetyEventSupabase(
    val id: Long? = null,
    val ride_id: String? = null,
    val user_id: String? = null,
    val type: String, // assault, robbery, traffic, weather, infrastructure
    val title: String,
    val lat: Double,
    val lng: Double,
    val severity: String, // low, medium, high, critical
    val source: String, // user, ssp, weather_api, traffic_api
    val description: String,
    val created_at: Long = System.currentTimeMillis(),
    val expires_at: Long? = null,
    val confirmation_count: Int = 0
)

/**
 * Telemetria em tempo real para detecção de anomalias.
 */
@Serializable
data class TelemetrySupabase(
    val ride_id: String,
    val lat: Double,
    val lng: Double,
    val speed: Double,
    val speed_limit: Double = 0.0,
    val acceleration_z: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Legado UrbanEventSupabase para compatibilidade com partes não migradas.
 */
@Serializable
data class UrbanEventSupabase(
    val id: Long? = null,
    val ride_id: String? = null,
    val type: String,
    val title: String,
    val lat: Double,
    val lng: Double,
    val severity: String,
    val description: String,
    val timestamp: Long = System.currentTimeMillis()
)
