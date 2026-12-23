package com.dtc.radar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.dtc.radar.BuildConfig
import com.dtc.radar.model.BusInfo
import com.dtc.radar.model.BusStop
import com.dtc.radar.model.RouteSummary
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.FolderOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File
import kotlin.math.roundToInt

private val BgDark = Color(0xFF0B1120)
private val CardBg = Color(0xF00F172A)
private val BorderSubtle = Color(0x26FFFFFF)
private val AccentBlue = Color(0xFF38BDF8)
private val PrimaryBlue = Color(0xFF3B82F6)
private val RadarGreen = Color(0xFF22C55E)
private val BusRed = Color(0xFFDC2626)
private val AmberWarn = Color(0xFFF59E0B)
private val TextMuted = Color(0xFF94A3B8)
private val TextSecondary = Color(0xFFCBD5E1)

@Composable
fun RadarScreen(viewModel: RadarViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var showSettingsDialog by remember { mutableStateOf(false) }
    var mapZoomControl by remember { mutableStateOf<MapView?>(null) }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            fetchBestLastLocation(context)?.let { (lat, lng) ->
                viewModel.onUserLocationUpdated(lat, lng, flyToUser = true)
            }
        }
    }

    LaunchedEffect(Unit) {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = context.cacheDir
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles").apply { mkdirs() }
        }
        if (!hasLocationPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            fetchBestLastLocation(context)?.let { (lat, lng) ->
                viewModel.onUserLocationUpdated(lat, lng, flyToUser = true)
            }
        }
    }

    DisposableEffect(hasLocationPermission) {
        if (!hasLocationPermission) {
            onDispose { }
        } else {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            var firstFix = true
            val listener = LocationListener { loc ->
                viewModel.onUserLocationUpdated(
                    loc.latitude,
                    loc.longitude,
                    flyToUser = firstFix
                )
                firstFix = false
            }
            @SuppressLint("MissingPermission")
            runCatching {
                lm?.let {
                    if (it.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                        it.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 15f, listener)
                    }
                    if (it.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                        it.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000L, 25f, listener)
                    }
                }
            }
            onDispose {
                runCatching { lm?.removeUpdates(listener) }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
    ) {
        OsmRadarMap(
            buses = state.filteredBuses,
            stops = state.visibleMapStops,
            userLocation = state.userLocation,
            cameraTarget = state.cameraTarget,
            onMapReady = { mapZoomControl = it },
            onViewportChanged = { minLat, maxLat, minLng, maxLng, zoom ->
                viewModel.onMapViewportChanged(minLat, maxLat, minLng, maxLng, zoom)
            },
            onBusClick = { viewModel.selectBus(it) },
            onStopClick = { viewModel.selectStop(it) }
        )

        // Top HUD: Live Radar Bar + Search Bar + Quick Filter Chips + Search Results
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopRadarBar(
                busCount = state.filteredBuses.size,
                totalCount = state.allBuses.size,
                searchQuery = state.searchQuery,
                stopsCount = state.allStopsSorted.size,
                isLoading = state.isLoading,
                isRefreshing = state.isRefreshing,
                errorMessage = state.errorMessage,
                lastSyncTime = state.lastSyncTime,
                onRefreshClick = { viewModel.refreshNow() },
                onSettingsClick = { showSettingsDialog = true }
            )

            if (state.errorMessage?.contains("API key", ignoreCase = true) == true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xEE78350F))
                        .border(1.dp, AmberWarn, RoundedCornerShape(10.dp))
                        .clickable { showSettingsDialog = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "API key required for live buses • Tap to configure",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "SETUP",
                        color = AmberWarn,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            SearchBar(
                query = state.searchQuery,
                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                onClear = { viewModel.clearSearch() }
            )

            QuickFilterChipsRow(
                movingOnly = state.movingOnly,
                showNearbyStops = state.showNearbyStopsList,
                selectedRoute = state.selectedRouteFilter,
                topRoutes = state.topRoutes,
                onToggleMovingOnly = { viewModel.toggleMovingOnly() },
                onToggleNearbyStops = { viewModel.toggleNearbyStopsList() },
                onSelectRoute = { viewModel.toggleRouteFilter(it) }
            )

            if (state.searchQuery.isNotBlank() &&
                state.selectedBus == null &&
                state.selectedStop == null
            ) {
                SearchResultsPanel(
                    matchingStops = state.matchingStops,
                    matchingBuses = state.filteredBuses.take(8),
                    onStopSelected = { viewModel.selectStop(it, flyTo = true) },
                    onBusSelected = { viewModel.selectBus(it, flyTo = true) }
                )
            }
        }

        // Right-side Map Controls: Zoom In, Zoom Out, Locate Me
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 14.dp, bottom = 144.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { mapZoomControl?.controller?.zoomIn() },
                containerColor = CardBg,
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Add, contentDescription = "Zoom In", modifier = Modifier.size(20.dp))
            }
            SmallFloatingActionButton(
                onClick = { mapZoomControl?.controller?.zoomOut() },
                containerColor = CardBg,
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Zoom Out", modifier = Modifier.size(20.dp))
            }
            FloatingActionButton(
                onClick = {
                    if (hasLocationPermission) {
                        val loc = fetchBestLastLocation(context)
                        if (loc != null) {
                            viewModel.onUserLocationUpdated(loc.first, loc.second, flyToUser = true)
                        } else {
                            viewModel.onUserLocationUpdated(28.6139, 77.2090, flyToUser = true)
                        }
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                containerColor = PrimaryBlue,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.size(50.dp)
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Locate Me")
            }
        }

        // Bottom Area: Nearby Stops Drawer / Bus Detail / Stop Detail / Nearest Stop Card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(visible = state.showNearbyStopsList) {
                NearbyStopsSheet(
                    stops = state.allStopsSorted.take(20),
                    onStopClick = { viewModel.selectStop(it, flyTo = true) },
                    onClose = { viewModel.toggleNearbyStopsList() }
                )
            }

            when {
                state.selectedBus != null -> BusDetailCard(
                    bus = state.selectedBus!!,
                    isFollowing = state.isFollowingBus,
                    onToggleFollow = { viewModel.toggleFollowBus() },
                    onCenter = { viewModel.selectBus(state.selectedBus, flyTo = true) },
                    onClose = { viewModel.dismissSelection() }
                )
                state.selectedStop != null -> StopDetailCard(
                    stop = state.selectedStop!!,
                    onClose = { viewModel.dismissSelection() }
                )
                else -> NearestStopCard(
                    nearestStop = state.nearestStop,
                    totalStops = state.allStopsSorted.size,
                    showNearbyList = state.showNearbyStopsList,
                    onToggleNearbyList = { viewModel.toggleNearbyStopsList() }
                )
            }
        }
    }

    if (showSettingsDialog) {
        ApiKeySettingsDialog(
            currentKey = state.apiKey,
            onDismiss = { showSettingsDialog = false },
            onSave = { newKey ->
                viewModel.updateApiKey(newKey)
                showSettingsDialog = false
            }
        )
    }
}

