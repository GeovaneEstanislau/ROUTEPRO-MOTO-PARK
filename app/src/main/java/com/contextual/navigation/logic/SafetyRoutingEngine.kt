package com.contextual.navigation.logic

import android.content.Context
import com.contextual.navigation.data.NavigationDao

class SafetyRoutingEngine(private val dao: NavigationDao) {

    data class RoutePoint(val lat: Double, val lon: Double, val timestamp: Long)
    
    private val recurringRoutes = mutableListOf<List<RoutePoint>>()
    private val currentLearningSession = mutableListOf<RoutePoint>()

    fun recordPoint(lat: Double, lon: Double) {
        currentLearningSession.add(RoutePoint(lat, lon, System.currentTimeMillis()))
    }

    fun finalizeRoute() {
        if (currentLearningSession.isNotEmpty()) {
            recurringRoutes.add(currentLearningSession.toList())
            currentLearningSession.clear()
        }
    }

    fun evaluateCurrentPosition(lat: Double, lon: Double) {
        // Lógica de avaliação silenciosa
    }

    fun calculateLocalRiskScore(lat: Double, lon: Double): Double {
        val hotspots = dao.findHotspotsNearby(lat - 0.01, lat + 0.01, lon - 0.01, lon + 0.01)
        return if (hotspots.isNotEmpty()) 0.9 else 0.1
    }

    fun evaluateSafetyScore(lat: Double, lon: Double, context: Context): String {
        val riskFactor = calculateLocalRiskScore(lat, lon)
        
        // Função auxiliar para obter string de forma segura sem depender da classe R estática
        val getStringRes = { name: String ->
            val id = context.resources.getIdentifier(name, "string", context.packageName)
            if (id != 0) context.getString(id) else name
        }

        return when {
            riskFactor < 0.3 -> getStringRes("risk_low")
            riskFactor < 0.7 -> getStringRes("risk_medium")
            else -> getStringRes("risk_high")
        }
    }

    fun getRecurringRoutesCount() = recurringRoutes.size
}
