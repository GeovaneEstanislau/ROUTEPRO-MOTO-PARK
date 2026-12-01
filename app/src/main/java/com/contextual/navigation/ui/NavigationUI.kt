package com.contextual.navigation.ui

import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.contextual.navigation.R
import com.contextual.navigation.ai.NavigationAI
import com.contextual.navigation.data.ExternalRiskEntity
import com.contextual.navigation.data.TrustedContactEntity
import com.contextual.navigation.data.UserProfileEntity
import com.contextual.navigation.logic.LocationSuggestion
import com.contextual.navigation.logic.RouteSegment
import com.contextual.navigation.logic.UrbanHeatmapEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

// Premium Color Palette
val OrvioNavy = Color(0xFF0A0E21)
val OrvioCyan = Color(0xFF00E5FF)
val OrvioAmber = Color(0xFFFFC107)
val OrvioDanger = Color(0xFFFF1744)
val GlassWhite = Color(0x1AFFFFFF)
val GlassBorder = Color(0x33FFFFFF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavigationScreen(
    isNavigating: Boolean,
    currentSpeed: Double,
    isSafeMoment: Boolean,
    activeRouteName: String,
    userLocation: GeoPoint?,
    userBearing: Float = 0f,
    maxSpeedLimit: Double = 60.0,
    routePoints: List<GeoPoint>,
    routeSegments: List<RouteSegment>,
    routeColor: String,
    isRecording: Boolean,
    heatmapPoints: List<UrbanHeatmapEngine.HeatPoint>,
    onStartNavigation: (LocationSuggestion) -> Unit,
    onStopNavigation: () -> Unit,
    onBindCamera: (PreviewView) -> Unit,
    onMapReady: (MapView) -> Unit,
    navigationAI: NavigationAI,
    onVoiceTrigger: () -> Unit,
    onVoiceTriggerDestination: () -> Unit,
    isSilentConfirmationActive: Boolean,
    onConfirmDanger: () -> Unit,
    userProfile: UserProfileEntity?,
    trustedContacts: List<TrustedContactEntity>,
    onToggleSafetyMode: (Boolean) -> Unit,
    suggestions: List<LocationSuggestion>,
    onQueryChange: (String) -> Unit,
    externalSafetyEvents: List<ExternalRiskEntity> = emptyList(),
    isMapLockActive: Boolean = true,
    onMapInteraction: () -> Unit = {},
    destinationPoint: GeoPoint? = null,
    onOpenMotoPark: () -> Unit = {}
) {
    val isDarkMode = isSystemInDarkTheme()
    var searchQuery by remember { mutableStateOf("") }
    
    // Timer para religar o Lock do Mapa (10 segundos)
    LaunchedEffect(isMapLockActive) {
        if (!isMapLockActive) {
            delay(10000)
            onMapInteraction() // Gambiarra: na verdade queremos resetar o lock. 
                               // Vamos mudar a assinatura para onResetLock
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(OrvioNavy)) {
        // 1. Mapa Base
        OSMMapView(
            modifier = Modifier.fillMaxSize(),
            userLocation = userLocation,
            userBearing = userBearing,
            currentSpeed = currentSpeed,
            routePoints = routePoints,
            routeColor = routeColor,
            onMapReady = onMapReady,
            safetyEvents = externalSafetyEvents,
            isLockActive = isMapLockActive,
            onInteraction = onMapInteraction,
            destinationPoint = destinationPoint
        )

        IconButton(
            onClick = onOpenMotoPark,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 50.dp, end = 20.dp)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                .border(1.dp, GlassBorder, CircleShape)
        ) {
            Icon(
                Icons.Default.LocalParking,
                contentDescription = stringResource(R.string.motopark_action_open),
                tint = Color.White
            )
        }

        // Gradient overlay for better HUD readability
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colors = listOf(OrvioNavy.copy(alpha = 0.4f), Color.Transparent, OrvioNavy.copy(alpha = 0.6f)),
                    startY = 0f, endY = 2000f
                )
            )
        )

        // 2. HUD: Velocidade Real e Limite (Bottom Left)
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isNavigating) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeedLimitSign(limit = maxSpeedLimit.toInt())
                    val currentSegment = routeSegments.firstOrNull()
                    if (currentSegment != null) {
                        RecommendedSpeedGauge(speed = currentSegment.recommendedSpeed)
                    }
                }
            }
            
            SpeedGauge(
                speed = currentSpeed, 
                maxLimit = maxSpeedLimit, 
                hasAlert = currentSpeed > maxSpeedLimit,
                isOscillating = isSilentConfirmationActive,
                onClick = onVoiceTrigger,
                onLongClick = onVoiceTriggerDestination
            )
        }

        // 3. UI de Busca / HUD de Navegação (Top)
        AnimatedVisibility(
            visible = !isNavigating,
            enter = fadeIn() + slideInVertically(),
            exit = fadeOut() + slideOutVertically(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 50.dp, start = 20.dp, end = 20.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SearchBarUI(
                        query = searchQuery,
                        onQueryChange = { 
                            searchQuery = it
                            onQueryChange(it)
                        },
                        onSearch = { 
                            if (suggestions.isNotEmpty()) {
                                onStartNavigation(suggestions.first())
                                searchQuery = ""
                            }
                        }
                    )
                }
                
                if (suggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(0.98f).heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(suggestions) { suggestion ->
                            SuggestionItem(suggestion.displayTitle, suggestion.displaySubtitle, onClick = {
                                onStartNavigation(suggestion)
                                searchQuery = ""
                            })
                        }
                    }
                }
            }
        }

        if (isNavigating) {
            IconButton(
                onClick = { onStopNavigation() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 50.dp, start = 20.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .border(1.dp, GlassBorder, CircleShape)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_exit),
                    tint = Color.White
                )
            }
            
            routeSegments.firstOrNull { it.alert != null }?.let {
                Box(modifier = Modifier.align(Alignment.TopCenter).padding(top = 110.dp, start = 20.dp, end = 20.dp)) {
                    AlertBanner(
                        it.alert ?: stringResource(R.string.alert_default_title),
                        it.riskScore.toFloat(),
                        stringResource(R.string.alert_monitored_area)
                    )
                }
            }
        }

        SOSButton(
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            onClick = { onConfirmDanger() }
        )
        
        if (isRecording) {
            Box(
                modifier = Modifier.size(100.dp, 140.dp).align(Alignment.TopEnd).padding(top = 110.dp, end = 20.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color.Black).border(2.dp, OrvioDanger, RoundedCornerShape(16.dp))
                    .shadow(10.dp, RoundedCornerShape(16.dp))
            ) {
                AndroidView(factory = { ctx -> PreviewView(ctx).apply { onBindCamera(this) } }, modifier = Modifier.fillMaxSize())
                Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(10.dp).background(OrvioDanger, CircleShape))
            }
        }
    }
}

