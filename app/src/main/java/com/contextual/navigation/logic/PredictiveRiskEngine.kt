package com.contextual.navigation.logic

import com.contextual.navigation.data.NavigationDao
import java.util.*

class PredictiveRiskEngine(private val dao: NavigationDao) {

    /**
     * Prediz o nível de risco baseado no histórico de eventos, hora do dia e localização.
     */
    fun predictRisk(lat: Double, lon: Double): Int {
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        
        // Busca eventos num raio de 500m
        val nearbyEvents = dao.getUrbanEventsNearby(lat - 0.005, lat + 0.005, lon - 0.005, lon + 0.005)
        
        if (nearbyEvents.isEmpty()) return 0

        var baseRisk = nearbyEvents.map { it.attentionLevel }.average().toInt()

        // Fatores preditivos: Maior risco à noite (18h - 05h)
        if (hour >= 18 || hour <= 5) {
            baseRisk += 1
        }

        return baseRisk.coerceIn(0, 3)
    }
}
