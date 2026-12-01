package com.contextual.navigation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.os.BatteryManager
import android.os.Bundle
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Build
import android.preference.PreferenceManager
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.room.Room
import androidx.work.*
import com.contextual.navigation.data.*
import com.contextual.navigation.logic.*
import com.contextual.navigation.ai.NavigationAI
import com.contextual.navigation.ui.MainViewModel
import com.contextual.navigation.ui.NavigationScreen
import com.contextual.navigation.voice.VoiceEngine
import com.contextual.navigation.motopark.ui.MotoParkMapScreen
import com.contextual.navigation.motopark.ui.MotoParkViewModel
import com.google.android.gms.location.*
import org.osmdroid.config.Configuration
import org.osmdroid.util.GeoPoint
import kotlinx.coroutines.*
import com.contextual.navigation.motopark.data.RoomParkingRepository
import androidx.lifecycle.lifecycleScope
import java.util.UUID

// Supabase
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from

class MainActivity : ComponentActivity() {

    private val tag = "ORVIO_MAIN"
    private lateinit var db: AppDatabase
    private lateinit var evidenceRecorder: EvidenceRecorder
    private lateinit var adaptiveRouting: AdaptiveRoutingEngine
    private lateinit var riskEngine: RiskEngine
    private lateinit var voiceAlertManager: VoiceAlertManager
    private lateinit var navigationAI: NavigationAI
    private lateinit var navigationEngine: NavigationEngine
    private lateinit var externalDataIntegrator: ExternalDataIntegrator
    private lateinit var addressResolver: AddressResolver
    private lateinit var speedLimitManager: SpeedLimitManager
    
    // New Managers
    private val viewModel: MainViewModel by viewModels()
    private val motoParkViewModel: MotoParkViewModel by viewModels()
    private val isMotoParkVisible = mutableStateOf(false)
    private lateinit var telemetryManager: TelemetryManager
    private lateinit var voiceController: VoiceController