@Composable
fun OSMMapView(
    modifier: Modifier,
    userLocation: GeoPoint?,
    userBearing: Float,
    currentSpeed: Double,
    routePoints: List<GeoPoint>,
    routeColor: String,
    onMapReady: (MapView) -> Unit,
    safetyEvents: List<ExternalRiskEntity> = emptyList(),
    isLockActive: Boolean = true,
    onInteraction: () -> Unit = {},
    destinationPoint: GeoPoint? = null
) {
    AndroidView(
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(org.osmdroid.tileprovider.tilesource.TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(18.5)
                setUseDataConnection(true)
                
                // Aplicando o Visual Dark Mode Premium com Matriz de Cores (Inversão)
                val matrix = android.graphics.ColorMatrix().apply {
                    set(floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f, // Red Invertido
                        0f, -1f, 0f, 0f, 255f, // Green Invertido
                        0f, 0f, -1f, 0f, 255f, // Blue Invertido
                        0f, 0f, 0f, 1f, 0f     // Alpha normal
                    ))
                }
                overlayManager.tilesOverlay.setColorFilter(android.graphics.ColorMatrixColorFilter(matrix))
                
                setOnTouchListener { v, event ->
                    if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                        onInteraction()
                    }
                    false
                }

                onMapReady(this)
            }
        },
        modifier = modifier,
        update = { view ->
            // Polyline
            val polyline = view.overlays.filterIsInstance<Polyline>().firstOrNull() ?: Polyline(view).apply {
                outlinePaint.strokeWidth = 14f
                view.overlays.add(0, this)
            }

            if (routePoints.isNotEmpty()) {
                polyline.setPoints(routePoints)
                polyline.outlinePaint.color = try { 
                    android.graphics.Color.parseColor(routeColor) 
                } catch (e: Exception) { 
                    android.graphics.Color.BLUE 
                }
                polyline.isEnabled = true
            } else {
                polyline.setPoints(emptyList())
                polyline.isEnabled = false
            }

            // Safety Event Markers
            val oldSafetyMarkers = view.overlays.filter { it is Marker && it.id == "safety_event" }
            view.overlays.removeAll(oldSafetyMarkers)

            safetyEvents.forEach { event ->
                val safetyMarker = Marker(view).apply {
                    id = "safety_event"
                    position = GeoPoint(event.latitude, event.longitude)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    title = event.type
                    snippet = event.description
                    icon = ContextCompat.getDrawable(view.context, 
                        if (event.severity == "critical") android.R.drawable.ic_delete
                        else android.R.drawable.ic_dialog_alert)
                }
                view.overlays.add(safetyMarker)
            }

            // User Marker (Ampliado para melhor visibilidade)
            val marker = view.overlays.filterIsInstance<Marker>().find { it.id != "safety_event" } ?: Marker(view).apply {
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                view.overlays.add(this)
            }
            
            userLocation?.let { currentLoc ->
                marker.position = currentLoc
                marker.rotation = -userBearing
                
                // Atualização do Ícone Dual (Rosa dos Ventos)
                if (destinationPoint != null) {
                    val destBearing = calculateBearing(currentLoc.latitude, currentLoc.longitude, destinationPoint.latitude, destinationPoint.longitude)
                    val relativeBearing = destBearing - userBearing
                    
                    val sizeLarge = (60 * 2.5).toInt()
                    val sizeSmall = (sizeLarge * 0.35).toInt()
                    val bitmap = android.graphics.Bitmap.createBitmap(sizeLarge, sizeLarge, android.graphics.Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bitmap)
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    
                    // 1. Desenhar Seta Azul (Direção Frontal do Carro)
                    val arrowPath = android.graphics.Path().apply {
                        moveTo(sizeLarge / 2f, 0f)
                        lineTo(sizeLarge * 0.2f, sizeLarge.toFloat())
                        lineTo(sizeLarge / 2f, sizeLarge * 0.8f)
                        lineTo(sizeLarge * 0.8f, sizeLarge.toFloat())
                        close()
                    }
                    paint.color = android.graphics.Color.parseColor("#00E5FF") // Orvio Cyan
                    canvas.drawPath(arrowPath, paint)
                    
                    // 2. Desenhar Seta Vermelha (Direção Meta Final)
                    canvas.save()
                    canvas.rotate(relativeBearing, sizeLarge / 2f, sizeLarge / 2f)
                    val targetPath = android.graphics.Path().apply {
                        moveTo(sizeLarge / 2f, -sizeLarge * 0.1f) // Pontinha saindo um pouco pra fora
                        lineTo(sizeLarge / 2f - sizeSmall / 2f, sizeSmall.toFloat())
                        lineTo(sizeLarge / 2f + sizeSmall / 2f, sizeSmall.toFloat())
                        close()
                    }
                    paint.color = android.graphics.Color.parseColor("#FF1744") // Orvio Danger
                    canvas.drawPath(targetPath, paint)
                    canvas.restore()
                    
                    marker.icon = android.graphics.drawable.BitmapDrawable(view.context.resources, bitmap)
                } else {
                    // Reset para ícone padrão se não houver destino
                    val originalIcon = ContextCompat.getDrawable(view.context, R.drawable.ic_navigation_arrow)
                    marker.icon = originalIcon?.let { drawable ->
                        val b = android.graphics.Bitmap.createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, android.graphics.Bitmap.Config.ARGB_8888)
                        val c = android.graphics.Canvas(b)
                        drawable.setBounds(0, 0, c.width, c.height)
                        drawable.draw(c)
                        val scaled = android.graphics.Bitmap.createScaledBitmap(b, (b.width * 2.5).toInt(), (b.height * 2.5).toInt(), true)
                        android.graphics.drawable.BitmapDrawable(view.context.resources, scaled)
                    } ?: originalIcon
                }
                
                if (isLockActive) {
                    // On first fix or during navigation, center the map
                    val targetZoom = when {
                        currentSpeed < 20.0 -> 19.5
                        currentSpeed < 50.0 -> 18.5
                        else -> 17.5
                    }
                    
                    // Posição Inteligente: Deslocar o centro para a base exibindo os "3 quarteirões" à frente
                    if (view.height > 0) {
                        view.setMapCenterOffset(0, view.height / 4)
                    }

                    // Use animateTo for first fix or if user is far from center
                    view.controller.animateTo(currentLoc, targetZoom, 800L)
                    view.mapOrientation = -userBearing
                }
            } ?: run {
                // Se ainda não temos localização, podemos opcionalmente mostrar um estado de "Buscando GPS"
                // ou manter a última posição conhecida.
            }

            // Otimização OSRM Custom Route Color
            val routeLayer = view.overlays.filterIsInstance<Polyline>().firstOrNull()
            routeLayer?.outlinePaint?.color = android.graphics.Color.parseColor("#00E5FF") // Premium Cyan
            routeLayer?.outlinePaint?.strokeWidth = 18f
            
            view.invalidate()
        }
    )
}

