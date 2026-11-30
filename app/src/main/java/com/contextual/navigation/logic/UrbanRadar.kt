package com.contextual.navigation.logic

import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.UrbanEventEntity
import kotlin.math.abs

class UrbanRadar(private val dao: NavigationDao) {

    private var lastSpeed: Float = 0f
    private val speedHistory = mutableListOf<Float>()

    fun processSensorData(lat: Double, lon: Double, speed: Float, accelX: Float, accelY: Float, accelZ: Float) {
        speedHistory.add(speed)
        if (speedHistory.size > 10) speedHistory.removeAt(0)

        // Pattern detection: Sudden stop
        if (lastSpeed > 10f && speed < 2f) {
            generateProbabilisticEvent(lat, lon, "SUDDEN_STOP", 2)
        }

        // Pattern detection: Erratic movement (High acceleration)
        val totalAccel = abs(accelX) + abs(accelY) + abs(accelZ)
        if (totalAccel > 25f) {
            generateProbabilisticEvent(lat, lon, "ANOMALY_ACCEL", 1)
        }

        lastSpeed = speed
    }

    private fun generateProbabilisticEvent(lat: Double, lon: Double, type: String, level: Int) {
        val event = UrbanEventEntity(
            latitude = lat,
            longitude = lon,
            eventType = type,
            attentionLevel = level,
            confidence = 0.6f
        )
        dao.insertUrbanEvent(event)
    }
}
