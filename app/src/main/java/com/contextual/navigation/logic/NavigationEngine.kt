package com.contextual.navigation.logic

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.contextual.navigation.ai.NavigationAI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import org.osmdroid.util.GeoPoint
import kotlin.math.*

/**
 * ORVIO NAVIGATION ENGINE
 * Coordinates routing, risk evaluation, and intelligent alerting.
 */
class NavigationEngine(
    private val riskEngine: RiskEngine,
    private val navigationAI: NavigationAI,
    private val voiceAlertManager: VoiceAlertManager,
    private val speedLimitManager: SpeedLimitManager,
    private val context: Context
) {
    private val _currentRoute = MutableLiveData<AdaptiveRoutingEngine.SmartRoute?>()
    val currentRoute: LiveData<AdaptiveRoutingEngine.SmartRoute?> = _currentRoute

    private val _routeSegments = MutableLiveData<List<RouteSegment>>()
    val routeSegments: LiveData<List<RouteSegment>> = _routeSegments

    private var offRouteCount = 0
    private val OFF_ROUTE_THRESHOLD_DISTANCE = 0.07 // 70 metros
    private val OFF_ROUTE_THRESHOLD_COUNT = 3 // 3 segundos de desvio

    var onRerouteRequired: (() -> Unit)? = null

    private val scope = CoroutineScope(Dispatchers.Main)

    /**
     * Sets and activates a smart route.
     */
    fun activateRoute(smartRoute: AdaptiveRoutingEngine.SmartRoute) {
        _currentRoute.value = smartRoute
        _routeSegments.value = smartRoute.segments
        offRouteCount = 0
        
        // Initial feedback
        voiceAlertManager.speak(smartRoute.explanation)
    }

    /**
     * Monitors user progress and issues real-time alerts.
     */
    fun onLocationUpdate(userLat: Double, userLng: Double, currentSpeed: Double) {
        val route = _currentRoute.value ?: return
        val segments = route.segments
        
        // 1. Off-Route Detection
        var minDistance = Double.MAX_VALUE
        segments.forEach { segment ->
            val d = distanceToSegment(userLat, userLng, segment.startLat, segment.startLng, segment.endLat, segment.endLng)
            if (d < minDistance) minDistance = d
        }

        if (minDistance > OFF_ROUTE_THRESHOLD_DISTANCE) {
            offRouteCount++
            if (offRouteCount >= OFF_ROUTE_THRESHOLD_COUNT) {
                offRouteCount = 0
                onRerouteRequired?.invoke()
            }
        } else {
            offRouteCount = 0
        }

        // 2. Real-time alerts based on segments
        segments.forEach { segment ->
            val dist = calculateDistance(userLat, userLng, segment.startLat, segment.startLng)
            
            // Real-time anomaly detection
            val anomaly = speedLimitManager.detectAnomaly(currentSpeed, segment.maxSpeed)
            if (anomaly > 0.5) {
                // Potential danger or anomaly detected
            }

            if (dist < 0.2) { // Within 200m of a segment start
                if (segment.riskScore > 0.5 && segment.alert != null) {
                    voiceAlertManager.issueAlert(RiskEngine.RiskLevel.HIGH, "Atenção: ${segment.alert}")
                }
            }
        }
    }

    fun clearRoute() {
        _currentRoute.value = null
        _routeSegments.value = emptyList()
        offRouteCount = 0
    }

    fun shutdown() {
        clearRoute()
        scope.cancel()
    }

    /**
     * Calcula a distância de um ponto até um segmento de reta (mínima distância).
     */
    private fun distanceToSegment(px: Double, py: Double, x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val l2 = calculateDistance(x1, y1, x2, y2).pow(2.0)
        if (l2 == 0.0) return calculateDistance(px, py, x1, y1)
        
        var t = ((px - x1) * (x2 - x1) + (py - y1) * (y2 - y1)) / l2
        t = max(0.0, min(1.0, t))
        
        return calculateDistance(px, py, x1 + t * (x2 - x1), y1 + t * (y2 - y1))
    }

    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2.0) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2.0)
        val c = 2 * atan2(sqrt(a), sqrt(1.0 - a))
        return r * c
    }
}
