package com.dtc.radar.data

import android.content.Context
import com.dtc.radar.BuildConfig
import com.dtc.radar.model.BusInfo
import com.dtc.radar.model.BusStop
import com.dtc.radar.model.DelhiMasterStops
import com.dtc.radar.model.NextStopEta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class TransitEngine(
    initialStops: List<BusStop> = DelhiMasterStops.stops
) {

    private data class BusPingHistory(val lat: Double, val lng: Double, val timeSeconds: Long)

    private val busHistory = ConcurrentHashMap<String, BusPingHistory>()

    @Volatile
    private var allStops: List<BusStop> = initialStops

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun getAllStops(): List<BusStop> = allStops

    suspend fun loadBundledStops(context: Context): List<BusStop> = withContext(Dispatchers.IO) {
        val loaded = runCatching {
            context.assets.open("delhi_stops.tsv").use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    val list = ArrayList<BusStop>(3600)
                    reader.forEachLine { line ->
                        if (line.isBlank()) return@forEachLine
                        val parts = line.split('\t')
                        if (parts.size >= 5) {
                            val lat = parts[3].toDoubleOrNull() ?: return@forEachLine
                            val lng = parts[4].toDoubleOrNull() ?: return@forEachLine
                            val isHub = parts.getOrNull(5) == "1"
                            list.add(
                                BusStop(
                                    id = parts[0],
                                    code = parts[1],
                                    name = parts[2],
                                    lat = lat,
                                    lng = lng,
                                    isMajorHub = isHub
                                )
                            )
                        }
                    }
                    list
                }
            }
        }.getOrNull()

        if (!loaded.isNullOrEmpty()) {
            allStops = loaded
        }
        allStops
    }

    suspend fun fetchLiveBuses(apiKey: String = BuildConfig.OTD_API_KEY): Result<List<BusInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val effectiveKey = apiKey.trim().ifEmpty { BuildConfig.OTD_API_KEY }
                val otdUrl =
                    "https://dts-backend.transportstack.in/api/dataset/otd/get-file?agency=delhi-buses&category=realtime_gtfs&filename=VehiclePositions.pb"

                val request = Request.Builder()
                    .url(otdUrl)
                    .header("x-api-key", effectiveKey)
                    .header("User-Agent", "DTCRadarAndroid/1.0")
                    .header("Accept-Encoding", "gzip")
                    .build()

                val bytes = client.newCall(request).execute().use { response ->
                    if (response.code == 401 || response.code == 403) {
                        error("Invalid API key (${response.code}). Tap Settings to set key from delhi.transportstack.in")
                    }
                    if (!response.isSuccessful) {
                        error("Transport Stack HTTP ${response.code}")
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    if (contentType.contains("text/html", ignoreCase = true)) {
                        error("Unexpected HTML response from server")
                    }
                    response.body?.bytes() ?: ByteArray(0)
                }

                val entities = GtfsRealtimeParser.parseFeed(bytes)
                val nowSec = System.currentTimeMillis() / 1000L
                val validBuses = mutableListOf<BusInfo>()

                for (entity in entities) {
                    val lat = entity.latitude ?: continue
                    val lng = entity.longitude ?: continue
                    if (lat == 0.0 && lng == 0.0) continue

                    val busId = entity.vehicleLabel?.takeIf { it.isNotBlank() }
                        ?: entity.vehicleId?.takeIf { it.isNotBlank() }
                        ?: entity.entityId

                    val pingTime = entity.timestampSeconds ?: nowSec
                    val age = (nowSec - pingTime).coerceAtLeast(0L)

                    // Ghost Bus Filter: drop stale GPS pings older than 180 seconds
                    if (age <= 180L) {
                        val routeNo = resolveRoute(entity.routeId, entity.tripId)

                        var calculatedSpeed = 0
                        val prev = busHistory[busId]
                        if (prev != null) {
                            val dist = getMeters(prev.lat, prev.lng, lat, lng)
                            val timeDiff = max(nowSec - prev.timeSeconds, 1L)
                            calculatedSpeed = ((dist / timeDiff) * 3.6).roundToInt()
                        }

                        var finalSpeed =
                            entity.speedMps?.let { (it * 3.6f).roundToInt() } ?: calculatedSpeed
                        if (finalSpeed > 80) finalSpeed = 38

                        busHistory[busId] = BusPingHistory(lat, lng, nowSec)

                        val nextStop = findNextStopWithEta(lat, lng, finalSpeed)

                        validBuses.add(
                            BusInfo(
                                id = busId,
                                route = routeNo,
                                lat = lat,
                                lng = lng,
                                speedKmh = finalSpeed,
                                nextStop = nextStop.name,
                                distanceToNextMeters = nextStop.distanceMeters,
                                etaMins = nextStop.etaMinutes,
                                etaTime = nextStop.etaTime,
                                ageSeconds = age
                            )
                        )
                    }
                }

                validBuses
            }
        }

    suspend fun computeNearbyStops(userLat: Double, userLng: Double): List<BusStop> =
        withContext(Dispatchers.IO) {
            allStops.map { stop ->
                stop.copy(
                    distanceMeters = getMeters(userLat, userLng, stop.lat, stop.lng).roundToInt()
                )
            }.sortedBy { it.distanceMeters }
        }

    private fun resolveRoute(routeId: String?, tripId: String?): String {
        if (!routeId.isNullOrBlank()) {
            return routeId.replace(Regex("_UP|_DN", RegexOption.IGNORE_CASE), "")
        }
        if (!tripId.isNullOrBlank()) {
            return tripId.split("_").firstOrNull()?.takeIf { it.isNotBlank() } ?: "DTC"
        }
        return "DTC"
    }

    fun findNextStopWithEta(busLat: Double, busLng: Double, currentSpeedKmh: Int): NextStopEta {
        val stopsSnapshot = allStops
        var closestName: String? = null
        var minD = Double.POSITIVE_INFINITY

        // Fast bounding-box pass (~3.3 km) across all 3,466+ stops
        for (st in stopsSnapshot) {
            if (abs(st.lat - busLat) > 0.03 || abs(st.lng - busLng) > 0.03) continue
            val d = getMeters(busLat, busLng, st.lat, st.lng)
            if (d > 40.0 && d < minD) {
                minD = d
                closestName = st.name
            }
        }

        // Fallback full scan if bus is outside 3.3 km of any stop
        if (closestName == null) {
            for (st in stopsSnapshot) {
                val d = getMeters(busLat, busLng, st.lat, st.lng)
                if (d > 40.0 && d < minD) {
                    minD = d
                    closestName = st.name
                }
            }
        }

        if (closestName == null) {
            return NextStopEta(
                name = "Approaching Terminal",
                distanceMeters = 0,
                etaMinutes = 1,
                etaTime = "Arriving"
            )
        }

        val effectiveSpeed = if (currentSpeedKmh > 5) currentSpeedKmh else 18
        val speedMps = (effectiveSpeed * 1000.0) / 3600.0
        val secondsToReach = (minD / speedMps).roundToInt()
        val minutesToReach = max(1, (secondsToReach / 60.0).roundToInt())

        val arrivalDate = Date(System.currentTimeMillis() + secondsToReach * 1000L)
        val formatter = SimpleDateFormat("hh:mm a", Locale.getDefault())

        return NextStopEta(
            name = closestName,
            distanceMeters = minD.roundToInt(),
            etaMinutes = minutesToReach,
            etaTime = formatter.format(arrivalDate)
        )
    }

    companion object {
        fun getMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371e3
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            return r * (2 * atan2(sqrt(a), sqrt(1 - a)))
        }
    }
}
