package com.contextual.navigation.motopark.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.contextual.navigation.R
import com.contextual.navigation.data.AppDatabase
import com.contextual.navigation.delivery.DeliveryParkingBridge
import com.contextual.navigation.delivery.DeliveryStop
import com.contextual.navigation.motopark.data.CommunityParkingSyncWorker
import com.contextual.navigation.motopark.data.MotoParkPreferences
import com.contextual.navigation.motopark.data.NewParkingSuggestionInput
import com.contextual.navigation.motopark.data.ParkingRepository
import com.contextual.navigation.motopark.data.ParkingUpdateSuggestionInput
import com.contextual.navigation.motopark.data.RoomParkingRepository
import com.contextual.navigation.motopark.domain.CityViewportConfig
import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.IssueReportReason
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingFilterEngine
import com.contextual.navigation.motopark.domain.ParkingFilterState
import com.contextual.navigation.motopark.domain.ParkingType
import com.contextual.navigation.motopark.domain.QuickParkingFilter
import com.contextual.navigation.motopark.geo.MotoParkMapProviders
import com.contextual.navigation.motopark.importer.ParkingImportOutcome
import com.contextual.navigation.motopark.importer.PbhOpenDataService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Moto Park state, filtering, distance ranking, PBH synchronization,
 * manual CSV imports, and transparent local-only community contributions.
 */
class MotoParkViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val repository: ParkingRepository = RoomParkingRepository(db.motoParkDao())
    private val preferences = MotoParkPreferences(application)
    private val pbhOpenDataService = PbhOpenDataService(application, repository, preferences)
    private val deliveryBridge = DeliveryParkingBridge(repository)

    private val _uiState = MutableStateFlow(
        MotoParkUiState(
            cityViewport = preferences.getInitialCityViewport(),
            tileProviderSpec = resolveTileProviderSpec()
        )
    )
    val uiState: StateFlow<MotoParkUiState> = _uiState.asStateFlow()

    init {
        observeRepositoryStreams()
        initializeMotoParkData()
        schedulePendingCommunitySync()
    }

    private fun observeRepositoryStreams() {
        viewModelScope.launch {
            combine(
                repository.observeAllParkingPoints(),
                repository.observeAllContributions(),
                repository.observeImportMetadata()
            ) { points, contributions, imports ->
                Triple(points, contributions, imports.firstOrNull())
            }.collect { (points, contributions, latestImport) ->
                _uiState.update { current ->
                    val refLat = current.deliveryBridgeContext?.delivery?.latitude ?: current.userLatitude
                    val refLon = current.deliveryBridgeContext?.delivery?.longitude ?: current.userLongitude
                    val filtered = ParkingFilterEngine.applyFilters(
                        points = points,
                        filter = current.filterState,
                        referenceLat = refLat,
                        referenceLon = refLon
                    )
                    val refreshedSelected = current.selectedPoint?.let { sel ->
                        points.firstOrNull { it.id == sel.id }
                    }
                    val selectedContribs = refreshedSelected?.let { sel ->
                        contributions.filter { it.parkingPointId == sel.id }
                    }.orEmpty()

                    current.copy(
                        isLoading = false,
                        allPoints = points,
                        filteredPoints = filtered,
                        contributions = contributions,
                        latestImportMetadata = latestImport,
                        selectedPoint = refreshedSelected,
                        selectedPointContributions = selectedContribs
                    )
                }
            }
        }
    }

    private fun initializeMotoParkData() {
        viewModelScope.launch {
            refreshNetworkStatus()
            val seedOutcome = pbhOpenDataService.ensureBundledSeedImported()
            if (seedOutcome is ParkingImportOutcome.Failure) {
                _uiState.update { it.copy(errorMessage = seedOutcome.message, isLoading = false) }
            }
            if (_uiState.value.isOnline) {
                // Respects 24h cooldown automatically
                pbhOpenDataService.syncFromPbhPortal(forceRefresh = false)
            }
        }
    }

    private fun str(resId: Int, vararg args: Any): String =
        getApplication<Application>().getString(resId, *args)

    fun refreshFromPbhPortal(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            refreshNetworkStatus()
            if (!_uiState.value.isOnline) {
                _uiState.update {
                    it.copy(
                        feedbackMessage = str(R.string.motopark_no_internet)
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isSyncing = true, errorMessage = null) }
            when (val outcome = pbhOpenDataService.syncFromPbhPortal(forceRefresh = forceRefresh)) {
                is ParkingImportOutcome.Success -> {
                    val msg = if (outcome.skippedUnchanged) {
                        str(R.string.motopark_pbh_up_to_date, outcome.importedPointsCount)
                    } else {
                        str(R.string.motopark_pbh_updated, outcome.importedPointsCount)
                    }
                    _uiState.update { it.copy(isSyncing = false, feedbackMessage = msg) }
                }
                is ParkingImportOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            feedbackMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun importManualCsv(uri: Uri, displayName: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, errorMessage = null) }
            when (val outcome = pbhOpenDataService.importManualCsvUri(uri, displayName)) {
                is ParkingImportOutcome.Success -> {
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            feedbackMessage = str(R.string.motopark_manual_import_success, outcome.importedPointsCount)
                        )
                    }
                }
                is ParkingImportOutcome.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun updateUserLocation(latitude: Double?, longitude: Double?, hasPermission: Boolean) {
        val valid = CoordinateValidator.isValidWgs84(latitude, longitude)
        _uiState.update { current ->
            val nextLat = if (valid) latitude else null
            val nextLon = if (valid) longitude else null
            val refLat = current.deliveryBridgeContext?.delivery?.latitude ?: nextLat
            val refLon = current.deliveryBridgeContext?.delivery?.longitude ?: nextLon
            current.copy(
                userLatitude = nextLat,
                userLongitude = nextLon,
                hasLocationPermission = hasPermission,
                filteredPoints = ParkingFilterEngine.applyFilters(
                    points = current.allPoints,
                    filter = current.filterState,
                    referenceLat = refLat,
                    referenceLon = refLon
                )
            )
        }
    }

    fun refreshNetworkStatus() {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val online = cm?.activeNetwork?.let { net ->
            cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } ?: false
        _uiState.update { it.copy(isOnline = online) }
    }

    fun setViewMode(mode: MotoParkViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun updateQuickFilter(quickFilter: QuickParkingFilter) {
        applyFilterUpdate { it.copy(quickFilter = quickFilter) }
    }

    fun updateParkingTypeFilter(type: ParkingType?) {
        applyFilterUpdate { it.copy(parkingType = type) }
    }

    fun toggleOnlyWithHours(enabled: Boolean) {
        applyFilterUpdate { it.copy(onlyWithOperatingHours = enabled) }
    }

    fun toggleOnlyWithCapacity(enabled: Boolean) {
        applyFilterUpdate { it.copy(onlyWithKnownCapacity = enabled) }
    }

    fun toggleIncludeDisabled(enabled: Boolean) {
        applyFilterUpdate { it.copy(includeDisabled = enabled) }
    }

    fun toggleSortByDistance(enabled: Boolean) {
        applyFilterUpdate { it.copy(sortByDistance = enabled) }
    }

    fun updateSearchQuery(query: String) {
        applyFilterUpdate { it.copy(searchQuery = query) }
    }

    fun resetFilters() {
        applyFilterUpdate { ParkingFilterState() }
    }

    private fun applyFilterUpdate(transform: (ParkingFilterState) -> ParkingFilterState) {
        _uiState.update { current ->
            val nextFilter = transform(current.filterState)
            val refLat = current.deliveryBridgeContext?.delivery?.latitude ?: current.userLatitude
            val refLon = current.deliveryBridgeContext?.delivery?.longitude ?: current.userLongitude
            current.copy(
                filterState = nextFilter,
                filteredPoints = ParkingFilterEngine.applyFilters(
                    points = current.allPoints,
                    filter = nextFilter,
                    referenceLat = refLat,
                    referenceLon = refLon
                )
            )
        }
    }

    fun selectPoint(point: MotorcycleParkingPoint?, centerMap: Boolean = false) {
        viewModelScope.launch {
            val contribs = if (point != null) {
                repository.getContributionsForPoint(point.id)
            } else {
                emptyList()
            }
            _uiState.update { current ->
                current.copy(
                    selectedPoint = point,
                    selectedPointContributions = contribs,
                    cameraCommand = if (point != null && centerMap) {
                        MapCameraCommand(point.latitude, point.longitude, 17.5)
                    } else {
                        current.cameraCommand
                    }
                )
            }
        }
    }

    fun openPointOnMap(point: MotorcycleParkingPoint) {
        _uiState.update {
            it.copy(
                viewMode = MotoParkViewMode.MAP,
                selectedPoint = point,
                cameraCommand = MapCameraCommand(point.latitude, point.longitude, 17.5)
            )
        }
        selectPoint(point, centerMap = true)
    }

    fun centerOnUserOrCity() {
        val state = _uiState.value
        val lat = state.userLatitude
        val lon = state.userLongitude
        val cmd = if (CoordinateValidator.isValidWgs84(lat, lon)) {
            MapCameraCommand(lat!!, lon!!, 16.5)
        } else {
            val city = state.cityViewport
            MapCameraCommand(city.centerLatitude, city.centerLongitude, city.defaultZoom)
        }
        _uiState.update { it.copy(cameraCommand = cmd) }
    }

    fun centerOnConfiguredCity() {
        val city = _uiState.value.cityViewport
        _uiState.update {
            it.copy(cameraCommand = MapCameraCommand(city.centerLatitude, city.centerLongitude, city.defaultZoom))
        }
    }

    fun updateCityViewport(config: CityViewportConfig) {
        preferences.setInitialCityViewport(config)
        _uiState.update {
            it.copy(
                cityViewport = config,
                cameraCommand = MapCameraCommand(config.centerLatitude, config.centerLongitude, config.defaultZoom),
                feedbackMessage = str(R.string.motopark_city_configured, config.cityName, config.stateCode)
            )
        }
    }

    fun refreshPreferences() {
        _uiState.update {
            it.copy(
                cityViewport = preferences.getInitialCityViewport(),
                tileProviderSpec = resolveTileProviderSpec()
            )
        }
    }

    // --- Delivery Bridge Integration ---

    fun focusNearDelivery(delivery: DeliveryStop) {
        viewModelScope.launch {
            val nearby = deliveryBridge.findParkingNearDelivery(delivery, radiusMeters = 1000.0, limit = 8)
            val context = DeliveryBridgeContext(
                delivery = delivery,
                nearbyPointIds = nearby.map { it.point.id }.toSet()
            )
            val cam = if (CoordinateValidator.isValidWgs84(delivery.latitude, delivery.longitude)) {
                MapCameraCommand(delivery.latitude!!, delivery.longitude!!, 16.0)
            } else {
                nearby.firstOrNull()?.point?.let {
                    MapCameraCommand(it.latitude, it.longitude, 16.0)
                }
            }
            _uiState.update { current ->
                val refLat = delivery.latitude ?: current.userLatitude
                val refLon = delivery.longitude ?: current.userLongitude
                current.copy(
                    deliveryBridgeContext = context,
                    viewMode = MotoParkViewMode.MAP,
                    cameraCommand = cam ?: current.cameraCommand,
                    filteredPoints = ParkingFilterEngine.applyFilters(
                        points = current.allPoints,
                        filter = current.filterState,
                        referenceLat = refLat,
                        referenceLon = refLon
                    ),
                    feedbackMessage = if (nearby.isEmpty()) {
                        str(R.string.motopark_no_nearby_delivery, delivery.streetAddress)
                    } else {
                        str(R.string.motopark_nearby_delivery_found, nearby.size, delivery.neighborhood.ifBlank { delivery.city })
                    }
                )
            }
        }
    }

    fun clearDeliveryBridge() {
        _uiState.update { current ->
            current.copy(
                deliveryBridgeContext = null,
                filteredPoints = ParkingFilterEngine.applyFilters(
                    points = current.allPoints,
                    filter = current.filterState,
                    referenceLat = current.userLatitude,
                    referenceLon = current.userLongitude
                )
            )
        }
    }

    // --- Community Collaboration Actions (Local-only without fake backend sync) ---

    fun startSuggestNewPoint(initialFromMapPicker: Boolean = false) {
        if (initialFromMapPicker) {
            _uiState.update {
                it.copy(
                    viewMode = MotoParkViewMode.MAP,
                    isPickingCoordinateForSuggestion = true,
                    showSuggestionForm = false,
                    selectedPoint = null,
                    feedbackMessage = str(R.string.motopark_pick_map_location)
                )
            }
        } else {
            val state = _uiState.value
            val defaultLat = state.pickedCoordinateForSuggestion?.first
                ?: state.userLatitude
                ?: state.cityViewport.centerLatitude
            val defaultLon = state.pickedCoordinateForSuggestion?.second
                ?: state.userLongitude
                ?: state.cityViewport.centerLongitude
            _uiState.update {
                it.copy(
                    isPickingCoordinateForSuggestion = false,
                    pickedCoordinateForSuggestion = defaultLat to defaultLon,
                    showSuggestionForm = true
                )
            }
        }
    }

    fun onMapCoordinatePicked(latitude: Double, longitude: Double) {
        if (!_uiState.value.isPickingCoordinateForSuggestion) return
        if (!CoordinateValidator.isWithinBrazilBounds(latitude, longitude)) {
            _uiState.update {
                it.copy(feedbackMessage = str(R.string.motopark_invalid_suggestion_coordinates))
            }
            return
        }
        _uiState.update {
            it.copy(
                isPickingCoordinateForSuggestion = false,
                pickedCoordinateForSuggestion = latitude to longitude,
                showSuggestionForm = true
            )
        }
    }

    fun cancelCoordinatePick() {
        _uiState.update { it.copy(isPickingCoordinateForSuggestion = false) }
    }

    fun dismissSuggestionForm() {
        _uiState.update {
            it.copy(showSuggestionForm = false, isPickingCoordinateForSuggestion = false)
        }
    }

    fun submitNewSuggestion(input: NewParkingSuggestionInput) {
        if (!CoordinateValidator.isWithinBrazilBounds(input.latitude, input.longitude)) {
            _uiState.update {
                it.copy(errorMessage = str(R.string.motopark_invalid_suggestion_coordinates))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSubmittingSuggestion = true, errorMessage = null) }
            val pseudonym = preferences.getOrCreateCommunityDevicePseudonym()
            repository.suggestNewParkingPoint(input, pseudonym)
                .onSuccess { created ->
                    val schedulingError = runCatching {
                        CommunityParkingSyncWorker.enqueue(getApplication<Application>())
                    }.exceptionOrNull()
                    if (schedulingError != null) {
                        Log.e("MotoParkViewModel", "Falha ao agendar sincronização comunitária.", schedulingError)
                    }
                    _uiState.update {
                        it.copy(
                            isSubmittingSuggestion = false,
                            showSuggestionForm = false,
                            selectedPoint = created,
                            cameraCommand = MapCameraCommand(created.latitude, created.longitude, 17.5),
                            feedbackMessage = str(
                                if (schedulingError == null) {
                                    R.string.motopark_suggestion_saved
                                } else {
                                    R.string.motopark_suggestion_saved_sync_pending
                                }
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSubmittingSuggestion = false,
                            errorMessage = err.message ?: str(R.string.motopark_error_saving_suggestion)
                        )
                    }
                }
        }
    }

    private fun schedulePendingCommunitySync() {
        viewModelScope.launch {
            val pending = db.motoParkDao().getPendingCommunitySuggestions()
            if (pending.isEmpty()) return@launch
            runCatching {
                CommunityParkingSyncWorker.enqueue(getApplication<Application>())
            }.onFailure { error ->
                Log.e("MotoParkViewModel", "Falha ao reagendar contribuições comunitárias pendentes.", error)
            }
        }
    }

    fun confirmPointExistence(pointId: String, note: String? = null) {
        viewModelScope.launch {
            val pseudonym = preferences.getOrCreateLocalPseudonymId()
            repository.confirmParkingExistence(pointId, note, pseudonym)
                .onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            selectedPoint = updated,
                            feedbackMessage = str(R.string.motopark_confirmation_saved)
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: str(R.string.motopark_error_confirming_point)) }
                }
        }
    }

    fun openReportDialog(point: MotorcycleParkingPoint) {
        _uiState.update { it.copy(pointPendingReport = point) }
    }

    fun dismissReportDialog() {
        _uiState.update { it.copy(pointPendingReport = null) }
    }

    fun submitIssueReport(pointId: String, reason: IssueReportReason, note: String?) {
        viewModelScope.launch {
            val pseudonym = preferences.getOrCreateLocalPseudonymId()
            repository.reportParkingIssue(pointId, reason, note, pseudonym)
                .onSuccess { updated ->
                    _uiState.update {
                        it.copy(
                            pointPendingReport = null,
                            selectedPoint = updated,
                            feedbackMessage = str(R.string.motopark_issue_reported)
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: str(R.string.motopark_error_reporting_issue)) }
                }
        }
    }

    fun openUpdateSuggestionDialog(point: MotorcycleParkingPoint) {
        _uiState.update { it.copy(pointPendingUpdateSuggestion = point) }
    }

    fun dismissUpdateSuggestionDialog() {
        _uiState.update { it.copy(pointPendingUpdateSuggestion = null) }
    }

    fun submitUpdateSuggestion(input: ParkingUpdateSuggestionInput) {
        viewModelScope.launch {
            val pseudonym = preferences.getOrCreateLocalPseudonymId()
            repository.suggestParkingUpdate(input, pseudonym)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            pointPendingUpdateSuggestion = null,
                            feedbackMessage = str(R.string.motopark_update_suggestion_saved)
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: str(R.string.motopark_error_saving_suggestion)) }
                }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    private fun resolveTileProviderSpec() = run {
        val customUrl = preferences.getCustomTileUrl()
        val providerId = preferences.getMapProviderId()
        if (providerId == "custom" && customUrl.startsWith("https://")) {
            MotoParkMapProviders.buildCustomRasterSpec(
                id = "custom",
                displayName = str(R.string.motopark_custom_tile_server),
                urlTemplateBase = customUrl,
                attribution = str(R.string.motopark_custom_tile_attribution)
            )
        } else {
            MotoParkMapProviders.OSM_STANDARD
        }
    }
}
