package com.contextual.navigation.logic

import android.util.Log
import org.osmdroid.util.GeoPoint

/**
 * Motor de Decisão de Navegação Local.
 * Detecta momentos de perigo iminente e gerencia exibição de sugestões/anúncios.
 */
class NavigationDecisionEngine(private val riskEngine: RiskEngine) {

    private val tag = "DecisionEngine"

    // Limites para detecção de manobras perigosas
    private val speedLimit = 110.0 // km/h
    private val decelerationThreshold = -3.0 // m/s² (frenagem brusca)

    data class Decision(
        val intent: String,
        val action: () -> Unit = {},
        val alertMessage: String? = null
    )

    /**
     * Verifica se o veículo está em uma manobra ou situação perigosa.
     */
    fun isInDangerousManeuver(speedKmh: Double, acceleration: Double): Boolean {
        val isHighSpeed = speedKmh > speedLimit
        val isHardBraking = acceleration < decelerationThreshold
        
        if (isHighSpeed || isHardBraking) {
            Log.w(tag, "PERIGO DETECTADO! Velocidade: $speedKmh km/h, Accel: $acceleration. Bloqueando distrações.")
            return true
        }
        return false
    }

    /**
     * Define se é seguro exibir anúncios ou sugestões baseadas no risco e manobra.
     */
    fun isSafeToShowSuggestions(speedKmh: Double, acceleration: Double, riskScore: Float): Boolean {
        val dangerous = isInDangerousManeuver(speedKmh, acceleration)
        val highRiskArea = riskScore > 0.7f
        
        val safe = !dangerous && !highRiskArea
        Log.d(tag, "Momento Seguro: $safe (Dangerous: $dangerous, HighRisk: $highRiskArea)")
        return safe
    }

    /**
     * Interpreta comandos de voz de forma estruturada.
     */
    fun interpretCommand(text: String): String {
        val t = text.uppercase()
        return when {
            t.contains("EVITAR") || t.contains("PERIGOSA") || t.contains("SEGURA") -> "AVOID_HIGH_RISK"
            t.contains("PARAR") || t.contains("ENCERRAR") || t.contains("SAIR") -> "STOP_NAVIGATION"
            t.contains("GRAVAR") || t.contains("DASHCAM") -> "START_RECORDING"
            t.contains("RÁPIDA") || t.contains("VELOZ") -> "FASTEST_ROUTE"
            else -> "UNKNOWN"
        }
    }

    /**
     * Avalia se a rota atual precisa de desvio baseado no risco detectado à frente.
     */
    fun shouldRecalculate(currentPath: List<GeoPoint>, threshold: Float = 0.7f): Boolean {
        val pointsToCheck = currentPath.take(5)
        pointsToCheck.forEach { point ->
            val result = riskEngine.calculateRisk(point.latitude, point.longitude)
            if (result.score > threshold) {
                Log.d(tag, "Risco alto à frente (${result.score}). Sugerindo recálculo.")
                return true
            }
        }
        return false
    }
}
