package com.contextual.navigation.logic

import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.RouteEntity
import java.util.Date

class UrbanSafetyLearningEngine(private val dao: NavigationDao) {

    data class TelemetryPoint(val lat: Double, val lon: Double, val timestamp: Long)
    
    private val currentTrack = mutableListOf<TelemetryPoint>()

    fun recordPoint(lat: Double, lon: Double) {
        currentTrack.add(TelemetryPoint(lat, lon, System.currentTimeMillis()))
    }

    fun finishTrip(): String {
        if (currentTrack.isEmpty()) return "Trajeto vazio."
        
        val pointsJson = serializeTrack(currentTrack)
        val matchedRoute = dao.getAllRoutes().find { it.pointsJson == pointsJson }

        return if (matchedRoute != null) {
            dao.incrementFrequency(matchedRoute.id, System.currentTimeMillis())
            "Rota '${matchedRoute.name}' reconhecida e frequência incrementada."
        } else {
            val newRoute = RouteEntity(name = "Trajeto em ${Date()}", pointsJson = pointsJson)
            dao.saveRoute(newRoute)
            "Novo padrão de rota salvo no banco Room."
        }.also {
            currentTrack.clear()
        }
    }

    private fun serializeTrack(track: List<TelemetryPoint>): String {
        return "points_data_size_${track.size}"
    }
}
