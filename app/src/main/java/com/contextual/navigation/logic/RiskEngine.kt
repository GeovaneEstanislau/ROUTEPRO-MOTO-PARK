package com.contextual.navigation.logic

import com.contextual.navigation.data.ExternalRiskEntity
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.UrbanEventEntity
import java.util.*
import kotlin.math.*

/**
 * ORVIO ADVANCED RISK ENGINE
 * High-performance, multi-factor risk calculation for urban safety.
 */
class RiskEngine(private val dao: NavigationDao) {

    enum class RiskLevel { LOW, MODERATE, HIGH, CRITICAL }

    data class RiskResult(
        val score: Float,
        val level: RiskLevel,
        val explanation: String
    )

    // Constants for calculation
    private val DECAY_HALF_LIFE_MS = 3600000L // 1 hour
    private val NIGHT_START_HOUR = 18
    private val NIGHT_END_HOUR = 6

    /**
     * Calculates risk for a single coordinate.
     */
    fun calculateRisk(
        lat: Double,
        lng: Double,
        externalEvents: List<ExternalRiskEntity> = emptyList(),
        localEvents: List<UrbanEventEntity> = emptyList(),
        telemetryAnomaly: Float = 0f
    ): RiskResult {
        val now = System.currentTimeMillis()
        val calendar = Calendar.getInstance()
        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)

        // 1. External & Historical Risk (High weight)
        var baseRisk = 0.0f
        externalEvents.forEach { event ->
            val severityWeight = when (event.severity.lowercase()) {
                "critical" -> 1.0f
                "high" -> 0.7f
                "medium" -> 0.4f
                else -> 0.2f
            }
            val dist = sqrt((event.latitude - lat).pow(2.0) + (event.longitude - lng).pow(2.0))
            if (dist < 0.005) { // ~500m
                baseRisk = max(baseRisk, severityWeight)
            }
        }

        // 2. User Reported Events with Time Decay
        var eventDensityRisk = 0.0f
        localEvents.forEach { event ->
            val age = now - event.timestamp
            val decay = 2.0.pow(-age.toDouble() / DECAY_HALF_LIFE_MS).toFloat()
            val severity = event.attentionLevel / 3.0f
            
            val dist = sqrt((event.latitude - lat).pow(2.0) + (event.longitude - lng).pow(2.0))
            if (dist < 0.003) { // ~300m
                eventDensityRisk += severity * decay * event.confidence
            }
        }
        eventDensityRisk = min(eventDensityRisk, 1.0f)

        // 3. Time Context (Night Factor)
        val isNight = currentHour >= NIGHT_START_HOUR || currentHour <= NIGHT_END_HOUR
        val timeMultiplier = if (isNight) 1.2f else 1.0f

        // 4. Telemetry Anomalies
        val anomalyRisk = min(telemetryAnomaly, 1.0f)

        // Composite Score Calculation
        var finalScore = (baseRisk * 0.4f) + (eventDensityRisk * 0.3f) + (anomalyRisk * 0.2f)
        if (isNight && finalScore > 0.1) finalScore *= timeMultiplier

        finalScore = finalScore.coerceIn(0.0f, 1.0f)

        val level = when {
            finalScore < 0.25f -> RiskLevel.LOW
            finalScore < 0.50f -> RiskLevel.MODERATE
            finalScore < 0.75f -> RiskLevel.HIGH
            else -> RiskLevel.CRITICAL
        }

        val explanation = when (level) {
            RiskLevel.LOW -> "Área com histórico estável."
            RiskLevel.MODERATE -> "Atenção: Relatos moderados na região."
            RiskLevel.HIGH -> "Alerta: Atividade suspeita recente detectada."
            RiskLevel.CRITICAL -> "Perigo: Área de alto risco reportada."
        }

        return RiskResult(finalScore, level, explanation)
    }

    /**
     * Legacy/Compatibility method
     */
    fun calculateRiskScore(lat: Double, lng: Double): Float {
        return calculateRisk(lat, lng).score
    }

    /**
     * Batch evaluation for route segments.
     */
    fun evaluateSegments(
        segments: List<RouteSegment>,
        externalEvents: List<ExternalRiskEntity>,
        localEvents: List<UrbanEventEntity>
    ) {
        segments.forEach { segment ->
            val res = calculateRisk(segment.startLat, segment.startLng, externalEvents, localEvents)
            segment.riskScore = res.score.toDouble()
            segment.alert = if (res.level != RiskLevel.LOW) res.explanation else null
        }
    }

    /**
     * Adds a manual event to a segment.
     */
    fun addManualEvent(segment: RouteSegment, eventType: String) {
        segment.manualEvents.add(eventType)
        // In a real app, this might also save to DAO as an UrbanEventEntity
        dao.insertUrbanEvent(UrbanEventEntity(
            latitude = segment.startLat,
            longitude = segment.startLng,
            eventType = eventType,
            attentionLevel = 2,
            confidence = 1.0f
        ))
    }
}