    private val supabase = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_ANON_KEY
    ) {
        install(Auth)
        install(Postgrest)
    }

    private var currentRideId: String? = null
    private var lastDestination: LocationSuggestion? = null
    private var routeJob: Job? = null
    private var telemetryJob: Job? = null
    private var syncJob: Job? = null
    private var isBatteryLow = false

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(locationResult: LocationResult) {
            locationResult.lastLocation?.let { location ->
                updateLocation(location)
            }
        }
    }

    private fun updateLocation(location: Location) {
        viewModel.updateLocation(
            location.latitude, 
            location.longitude, 
            location.speed * 3.6,
            if (location.hasBearing()) location.bearing else null
        )
        
        lifecycleScope.launch(Dispatchers.IO) {
            val limit = speedLimitManager.getSpeedLimit(location.latitude, location.longitude, "urban")
            withContext(Dispatchers.Main) {
                viewModel.setSpeedLimit(limit)
                navigationEngine.onLocationUpdate(location.latitude, location.longitude, viewModel.currentSpeed.value)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        
        // OSM Configuration
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this))
        Configuration.getInstance().userAgentValue = packageName
        
        db = AppDatabase.getInstance(this)
        // Run MotoPark CSV import if it hasn't been done yet (non‑blocking)
        maybeRunInitialImport()
        
        val dao = db.navigationDao()
        navigationAI = NavigationAI(this)
        riskEngine = RiskEngine(dao)
        evidenceRecorder = EvidenceRecorder(this)
        adaptiveRouting = AdaptiveRoutingEngine(dao, riskEngine, navigationAI)
        voiceAlertManager = VoiceAlertManager(this)
        speedLimitManager = SpeedLimitManager()
        addressResolver = AddressResolver(dao)
        externalDataIntegrator = ExternalDataIntegrator(dao, supabase)
        
        voiceController = VoiceController(
            context = this,
            scope = lifecycleScope,
            riskEngine = riskEngine,
            customDangerWord = null, // Implementar setting no futuro, ex: prefs.getString("custom_danger", null)
            onPanicTriggered = { triggerPanicAlert() },
            onNavigateIntent = { intentCmd ->
                lifecycleScope.launch(Dispatchers.Main) {
                    voiceAlertManager.speak(getString(R.string.voice_calculating_route, intentCmd))
                    fetchSuggestions(intentCmd)
                }
            },
            onCriticalFeedback = { message, action ->
                voiceAlertManager.speakThen(message, action)
            },
            onCancelRoute = { endRide() },
            onParkingMarkRequested = {
                isMotoParkVisible.value = true
                motoParkViewModel.startSuggestNewPoint(initialFromMapPicker = true)
            }
        )
        
        telemetryManager = TelemetryManager(this) { type, force ->
            handleTelemetryEvent(type, force)
        }

        navigationEngine = NavigationEngine(riskEngine, navigationAI, voiceAlertManager, speedLimitManager, this)
        navigationEngine.onRerouteRequired = {
            lastDestination?.let { suggestion ->
                lifecycleScope.launch(Dispatchers.Main) {
                    voiceAlertManager.speak(getString(R.string.voice_rerouting))
                    startRide(suggestion, isReroute = true)
                }
            }
        }


        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        checkAndRequestPermissions()
        scheduleSspSync()
        monitorBattery()
        checkLegalDisclaimer()

        // Initialize AI Models
        lifecycleScope.launch {
            navigationAI.initialize()
        }

        // Sync external events
        syncJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    externalDataIntegrator.syncExternalEvents()
                    val events = externalDataIntegrator.getActiveEvents()
                    withContext(Dispatchers.Main) {
                        viewModel.updateExternalEvents(events)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(tag, "Erro na sincronização de eventos externos: ${e.message}", e)
                }
                delay(300000)
            }
        }

        navigationEngine.routeSegments.observe(this) { segments ->
            val points = mutableListOf<GeoPoint>()
            segments.forEach { points.add(GeoPoint(it.startLat, it.startLng)) }
            segments.lastOrNull()?.let { points.add(GeoPoint(it.endLat, it.endLng)) }
            viewModel.updateRoute(points, segments)
        }

        setContent {
            if (isMotoParkVisible.value) {
                MotoParkMapScreen(
                    viewModel = motoParkViewModel,
                    onClose = {
                        motoParkViewModel.dismissSuggestionForm()
                        isMotoParkVisible.value = false
                    }
                )
            } else {
                val userLoc by viewModel.userLocation
                val bearing by viewModel.userBearing
                val speed by viewModel.currentSpeed
                val maxSpeed by viewModel.maxSpeedLimit
                val isNavigating by viewModel.isNavigating
                val routePoints by viewModel.routePoints
                val routeSegments by viewModel.routeSegments
                val suggestions = viewModel.suggestions
                val externalEvents = viewModel.activeExternalEvents
                val silentConfirm by viewModel.isSilentConfirmationActive

                NavigationScreen(
                    isNavigating = isNavigating,
                    currentSpeed = speed,
                    isSafeMoment = true,
                    activeRouteName = stringResource(R.string.default_route_name),
                    userLocation = userLoc,
                    userBearing = bearing,
                    maxSpeedLimit = maxSpeed,
                    routePoints = routePoints,
                    routeSegments = routeSegments,
                    routeColor = "#2196F3",
                    isRecording = evidenceRecorder.isRecording,
                    heatmapPoints = emptyList(),
                    onStartNavigation = { suggestion -> startRide(suggestion) },
                    onStopNavigation = { endRide() },
                    onBindCamera = { },
                    onMapReady = { },
                    navigationAI = navigationAI,
                    onVoiceTrigger = {
                        voiceAlertManager.speak(getString(R.string.voice_listening_emergencies))
                        voiceController.start(forDestination = false)
                    },
                    onVoiceTriggerDestination = {
                        voiceAlertManager.speak(getString(R.string.voice_speak_destination))
                        voiceController.start(forDestination = true)
                    },
                    isSilentConfirmationActive = silentConfirm,
                    onConfirmDanger = { triggerPanicAlert() },
                    userProfile = null,
                    trustedContacts = emptyList(),
                    onToggleSafetyMode = { },
                    suggestions = suggestions,
                    onQueryChange = { query -> fetchSuggestions(query) },
                    externalSafetyEvents = externalEvents,
                    isMapLockActive = viewModel.isMapLockActive.value,
                    onMapInteraction = {
                        viewModel.setMapLock(!viewModel.isMapLockActive.value)
                    },
                    onOpenMotoPark = { isMotoParkVisible.value = true }
                )
            }
        }
    }

    // ---------------------------------------------------------------------
    // MotoPark CSV import handling
    // ---------------------------------------------------------------------
    private fun maybeRunInitialImport() {
        // Run asynchronously; do not block UI thread.
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Obtain repository instance.
                val repository = RoomParkingRepository(db.motoParkDao())
                // Check if import metadata already exists.
                val latestMeta = repository.getLatestImportMetadata()
                if (latestMeta == null) {
                    // No previous import – perform import.
                    val result = com.contextual.navigation.motopark.importer.ParkingCsvImporter.importCsv(this@MainActivity)
                    // Log outcome (could be replaced by proper logging).
                    if (result.error != null) {
                        Log.e(tag, "MotoPark CSV import failed: ${result.error}")
                    } else {
                        Log.i(tag, "MotoPark CSV import succeeded: ${result.insertedOrUpdatedPoints} points imported")
                    }
                } else {
                    // Existing import – for now we do not re‑import automatically.
                    Log.i(tag, "MotoPark data already imported (id=${latestMeta.id})")
                }
            } catch (e: Exception) {
                Log.e(tag, "Error during MotoPark import: ${e.message}", e)
            }
        }
    }

    private fun checkLegalDisclaimer() {
        val prefs = getSharedPreferences("orvio_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("disclaimer_accepted", false)) {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.legal_disclaimer_title))
                .setMessage(getString(R.string.legal_disclaimer_message))
                .setCancelable(false)
                .setPositiveButton(getString(R.string.action_understood)) { _, _ ->
                    prefs.edit().putBoolean("disclaimer_accepted", true).apply()
                }
                .setNegativeButton(getString(R.string.action_exit)) { _, _ -> finish() }
                .show()
        }
    }

    private fun monitorBattery() {
        val intentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = registerReceiver(null, intentFilter)
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        isBatteryLow = (level * 100 / scale.toFloat()) < 20
    }

    private var searchJob: Job? = null

    private fun fetchSuggestions(query: String) {
        searchJob?.cancel()
        searchJob = lifecycleScope.launch(Dispatchers.IO) {
            delay(500) // Debounce de 500ms
            val resolved = addressResolver.resolve(query, viewModel.userLocation.value)
            withContext(Dispatchers.Main) {
                viewModel.addSuggestions(resolved)
            }
        }
    }

    private fun startRide(suggestion: LocationSuggestion, isReroute: Boolean = false) {
        val loc = viewModel.userLocation.value ?: run {
            Toast.makeText(this, getString(R.string.waiting_gps), Toast.LENGTH_SHORT).show()
            return
        }

        viewModel.clearSuggestions()
        if (!isReroute) {
            viewModel.setNavigating(true)
        }

        lastDestination = suggestion
        viewModel.updateDestination(GeoPoint(suggestion.lat, suggestion.lon))

        routeJob?.cancel()
        routeJob = lifecycleScope.launch(Dispatchers.IO) {
            val smartRoute = try {
                val externalEvents = externalDataIntegrator.getActiveEvents()
                val localEvents = db.navigationDao().getUrbanEventsNearby(
                    loc.latitude - 0.1,
                    loc.latitude + 0.1,
                    loc.longitude - 0.1,
                    loc.longitude + 0.1
                )
                adaptiveRouting.computeBestSmartRoute(
                    loc,
                    GeoPoint(suggestion.lat, suggestion.lon),
                    externalEvents,
                    localEvents
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(tag, "Falha ao calcular rota: ${e.message}", e)
                null
            }

            withContext(Dispatchers.Main) {
                if (smartRoute != null) {
                    if (!isReroute) {
                        currentRideId = UUID.randomUUID().toString()
                        voiceController.start()
                        telemetryManager.start()
                        startTelemetryLoop()
                    }
                    navigationEngine.activateRoute(smartRoute)
                    Toast.makeText(this@MainActivity, smartRoute.explanation, Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@MainActivity, getString(R.string.route_error), Toast.LENGTH_SHORT).show()
                    if (!isReroute) {
                        cleanupRideState()
                    }
                }
            }
        }
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive) {
                sendTelemetry()
                delay(if (isBatteryLow) 15000 else 5000)
            }
        }
    }

    private fun endRide() {
        routeJob?.cancel()
        cleanupRideState()
    }

    private fun cleanupRideState() {
        viewModel.setNavigating(false)
        viewModel.updateDestination(null)
        navigationEngine.clearRoute()
        telemetryJob?.cancel()
        telemetryJob = null
        currentRideId = null
        voiceController.stop()
        telemetryManager.stop()
    }

    private fun checkAndRequestPermissions() {
        val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        val hasAnyLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (missing.isEmpty()) {
            startLocationUpdates()
        } else {
            if (hasAnyLocation) {
                startLocationUpdates()
            }
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { map ->
                if (map[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    map[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                ) {
                    startLocationUpdates()
                }
            }.launch(missing.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        fusedLocationClient.lastLocation.addOnSuccessListener { loc -> loc?.let { updateLocation(it) } }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000).setMinUpdateIntervalMillis(500).build()
        fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
    }

    private fun triggerPanicAlert() {
        vibrate(500L)
        val loc = viewModel.userLocation.value ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val event = SafetyEventSupabase(
                type = "PANIC_SILENT", title = "Alerta Beta",
                lat = Math.round(loc.latitude * 10000.0) / 10000.0,
                lng = Math.round(loc.longitude * 10000.0) / 10000.0,
                severity = "critical", source = "beta_user",
                description = "Protocolo Furtivo Ativado", created_at = System.currentTimeMillis()
            )
            try { supabase.from("safety_events").insert(event) } catch (e: Exception) { }
        }
    }

    private suspend fun sendTelemetry() {
        val rideId = currentRideId ?: return
        val loc = viewModel.userLocation.value ?: return
        val telemetry = TelemetrySupabase(
            ride_id = rideId, timestamp = System.currentTimeMillis(),
            lat = Math.round(loc.latitude * 10000.0) / 10000.0,
            lng = Math.round(loc.longitude * 10000.0) / 10000.0,
            speed = viewModel.currentSpeed.value, 
            acceleration_z = telemetryManager.currentAcceleration,
            speed_limit = viewModel.maxSpeedLimit.value
        )
        try { supabase.from("telemetry").insert(telemetry) } catch (e: Exception) { }
    }

    private fun scheduleSspSync() {
        val req = PeriodicWorkRequestBuilder<SSPSyncWorker>(1, java.util.concurrent.TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("ORVIO_SYNC", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    private fun vibrate(duration: Long) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION") vibrator.vibrate(duration)
        }
    }

    private fun handleTelemetryEvent(type: String, force: Double) {
        if (type == "SUDDEN_BRAKE") {
            vibrate(200L)
            Toast.makeText(this, getString(R.string.telemetry_sudden_brake), Toast.LENGTH_SHORT).show()
        } else if (type == "AGGRESSIVE_ACCEL") {
            vibrate(100L)
            Toast.makeText(this, getString(R.string.telemetry_aggressive_accel), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        
        // Cancelar jobs de corrotina
        routeJob?.cancel()
        telemetryJob?.cancel()
        syncJob?.cancel()
        
        // Parar atualizações de localização
        fusedLocationClient.removeLocationUpdates(locationCallback)
        
        // Cleanup de managers de voz e telemetria
        voiceAlertManager.shutdown()
        voiceController.shutdown()
        telemetryManager.stop()
        
        // Cleanup de recursos de IA e navegação
        navigationAI.shutdown()
        navigationEngine.shutdown()
        
        // Remover todos os callbacks pendentes do sistema
        try {
            WorkManager.getInstance(this).cancelAllWork()
        } catch (e: Exception) {
            Log.e(tag, "Erro ao cancelar WorkManager", e)
        }
    }
}

