package com.contextual.navigation.logic

import android.graphics.Color
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.UrbanEventEntity
import org.osmdroid.util.GeoPoint
import kotlin.math.exp
import kotlin.math.pow

class UrbanHeatmapEngine(private val dao: NavigationDao) {

    data class HeatPoint(val location: GeoPoint, val intensity: Float, val color: Int)

    fun getHeatmapPoints(center: GeoPoint, radiusKm: Double): List<HeatPoint> {
        val deltaLat = radiusKm / 111.0
        val deltaLon = radiusKm / (111.0 * Math.cos(Math.toRadians(center.latitude)))
        
        val events = dao.getUrbanEventsNearby(
            center.latitude - deltaLat, center.latitude + deltaLat,
            center.longitude - deltaLon, center.longitude + deltaLon
        )

        return events.map { event ->
            val intensity = calculateIntensity(event)
            HeatPoint(
                GeoPoint(event.latitude, event.longitude),
                intensity,
                getColorForAttentionLevel(event.attentionLevel)
            )
        }
    }

    private fun calculateIntensity(event: UrbanEventEntity): Float {
        // Gaussian falloff simulation or just a confidence-based intensity
        return event.confidence * (event.attentionLevel.toFloat() / 3.0f)
    }

    private fun getColorForAttentionLevel(level: Int): Int {
        return when (level) {
            0 -> Color.argb(100, 0, 0, 255)    // Blue
            1 -> Color.argb(120, 0, 255, 0)    // Green
            2 -> Color.argb(150, 255, 255, 0)  // Yellow
            3 -> Color.argb(180, 255, 0, 0)    // Red
            else -> Color.TRANSPARENT
        }
    }
}
