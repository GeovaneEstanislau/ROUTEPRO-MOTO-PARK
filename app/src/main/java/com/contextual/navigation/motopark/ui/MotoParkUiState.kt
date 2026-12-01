package com.contextual.navigation.motopark.ui

import com.contextual.navigation.delivery.DeliveryStop
import com.contextual.navigation.motopark.domain.CityViewportConfig
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingContribution
import com.contextual.navigation.motopark.domain.ParkingFilterState
import com.contextual.navigation.motopark.domain.ParkingImportMetadata
import com.contextual.navigation.motopark.domain.ParkingPointWithDistance
import com.contextual.navigation.motopark.geo.MapTileProviderSpec
import com.contextual.navigation.motopark.geo.MotoParkMapProviders

enum class MotoParkViewMode {
    MAP,
    LIST
}

/**
 * Coordinates that the map camera should center on via a one-shot request.
 */
data class MapCameraCommand(
    val latitude: Double,
    val longitude: Double,
    val zoom: Double,
    val requestId: Long = System.currentTimeMillis()
)

/**
 * Active delivery context passed into Moto Park when a rider searches parking near a stop.
 */
data class DeliveryBridgeContext(
    val delivery: DeliveryStop,
    val nearbyPointIds: Set<String>
)

data class MotoParkUiState(
    val isLoading: Boolean = true,
    val isSyncing: Boolean = false,
    val isSubmittingSuggestion: Boolean = false,
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
    val viewMode: MotoParkViewMode = MotoParkViewMode.MAP,
    val allPoints: List<MotorcycleParkingPoint> = emptyList(),
    val filteredPoints: List<ParkingPointWithDistance> = emptyList(),
    val selectedPoint: MotorcycleParkingPoint? = null,
    val selectedPointContributions: List<ParkingContribution> = emptyList(),
    val contributions: List<ParkingContribution> = emptyList(),
    val filterState: ParkingFilterState = ParkingFilterState(),
    val cityViewport: CityViewportConfig = CityViewportConfig.BELO_HORIZONTE,
    val cameraCommand: MapCameraCommand? = null,
    val userLatitude: Double? = null,
    val userLongitude: Double? = null,
    val hasLocationPermission: Boolean = false,
    val isOnline: Boolean = true,
    val latestImportMetadata: ParkingImportMetadata? = null,
    val tileProviderSpec: MapTileProviderSpec = MotoParkMapProviders.OSM_STANDARD,
    val isPickingCoordinateForSuggestion: Boolean = false,
    val pickedCoordinateForSuggestion: Pair<Double, Double>? = null,
    val showSuggestionForm: Boolean = false,
    val pointPendingReport: MotorcycleParkingPoint? = null,
    val pointPendingUpdateSuggestion: MotorcycleParkingPoint? = null,
    val deliveryBridgeContext: DeliveryBridgeContext? = null
)
