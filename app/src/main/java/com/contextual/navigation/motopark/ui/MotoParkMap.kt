package com.contextual.navigation.motopark.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.contextual.navigation.R
import com.contextual.navigation.motopark.data.NewParkingSuggestionInput
import com.contextual.navigation.motopark.domain.CityViewportConfig
import com.contextual.navigation.motopark.domain.ContributionType
import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingType
import com.contextual.navigation.motopark.domain.ParkingPointWithDistance
import com.contextual.navigation.motopark.geo.MapTileProviderSpec
import com.contextual.navigation.motopark.geo.MotoParkMapProviders
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.util.Locale

/**
 * Provider-abstracted map view for Moto Park.
 * Currently backed by osmdroid with explicit tile usage compliance and easy future swap
 * (e.g. MapLibre or custom commercial tile providers).
 */
@Composable
fun MotoParkMap(
    points: List<ParkingPointWithDistance>,
    selectedPoint: MotorcycleParkingPoint?,
    cityViewport: CityViewportConfig,
    cameraCommand: MapCameraCommand?,
    userLatitude: Double?,
    userLongitude: Double?,
    tileProviderSpec: MapTileProviderSpec,
    isPickingCoordinate: Boolean,
    deliveryLatitude: Double?,
    deliveryLongitude: Double?,
    deliveryLabel: String?,
    onMarkerSelected: (MotorcycleParkingPoint) -> Unit,
    onMapCoordinatePicked: (Double, Double) -> Unit,
    onMapEmptyTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnMarkerSelected by rememberUpdatedState(onMarkerSelected)
    val currentOnMapCoordinatePicked by rememberUpdatedState(onMapCoordinatePicked)
    val currentOnMapEmptyTap by rememberUpdatedState(onMapEmptyTap)
    val currentIsPicking by rememberUpdatedState(isPickingCoordinate)
    val activeDeliveryLabel = stringResource(R.string.motopark_active_delivery)
    val userLocationLabel = stringResource(R.string.motopark_user_location)

    var lastAppliedCameraRequestId by remember { mutableLongStateOf(-1L) }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(MotoParkMapProviders.toOsmdroidTileSource(tileProviderSpec))
            setMultiTouchControls(true)
            setUseDataConnection(true)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
            maxZoomLevel = 19.5

            // High-contrast dark tile styling consistent with Orvio's NavigationUI
            val invertMatrix = ColorMatrix().apply {
                set(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(invertMatrix))

            controller.setZoom(cityViewport.defaultZoom)
            controller.setCenter(GeoPoint(cityViewport.centerLatitude, cityViewport.centerLongitude))
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_DESTROY -> mapView.onDetach()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                // Update tile source if configuration changed
                val expectedName = MotoParkMapProviders.toOsmdroidTileSource(tileProviderSpec).name()
                if (view.tileProvider.tileSource.name() != expectedName) {
                    view.setTileSource(MotoParkMapProviders.toOsmdroidTileSource(tileProviderSpec))
                }

                // Clear and rebuild overlays deterministically
                view.overlays.clear()

                // 1. Tap receiver (either coordinate picking or empty map deselect)
                val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                        if (p == null) return false
                        if (currentIsPicking) {
                            currentOnMapCoordinatePicked(p.latitude, p.longitude)
                            return true
                        }
                        currentOnMapEmptyTap()
                        return false
                    }

                    override fun longPressHelper(p: GeoPoint?): Boolean {
                        if (p == null) return false
                        if (currentIsPicking) {
                            currentOnMapCoordinatePicked(p.latitude, p.longitude)
                            return true
                        }
                        return false
                    }
                })
                view.overlays.add(eventsOverlay)

                // 2. Parking markers
                points.forEach { item ->
                    val point = item.point
                    val isSelected = selectedPoint?.id == point.id
                    val marker = Marker(view).apply {
                        id = "parking_${point.id}"
                        position = GeoPoint(point.latitude, point.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = point.name
                        snippet = point.address
                        icon = MotoParkMarkerRenderer.getMarkerDrawable(
                            context = view.context,
                            status = point.verificationStatus,
                            isSelected = isSelected
                        )
                        setOnMarkerClickListener { _, _ ->
                            currentOnMarkerSelected(point)
                            true
                        }
                    }
                    view.overlays.add(marker)
                }

                // 3. Optional delivery destination reference marker
                if (CoordinateValidator.isValidWgs84(deliveryLatitude, deliveryLongitude)) {
                    val delMarker = Marker(view).apply {
                        id = "delivery_target"
                        position = GeoPoint(deliveryLatitude!!, deliveryLongitude!!)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        title = deliveryLabel ?: activeDeliveryLabel
                        icon = ContextCompat.getDrawable(view.context, android.R.drawable.ic_menu_mylocation)
                    }
                    view.overlays.add(delMarker)
                }

                // 4. User GPS marker when authorized and available
                if (CoordinateValidator.isValidWgs84(userLatitude, userLongitude)) {
                    val userMarker = Marker(view).apply {
                        id = "user_gps"
                        position = GeoPoint(userLatitude!!, userLongitude!!)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        title = userLocationLabel
                        icon = ContextCompat.getDrawable(view.context, R.drawable.ic_navigation_arrow)
                    }
                    view.overlays.add(userMarker)
                }

                // 5. Execute one-shot camera commands cleanly
                if (cameraCommand != null && cameraCommand.requestId != lastAppliedCameraRequestId) {
                    lastAppliedCameraRequestId = cameraCommand.requestId
                    view.controller.animateTo(
                        GeoPoint(cameraCommand.latitude, cameraCommand.longitude),
                        cameraCommand.zoom,
                        600L
                    )
                }

                view.invalidate()
            }
        )

        // Required OpenStreetMap / Tile attribution badge
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 6.dp),
            color = Color.Black.copy(alpha = 0.6f),
            shape = RoundedCornerShape(6.dp)
        ) {
            Text(
                text = tileProviderSpec.attribution,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
