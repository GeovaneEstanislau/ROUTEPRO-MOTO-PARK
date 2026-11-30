package com.contextual.navigation.logic

import java.util.Date

/**
 * Representa um evento da Secretaria de Segurança Pública (SSP) ou evento manual.
 */
data class SSPEvent(
    val locationName: String,
    val lat: Double,
    val lng: Double,
    val crimeType: String,
    val severity: String, // "alta", "media", "baixa"
    val timestamp: Date,
    val notes: String? = null
)

/**
 * Representa um segmento de rota para análise de risco e telemetria inteligente.
 */
data class RouteSegment(
    val startLat: Double,
    val startLng: Double,
    val endLat: Double,
    val endLng: Double,
    var riskScore: Double = 0.0,
    var alert: String? = null,
    val manualEvents: MutableList<String> = mutableListOf(), // buraco, animal, blitz
    
    // Novas propriedades para Evolução Orvio
    var maxSpeed: Double = 60.0,          // Limite oficial da via
    var recommendedSpeed: Double = 48.0,  // Velocidade sugerida (segurança + fluidez)
    var trafficLevel: Double = 0.0,       // 0.0 (livre) a 1.0 (congestionado)
    var roadType: String = "urban",       // residential, urban, avenue, highway
    var weatherSeverity: Double = 0.0     // 0.0 (limpo) a 1.0 (crítico)
)

data class LocationSuggestion(
    val displayTitle: String,
    val displaySubtitle: String,
    val lat: Double,
    val lon: Double,
    val displayName: String = "",
    val confidenceScore: Float = 0.0f
)

data class ExternalEvent(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val type: String,
    val severity: String,
    val timestamp: Long,
    val source: String,
    val description: String
)
