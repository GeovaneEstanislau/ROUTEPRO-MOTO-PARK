package com.contextual.navigation.ui

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.contextual.navigation.ai.NavigationAI
import com.contextual.navigation.data.ExternalRiskEntity
import com.contextual.navigation.logic.LocationSuggestion
import com.contextual.navigation.logic.RouteSegment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint

class MainViewModel : ViewModel() {

    // UI States
    var userLocation = mutableStateOf<GeoPoint?>(null)
        private set
    
    var userBearing = mutableStateOf(0f)
        private set
        
    var currentSpeed = mutableStateOf(0.0)
        private set
        
    var maxSpeedLimit = mutableStateOf(60.0)
        private set
        
    var isNavigating = mutableStateOf(false)
        private set
        
    var routePoints = mutableStateOf<List<GeoPoint>>(emptyList())
        private set
        
    var routeSegments = mutableStateOf<List<RouteSegment>>(emptyList())
        private set
        
    val suggestions = mutableStateListOf<LocationSuggestion>()
    
    val activeExternalEvents = mutableStateListOf<ExternalRiskEntity>()
    
    var isSilentConfirmationActive = mutableStateOf(false)
        private set

    var isMapLockActive = mutableStateOf(true)
        private set
        
    var destinationPoint = mutableStateOf<GeoPoint?>(null)
        private set

    // Actions
    fun updateLocation(lat: Double, lng: Double, speedKmh: Double, bearing: Float?) {
        userLocation.value = GeoPoint(lat, lng)
        currentSpeed.value = speedKmh
        bearing?.let { userBearing.value = it }
    }

    fun setSpeedLimit(limit: Double) {
        maxSpeedLimit.value = limit
    }

    fun setNavigating(navigating: Boolean) {
        isNavigating.value = navigating
        if (!navigating) {
            routePoints.value = emptyList()
            routeSegments.value = emptyList()
        }
    }

    fun updateRoute(points: List<GeoPoint>, segments: List<RouteSegment>) {
        routePoints.value = points
        routeSegments.value = segments
    }

    fun clearSuggestions() {
        suggestions.clear()
    }

    fun addSuggestions(newSuggestions: List<LocationSuggestion>) {
        suggestions.clear()
        suggestions.addAll(newSuggestions)
    }

    fun updateExternalEvents(events: List<ExternalRiskEntity>) {
        activeExternalEvents.clear()
        activeExternalEvents.addAll(events)
    }

    fun setSilentConfirmation(active: Boolean) {
        isSilentConfirmationActive.value = active
    }

    fun setMapLock(active: Boolean) {
        isMapLockActive.value = active
    }

    fun updateDestination(point: GeoPoint?) {
        destinationPoint.value = point
    }
}