@Composable
private fun TopRadarBar(
    busCount: Int,
    totalCount: Int,
    searchQuery: String,
    stopsCount: Int,
    isLoading: Boolean,
    isRefreshing: Boolean,
    errorMessage: String?,
    lastSyncTime: String?,
    onRefreshClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val statusText = when {
        isLoading && totalCount == 0 -> "Scanning DTC radar..."
        errorMessage != null && totalCount == 0 -> "Feed offline • Tap ⚙️"
        errorMessage != null -> "$totalCount Active (Reconnecting)"
        searchQuery.isNotBlank() -> "$busCount matching \"${searchQuery.trim()}\""
        else -> "$totalCount DTC Buses Active"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardBg)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(if (errorMessage != null) BusRed else RadarGreen)
            )
            Column {
                Text(
                    text = statusText,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append("$stopsCount DTC stands")
                        if (lastSyncTime != null) {
                            append(" • Synced $lastSyncTime")
                        }
                    },
                    color = TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onRefreshClick,
                enabled = !isRefreshing,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Feed",
                    tint = if (isRefreshing) AccentBlue else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "API Settings",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickFilterChipsRow(
    movingOnly: Boolean,
    showNearbyStops: Boolean,
    selectedRoute: String?,
    topRoutes: List<RouteSummary>,
    onToggleMovingOnly: () -> Unit,
    onToggleNearbyStops: () -> Unit,
    onSelectRoute: (String?) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        item {
            FilterPill(
                label = "🚏 Nearby Stands",
                selected = showNearbyStops,
                onClick = onToggleNearbyStops
            )
        }
        item {
            FilterPill(
                label = "⚡ Moving",
                selected = movingOnly,
                onClick = onToggleMovingOnly
            )
        }
        if (selectedRoute != null) {
            item {
                FilterPill(
                    label = "✕ Route $selectedRoute",
                    selected = true,
                    accentColor = BusRed,
                    onClick = { onSelectRoute(null) }
                )
            }
        }
        items(topRoutes, key = { it.route }) { summary ->
            val isSelected = selectedRoute == summary.route
            FilterPill(
                label = "🚌 ${summary.route} (${summary.busCount})",
                selected = isSelected,
                accentColor = BusRed,
                onClick = { onSelectRoute(summary.route) }
            )
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    accentColor: Color = PrimaryBlue,
    onClick: () -> Unit
) {
    val bg = if (selected) accentColor else CardBg
    val border = if (selected) Color.White.copy(alpha = 0.4f) else BorderSubtle
    Text(
        text = label,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = "Search",
            tint = TextMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = "Search any Route (534) or DTC Bus Stand...",
                    color = TextMuted,
                    fontSize = 14.sp
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(AccentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchResultsPanel(
    matchingStops: List<BusStop>,
    matchingBuses: List<BusInfo>,
    onStopSelected: (BusStop) -> Unit,
    onBusSelected: (BusInfo) -> Unit
) {
    if (matchingStops.isEmpty() && matchingBuses.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = CardBg,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
    ) {
        LazyColumn(modifier = Modifier.padding(vertical = 4.dp)) {
            items(matchingStops, key = { "stop_${it.id}" }) { stop ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onStopSelected(stop) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "🚏 ${stop.name}",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (stop.code.isNotBlank()) {
                            Text(
                                text = "Code: ${stop.code}",
                                color = TextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Text(
                        text = formatDistance(stop.distanceMeters),
                        color = AccentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider(color = BorderSubtle)
            }
            items(matchingBuses, key = { "bus_${it.id}" }) { bus ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onBusSelected(bus) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "🚌 Route ${bus.route} (${bus.id})",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Next: ${bus.nextStop}",
                            color = TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${bus.etaMins} min • ${bus.speedKmh} km/h",
                        color = RadarGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider(color = BorderSubtle)
            }
        }
    }
}

@Composable
private fun NearbyStopsSheet(
    stops: List<BusStop>,
    onStopClick: (BusStop) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardBg,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CLOSEST DTC BUS STANDS (${stops.size})",
                    color = AccentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onClose, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted)
                }
            }
            HorizontalDivider(color = BorderSubtle)
            LazyColumn {
                items(stops, key = { it.id }) { stop ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onStopClick(stop) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stop.name,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (stop.code.isNotBlank()) {
                                Text(
                                    text = "Stop Code: ${stop.code}",
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatDistance(stop.distanceMeters),
                                color = AccentBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "~${(stop.distanceMeters / 80.0).roundToInt().coerceAtLeast(1)} min walk",
                                color = RadarGreen,
                                fontSize = 10.sp
                            )
                        }
                    }
                    HorizontalDivider(color = BorderSubtle)
                }
            }
        }
    }
}

@Composable
private fun NearestStopCard(
    nearestStop: BusStop?,
    totalStops: Int,
    showNearbyList: Boolean,
    onToggleNearbyList: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NEAREST DTC BUS STAND",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val walkText = nearestStop?.let {
                        "~${(it.distanceMeters / 80.0).roundToInt().coerceAtLeast(1)} min walk"
                    } ?: "--"
                    Text(
                        text = walkText,
                        color = RadarGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (showNearbyList) "Hide" else "All Nearby",
                        color = AccentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x2638BDF8))
                            .clickable(onClick = onToggleNearbyList)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = nearestStop?.name ?: "Loading $totalStops DTC stands...",
                color = AccentBlue,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val distText = nearestStop?.let {
                val codeSuffix = if (it.code.isNotBlank()) " • Code: ${it.code}" else ""
                "Distance: ${formatDistance(it.distanceMeters)} away$codeSuffix"
            } ?: "Tap locate button to find nearest bus stand"
            Text(
                text = distText,
                color = TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun BusDetailCard(
    bus: BusInfo,
    isFollowing: Boolean,
    onToggleFollow: () -> Unit,
    onCenter: () -> Unit,
    onClose: () -> Unit
) {
    val speedColor = when {
        bus.speedKmh >= 15 -> RadarGreen
        bus.speedKmh > 0 -> AmberWarn
        else -> TextMuted
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DirectionsBus,
                        contentDescription = null,
                        tint = BusRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Route ${bus.route}",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isFollowing) "Following" else "Follow",
                        color = if (isFollowing) Color.White else AccentBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isFollowing) PrimaryBlue else Color(0x2638BDF8))
                            .clickable(onClick = onToggleFollow)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(onClick = onCenter, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.GpsFixed, contentDescription = "Center", tint = AccentBlue, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Bus ID: ${bus.id}",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Text(
                    text = "${bus.speedKmh} km/h",
                    color = speedColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "• Ping ${bus.ageSeconds}s ago",
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgDark)
                    .padding(10.dp)
            ) {
                Text(
                    text = "NEXT DTC BUS STAND",
                    color = TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = bus.nextStop,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "⏱️ in ${bus.etaMins} mins (${formatDistance(bus.distanceToNextMeters)})",
                        color = RadarGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "🕒 ${bus.etaTime}",
                        color = AccentBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun StopDetailCard(stop: BusStop, onClose: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (stop.isMajorHub) "🚏 MAJOR DTC TERMINAL" else "🚏 DTC BUS STAND",
                    color = AmberWarn,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted)
                }
            }
            Text(
                text = stop.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            val codePart = if (stop.code.isNotBlank()) "Code: ${stop.code}  •  " else ""
            Text(
                text = "${codePart}${formatDistance(stop.distanceMeters)} (~${(stop.distanceMeters / 80.0).roundToInt().coerceAtLeast(1)} min walk)",
                color = TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun ApiKeySettingsDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var keyInput by remember(currentKey) { mutableStateOf(currentKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        titleContentColor = Color.White,
        textContentColor = TextSecondary,
        title = { Text("Delhi Transport Stack Key", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "OTD (otd.delhi.gov.in) has moved to Delhi Transport Stack. Register at delhi.transportstack.in and subscribe to \"Delhi Buses: GTFS-RT feed\" to get your free x-api-key.",
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    singleLine = true,
                    label = { Text("x-api-key") },
                    textStyle = TextStyle(color = Color.White, fontSize = 13.sp)
                )
                TextButton(onClick = { keyInput = BuildConfig.OTD_API_KEY }) {
                    Text("Reset to Default Key", color = AccentBlue, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(keyInput) }) {
                Text("Save & Sync", color = RadarGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted)
            }
        }
    )
}

@Composable
private fun OsmRadarMap(
    buses: List<BusInfo>,
    stops: List<BusStop>,
    userLocation: Pair<Double, Double>?,
    cameraTarget: MapCameraTarget?,
    onMapReady: (MapView) -> Unit,
    onViewportChanged: (Double, Double, Double, Double, Double) -> Unit,
    onBusClick: (BusInfo) -> Unit,
    onStopClick: (BusStop) -> Unit
) {
    val context = LocalContext.current
    val currentOnBusClick by rememberUpdatedState(onBusClick)
    val currentOnStopClick by rememberUpdatedState(onStopClick)
    val currentOnViewportChanged by rememberUpdatedState(onViewportChanged)

    val stopsOverlay = remember { FolderOverlay() }
    val userOverlay = remember { FolderOverlay() }
    val busesOverlay = remember { FolderOverlay() }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setBuiltInZoomControls(false)
            controller.setZoom(13.0)
            controller.setCenter(GeoPoint(28.6139, 77.2090))
            overlays.add(stopsOverlay)
            overlays.add(userOverlay)
            overlays.add(busesOverlay)

            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean {
                    val box = boundingBox
                    currentOnViewportChanged(
                        box.latSouth,
                        box.latNorth,
                        box.lonWest,
                        box.lonEast,
                        zoomLevelDouble
                    )
                    return false
                }

                override fun onZoom(event: ZoomEvent?): Boolean {
                    val box = boundingBox
                    currentOnViewportChanged(
                        box.latSouth,
                        box.latNorth,
                        box.lonWest,
                        box.lonEast,
                        zoomLevelDouble
                    )
                    return false
                }
            })
        }
    }

    LaunchedEffect(mapView) {
        onMapReady(mapView)
    }

    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    LaunchedEffect(cameraTarget?.nonce) {
        cameraTarget?.let { target ->
            mapView.controller.animateTo(GeoPoint(target.lat, target.lng), target.zoom, 850L)
        }
    }

    LaunchedEffect(stops) {
        stopsOverlay.items.clear()
        val stopIcon = MarkerBitmaps.getStopDrawable(context)
        for (stop in stops) {
            val marker = Marker(mapView).apply {
                position = GeoPoint(stop.lat, stop.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = stopIcon
                infoWindow = null
                setOnMarkerClickListener { _, _ ->
                    currentOnStopClick(stop)
                    true
                }
            }
            stopsOverlay.add(marker)
        }
        mapView.invalidate()
    }

    LaunchedEffect(userLocation) {
        userOverlay.items.clear()
        userLocation?.let { (lat, lng) ->
            val userMarker = Marker(mapView).apply {
                position = GeoPoint(lat, lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = MarkerBitmaps.getUserDrawable(context)
                infoWindow = null
            }
            userOverlay.add(userMarker)
        }
        mapView.invalidate()
    }

    LaunchedEffect(buses) {
        busesOverlay.items.clear()
        for (bus in buses) {
            val marker = Marker(mapView).apply {
                position = GeoPoint(bus.lat, bus.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = MarkerBitmaps.getBusDrawable(context, bus.route)
                infoWindow = null
                setOnMarkerClickListener { _, _ ->
                    currentOnBusClick(bus)
                    true
                }
            }
            busesOverlay.add(marker)
        }
        mapView.invalidate()
    }

    AndroidView(
        factory = { mapView },
        modifier = Modifier.fillMaxSize()
    )
}

private fun formatDistance(meters: Int): String {
    return if (meters >= 1000) {
        "${"%.1f".format(meters / 1000.0)} km"
    } else {
        "${meters}m"
    }
}

@SuppressLint("MissingPermission")
private fun fetchBestLastLocation(context: Context): Pair<Double, Double>? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    var best: Location? = null
    for (p in providers) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
        if (best == null || loc.time > best.time) {
            best = loc
        }
    }
    return best?.let { it.latitude to it.longitude }
}