@Composable
fun SpeedLimitSign(limit: Int) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(Color.White, CircleShape)
            .border(4.dp, OrvioDanger, CircleShape)
            .shadow(6.dp, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$limit",
            fontSize = 17.sp,
            fontWeight = FontWeight.Black,
            color = Color.Black
        )
    }
}

@Composable
fun RecommendedSpeedGauge(speed: Double) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF2E7D32).copy(alpha = 0.85f))
            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.speed_suggestion_label),
                fontSize = 9.sp,
                color = Color.White.copy(alpha = 0.7f),
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.speed_value_kmh, speed.toInt()),
                fontSize = 15.sp,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val lonDiff = Math.toRadians(lon2 - lon1)
    val y = sin(lonDiff) * cos(Math.toRadians(lat2))
    val x = cos(Math.toRadians(lat1)) * sin(Math.toRadians(lat2)) -
            sin(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * cos(lonDiff)
    val result = Math.toDegrees(atan2(y, x)).toFloat()
    return (result + 360) % 360
}

@Composable
fun AlertBanner(message: String, riskScore: Float, distance: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "alert_pulse")
    val borderAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse), label = "border"
    )

    val alertIcon = when {
        message.contains("assalto", true) || message.contains("crime", true) -> Icons.Default.Shield
        message.contains("animal", true) -> Icons.Default.Warning
        message.contains("tempestade", true) || message.contains("chuva", true) -> Icons.Default.Cloud
        message.contains("acidente", true) -> Icons.Default.Info
        else -> Icons.Default.Warning
    }

    val alertColor = when {
        message.contains("assalto", true) -> OrvioDanger
        message.contains("tempestade", true) -> OrvioCyan
        else -> OrvioAmber
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth().border(2.dp, alertColor.copy(alpha = borderAlpha), RoundedCornerShape(20.dp)),
        alpha = 0.9f
    ) {
        Row(modifier = Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).background(alertColor.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(alertIcon, contentDescription = null, tint = alertColor, modifier = Modifier.size(24.dp))
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(message, fontWeight = FontWeight.ExtraBold, color = Color.White, fontSize = 17.sp)
                Text(distance, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SpeedGauge(speed: Double, maxLimit: Double, hasAlert: Boolean, isOscillating: Boolean = false, onClick: () -> Unit = {}, onLongClick: () -> Unit = {}) {
    val mainColor = if (hasAlert) OrvioDanger else (if (isOscillating) OrvioAmber else OrvioCyan)
    
    val infiniteTransition = rememberInfiniteTransition(label = "gauge_anim")
    val glowScale by infiniteTransition.animateFloat(
        initialValue = 1f, targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "glow"
    )

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(130.dp).combinedClickable(
        onClick = { onClick() },
        onLongClick = { onLongClick() }
    )) {
        // Glow Background
        Box(
            modifier = Modifier
                .size(110.dp)
                .graphicsLayer {
                    scaleX = glowScale
                    scaleY = glowScale
                    alpha = 0.15f
                }
                .background(Brush.radialGradient(listOf(mainColor, Color.Transparent)), CircleShape)
        )

        Surface(
            color = Color.Black.copy(alpha = 0.4f),
            shape = CircleShape,
            modifier = Modifier.size(115.dp).blur(10.dp).border(1.dp, GlassBorder, CircleShape)
        ) {}

        Canvas(modifier = Modifier.size(105.dp)) {
            drawArc(
                color = Color.White.copy(alpha = 0.1f), startAngle = 135f, sweepAngle = 270f, 
                useCenter = false, style = Stroke(width = 10.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(mainColor.copy(alpha = 0.4f), mainColor)),
                startAngle = 135f, sweepAngle = (speed / 140.0 * 270.0).toFloat().coerceAtMost(270f),
                useCenter = false, style = Stroke(width = 10.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${speed.toInt()}", fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, 
                color = Color.White, modifier = Modifier.graphicsLayer { alpha = if (hasAlert) 1f else 0.9f }
            )
            Text(
                stringResource(R.string.unit_kmh),
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.5f),
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, alpha: Float = 0.15f, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = alpha))
            .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
    ) {
        // Optional: Inner Shadow effect could be added here
        content()
    }
}

@Composable
fun SearchBarUI(query: String, onQueryChange: (String) -> Unit, onSearch: () -> Unit) {
    TextField(
        value = query, onValueChange = onQueryChange, modifier = Modifier.fillMaxWidth().padding(4.dp),
        placeholder = {
            Text(
                stringResource(R.string.search_destination_placeholder),
                fontSize = 17.sp,
                color = Color.White.copy(alpha = 0.5f)
            )
        },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.6f)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = onSearch) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.action_go),
                        tint = OrvioCyan
                    )
                }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            cursorColor = OrvioCyan
        ),
        singleLine = true
    )
}

@Composable
fun SuggestionItem(title: String, subtitle: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlassWhite)
            .border(0.5.dp, GlassBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(36.dp).background(OrvioCyan.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = OrvioCyan, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f), maxLines = 1)
            }
        }
    }
}

@Composable
fun SOSButton(modifier: Modifier, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.85f else 1f, label = "press")

    Box(
        modifier = modifier
            .size(72.dp)
            .scale(scale)
            .shadow(15.dp, CircleShape)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(OrvioDanger, Color(0xFF880E4F))))
            .clickable(interactionSource = interactionSource, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            stringResource(R.string.sos_button_label),
            fontWeight = FontWeight.Black,
            fontSize = 20.sp,
            color = Color.White
        )
    }
}

