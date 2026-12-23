package com.dtc.radar.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dtc.radar.BuildConfig
import com.dtc.radar.data.TransitEngine
import com.dtc.radar.model.BusInfo
import com.dtc.radar.model.BusStop
import com.dtc.radar.model.RouteSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MapCameraTarget(
    val lat: Double,
    val lng: Double,
    val zoom: Double,
    val nonce: Long = System.nanoTime()
)

data class MapViewport(
    val minLat: Double = 28.50,
    val maxLat: Double = 28.73,
    val minLng: Double = 77.05,
    val maxLng: Double = 77.33,
    val zoom: Double = 13.0
)

data class RadarUiState(
    val allBuses: List<BusInfo> = emptyList(),
    val filteredBuses: List<BusInfo> = emptyList(),
    val topRoutes: List<RouteSummary> = emptyList(),
    val allStopsSorted: List<BusStop> = emptyList(),
    val visibleMapStops: List<BusStop> = emptyList(),
    val matchingStops: List<BusStop> = emptyList(),
    val nearestStop: BusStop? = null,
    val searchQuery: String = "",
    val selectedRouteFilter: String? = null,
    val movingOnly: Boolean = false,
    val showNearbyStopsList: Boolean = false,
    val isFollowingBus: Boolean = false,
    val selectedBus: BusInfo? = null,
    val selectedStop: BusStop? = null,
    val userLocation: Pair<Double, Double>? = null,
    val cameraTarget: MapCameraTarget? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val lastSyncTime: String? = null,
    val apiKey: String = BuildConfig.OTD_API_KEY
)

class RadarViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs =
        application.getSharedPreferences("dtc_radar_prefs", Context.MODE_PRIVATE)
    private val engine = TransitEngine()

    private val _uiState = MutableStateFlow(
        RadarUiState(
            apiKey = prefs.getString("otd_api_key", BuildConfig.OTD_API_KEY)
                ?.takeIf { it.isNotBlank() } ?: BuildConfig.OTD_API_KEY
        )
    )
    val uiState: StateFlow<RadarUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null
    private var currentViewport = MapViewport()
    private val timeFormatter = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())

    init {
        viewModelScope.launch {
            engine.loadBundledStops(getApplication())
            loadStops(28.6139, 77.2090)
        }
        startBusPolling()
    }

    private fun startBusPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                performBusFetch()
                delay(15_000L)
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            performBusFetch()
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    private suspend fun performBusFetch() {
        val currentKey = _uiState.value.apiKey
        val result = engine.fetchLiveBuses(currentKey)
        result.onSuccess { buses ->
            val syncTime = timeFormatter.format(Date())
            val routes = buses
                .groupBy { it.route }
                .map { (route, list) -> RouteSummary(route, list.size) }
                .sortedByDescending { it.busCount }
                .take(12)

            _uiState.update { state ->
                val filtered = applyBusFilters(
                    buses = buses,
                    query = state.searchQuery,
                    routeFilter = state.selectedRouteFilter,
                    movingOnly = state.movingOnly
                )
                val updatedSelected = state.selectedBus?.let { sel ->
                    buses.find { it.id == sel.id } ?: sel
                }
                val followTarget = if (state.isFollowingBus && updatedSelected != null) {
                    MapCameraTarget(updatedSelected.lat, updatedSelected.lng, currentViewport.zoom.coerceAtLeast(15.0))
                } else {
                    state.cameraTarget
                }

                state.copy(
                    allBuses = buses,
                    filteredBuses = filtered,
                    topRoutes = routes,
                    selectedBus = updatedSelected,
                    cameraTarget = followTarget,
                    isLoading = false,
                    errorMessage = null,
                    lastSyncTime = syncTime
                )
            }
        }.onFailure { err ->
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to sync Transport Stack feed"
                )
            }
        }
    }

    fun updateApiKey(newKey: String) {
        val cleaned = newKey.trim().ifEmpty { BuildConfig.OTD_API_KEY }
        prefs.edit().putString("otd_api_key", cleaned).apply()
        _uiState.update { it.copy(apiKey = cleaned, isLoading = true, errorMessage = null) }
        refreshNow()
    }

    fun onUserLocationUpdated(lat: Double, lng: Double, flyToUser: Boolean = true) {
        val prev = _uiState.value.userLocation
        val movedSignificantly = prev == null ||
            TransitEngine.getMeters(prev.first, prev.second, lat, lng) > 100.0

        _uiState.update { state ->
            state.copy(
                userLocation = lat to lng,
                cameraTarget = if (flyToUser) MapCameraTarget(lat, lng, 15.2) else state.cameraTarget
            )
        }
        if (movedSignificantly || flyToUser) {
            loadStops(lat, lng)
        }
    }

    private fun loadStops(lat: Double, lng: Double) {
        viewModelScope.launch {
            val stops = engine.computeNearbyStops(lat, lng)
            _uiState.update { state ->
                val matching = filterStops(stops, state.searchQuery)
                val visible = computeVisibleStops(stops, currentViewport, state.selectedStop)
                state.copy(
                    allStopsSorted = stops,
                    visibleMapStops = visible,
                    matchingStops = matching,
                    nearestStop = stops.firstOrNull()
                )
            }
        }
    }

    fun onMapViewportChanged(
        minLat: Double,
        maxLat: Double,
        minLng: Double,
        maxLng: Double,
        zoom: Double
    ) {
        currentViewport = MapViewport(minLat, maxLat, minLng, maxLng, zoom)
        _uiState.update { state ->
            val visible = computeVisibleStops(state.allStopsSorted, currentViewport, state.selectedStop)
            state.copy(visibleMapStops = visible)
        }
    }

    private fun computeVisibleStops(
        allSorted: List<BusStop>,
        vp: MapViewport,
        selectedStop: BusStop?
    ): List<BusStop> {
        if (allSorted.isEmpty()) return emptyList()
        val result = ArrayList<BusStop>(220)

        if (vp.zoom >= 13.8) {
            // Zoomed in: show every DTC bus stand (including smallest stops) in viewport
            for (stop in allSorted) {
                if (stop.lat in vp.minLat..vp.maxLat && stop.lng in vp.minLng..vp.maxLng) {
                    result.add(stop)
                    if (result.size >= 220) break
                }
            }
        } else {
            // Zoomed out: show major hubs + 25 closest stops to user so map stays uncluttered
            var localAdded = 0
            for (stop in allSorted) {
                if (stop.isMajorHub) {
                    result.add(stop)
                } else if (localAdded < 25) {
                    result.add(stop)
                    localAdded++
                }
            }
        }

        if (selectedStop != null && result.none { it.id == selectedStop.id }) {
            result.add(selectedStop)
        }
        return result
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            val q = query.trim().lowercase()
            val filtered = applyBusFilters(
                buses = state.allBuses,
                query = q,
                routeFilter = state.selectedRouteFilter,
                movingOnly = state.movingOnly
            )
            val matchedStops = filterStops(state.allStopsSorted, q)

            val firstStop = matchedStops.firstOrNull()
            val target = when {
                q.isNotEmpty() && firstStop != null ->
                    MapCameraTarget(firstStop.lat, firstStop.lng, 15.8)
                q.isNotEmpty() && filtered.isNotEmpty() -> {
                    val first = filtered.first()
                    MapCameraTarget(first.lat, first.lng, 14.2)
                }
                else -> state.cameraTarget
            }

            state.copy(
                searchQuery = query,
                filteredBuses = filtered,
                matchingStops = matchedStops,
                cameraTarget = target
            )
        }
    }

    fun toggleRouteFilter(route: String?) {
        _uiState.update { state ->
            val newFilter = if (state.selectedRouteFilter == route) null else route
            val filtered = applyBusFilters(
                buses = state.allBuses,
                query = state.searchQuery,
                routeFilter = newFilter,
                movingOnly = state.movingOnly
            )
            val target = if (newFilter != null && filtered.isNotEmpty()) {
                MapCameraTarget(filtered.first().lat, filtered.first().lng, 13.8)
            } else {
                state.cameraTarget
            }
            state.copy(
                selectedRouteFilter = newFilter,
                filteredBuses = filtered,
                cameraTarget = target
            )
        }
    }

    fun toggleMovingOnly() {
        _uiState.update { state ->
            val newMoving = !state.movingOnly
            val filtered = applyBusFilters(
                buses = state.allBuses,
                query = state.searchQuery,
                routeFilter = state.selectedRouteFilter,
                movingOnly = newMoving
            )
            state.copy(movingOnly = newMoving, filteredBuses = filtered)
        }
    }

    fun toggleNearbyStopsList() {
        _uiState.update { it.copy(showNearbyStopsList = !it.showNearbyStopsList) }
    }

    fun toggleFollowBus() {
        _uiState.update { state ->
            val nextFollow = !state.isFollowingBus
            val bus = state.selectedBus
            val target = if (nextFollow && bus != null) {
                MapCameraTarget(bus.lat, bus.lng, 15.8)
            } else {
                state.cameraTarget
            }
            state.copy(isFollowingBus = nextFollow, cameraTarget = target)
        }
    }

    fun clearSearch() {
        _uiState.update { state ->
            val filtered = applyBusFilters(
                buses = state.allBuses,
                query = "",
                routeFilter = state.selectedRouteFilter,
                movingOnly = state.movingOnly
            )
            state.copy(
                searchQuery = "",
                filteredBuses = filtered,
                matchingStops = emptyList()
            )
        }
    }

    fun selectBus(bus: BusInfo?, flyTo: Boolean = false) {
        _uiState.update { state ->
            state.copy(
                selectedBus = bus,
                selectedStop = null,
                showNearbyStopsList = false,
                isFollowingBus = if (bus == null) false else state.isFollowingBus,
                cameraTarget = if (flyTo && bus != null) {
                    MapCameraTarget(bus.lat, bus.lng, 15.8)
                } else {
                    state.cameraTarget
                }
            )
        }
    }

    fun selectStop(stop: BusStop?, flyTo: Boolean = false) {
        _uiState.update { state ->
            val visible = computeVisibleStops(state.allStopsSorted, currentViewport, stop)
            state.copy(
                selectedStop = stop,
                selectedBus = null,
                showNearbyStopsList = false,
                isFollowingBus = false,
                visibleMapStops = visible,
                cameraTarget = if (flyTo && stop != null) {
                    MapCameraTarget(stop.lat, stop.lng, 16.2)
                } else {
                    state.cameraTarget
                }
            )
        }
    }

    fun dismissSelection() {
        _uiState.update {
            it.copy(
                selectedBus = null,
                selectedStop = null,
                showNearbyStopsList = false,
                isFollowingBus = false
            )
        }
    }

    private fun applyBusFilters(
        buses: List<BusInfo>,
        query: String,
        routeFilter: String?,
        movingOnly: Boolean
    ): List<BusInfo> {
        val q = query.trim().lowercase()
        return buses.filter { bus ->
            val matchesRoute = routeFilter == null || bus.route.equals(routeFilter, ignoreCase = true)
            val matchesMoving = !movingOnly || bus.speedKmh >= 10
            val matchesQuery = q.isEmpty() ||
                bus.route.lowercase().contains(q) ||
                bus.nextStop.lowercase().contains(q) ||
                bus.id.lowercase().contains(q)
            matchesRoute && matchesMoving && matchesQuery
        }
    }

    private fun filterStops(stops: List<BusStop>, query: String): List<BusStop> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return stops.filter {
            it.name.lowercase().contains(q) || it.code.lowercase().contains(q)
        }.take(8)
    }
}
