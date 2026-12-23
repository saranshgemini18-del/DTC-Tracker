package com.dtc.radar.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dtc.radar.BuildConfig
import com.dtc.radar.data.TransitEngine
import com.dtc.radar.model.BusInfo
import com.dtc.radar.model.BusStop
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

data class RadarUiState(
    val allBuses: List<BusInfo> = emptyList(),
    val filteredBuses: List<BusInfo> = emptyList(),
    val stops: List<BusStop> = emptyList(),
    val matchingStops: List<BusStop> = emptyList(),
    val nearestStop: BusStop? = null,
    val searchQuery: String = "",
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
    private val timeFormatter = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())

    init {
        loadStops(28.6139, 77.2090)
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
            _uiState.update { state ->
                val filtered = filterBuses(buses, state.searchQuery)
                val updatedSelected = state.selectedBus?.let { sel ->
                    buses.find { it.id == sel.id } ?: sel
                }
                state.copy(
                    allBuses = buses,
                    filteredBuses = filtered,
                    selectedBus = updatedSelected,
                    isLoading = false,
                    errorMessage = null,
                    lastSyncTime = syncTime
                )
            }
        }.onFailure { err ->
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to sync OTD feed"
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
            TransitEngine.getMeters(prev.first, prev.second, lat, lng) > 150.0

        _uiState.update { state ->
            state.copy(
                userLocation = lat to lng,
                cameraTarget = if (flyToUser) MapCameraTarget(lat, lng, 15.0) else state.cameraTarget
            )
        }
        if (movedSignificantly || flyToUser) {
            loadStops(lat, lng)
        }
    }

    private fun loadStops(lat: Double, lng: Double) {
        viewModelScope.launch {
            val stops = engine.fetchNearbyStops(lat, lng)
            _uiState.update { state ->
                val matching = filterStops(stops, state.searchQuery)
                state.copy(
                    stops = stops,
                    matchingStops = matching,
                    nearestStop = stops.firstOrNull()
                )
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            val q = query.trim().lowercase()
            val filtered = filterBuses(state.allBuses, q)
            val matchedStops = filterStops(state.stops, q)

            val firstStop = matchedStops.firstOrNull()
            val target = when {
                q.isNotEmpty() && firstStop != null ->
                    MapCameraTarget(firstStop.lat, firstStop.lng, 15.5)
                q.isNotEmpty() && filtered.isNotEmpty() -> {
                    val first = filtered.first()
                    MapCameraTarget(first.lat, first.lng, 14.0)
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

    fun clearSearch() {
        _uiState.update { state ->
            state.copy(
                searchQuery = "",
                filteredBuses = state.allBuses,
                matchingStops = emptyList()
            )
        }
    }

    fun selectBus(bus: BusInfo?, flyTo: Boolean = false) {
        _uiState.update { state ->
            state.copy(
                selectedBus = bus,
                selectedStop = null,
                cameraTarget = if (flyTo && bus != null) {
                    MapCameraTarget(bus.lat, bus.lng, 15.5)
                } else {
                    state.cameraTarget
                }
            )
        }
    }

    fun selectStop(stop: BusStop?, flyTo: Boolean = false) {
        _uiState.update { state ->
            state.copy(
                selectedStop = stop,
                selectedBus = null,
                cameraTarget = if (flyTo && stop != null) {
                    MapCameraTarget(stop.lat, stop.lng, 16.0)
                } else {
                    state.cameraTarget
                }
            )
        }
    }

    fun dismissSelection() {
        _uiState.update { it.copy(selectedBus = null, selectedStop = null) }
    }

    private fun filterBuses(buses: List<BusInfo>, query: String): List<BusInfo> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return buses
        return buses.filter {
            it.route.lowercase().contains(q) ||
                it.nextStop.lowercase().contains(q) ||
                it.id.lowercase().contains(q)
        }
    }

    private fun filterStops(stops: List<BusStop>, query: String): List<BusStop> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return stops.filter { it.name.lowercase().contains(q) }.take(5)
    }
}
