package com.dtc.radar.data

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight zero-dependency Protobuf wire decoder for GTFS-Realtime VehiclePositions.
 * Supports FeedMessage -> FeedEntity -> VehiclePosition (TripDescriptor, Position, VehicleDescriptor, timestamp).
 */
object GtfsRealtimeParser {

    data class RawVehicleEntity(
        val entityId: String,
        val vehicleId: String?,
        val vehicleLabel: String?,
        val routeId: String?,
        val tripId: String?,
        val latitude: Double?,
        val longitude: Double?,
        val speedMps: Float?,
        val timestampSeconds: Long?
    )

    fun parseFeed(bytes: ByteArray): List<RawVehicleEntity> {
        val entities = mutableListOf<RawVehicleEntity>()
        val reader = ProtoReader(bytes, 0, bytes.size)
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            if (fieldNumber == 2 && wireType == 2) {
                val len = reader.readVarint().toInt()
                val sub = reader.slice(len)
                parseFeedEntity(sub)?.let { entities.add(it) }
            } else {
                reader.skipField(wireType)
            }
        }
        return entities
    }

    private fun parseFeedEntity(reader: ProtoReader): RawVehicleEntity? {
        var entityId = ""
        var vehiclePos: VehiclePosData? = null
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when {
                fieldNumber == 1 && wireType == 2 -> entityId = reader.readString()
                fieldNumber == 4 && wireType == 2 -> {
                    val len = reader.readVarint().toInt()
                    vehiclePos = parseVehiclePosition(reader.slice(len))
                }
                else -> reader.skipField(wireType)
            }
        }
        val vp = vehiclePos ?: return null
        if (vp.lat == null || vp.lng == null) return null
        return RawVehicleEntity(
            entityId = entityId,
            vehicleId = vp.vehicleId,
            vehicleLabel = vp.vehicleLabel,
            routeId = vp.routeId,
            tripId = vp.tripId,
            latitude = vp.lat,
            longitude = vp.lng,
            speedMps = vp.speedMps,
            timestampSeconds = vp.timestamp
        )
    }

    private data class VehiclePosData(
        var tripId: String? = null,
        var routeId: String? = null,
        var lat: Double? = null,
        var lng: Double? = null,
        var speedMps: Float? = null,
        var timestamp: Long? = null,
        var vehicleId: String? = null,
        var vehicleLabel: String? = null
    )

    private fun parseVehiclePosition(reader: ProtoReader): VehiclePosData {
        val data = VehiclePosData()
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when {
                fieldNumber == 1 && wireType == 2 -> {
                    val len = reader.readVarint().toInt()
                    parseTripDescriptor(reader.slice(len), data)
                }
                fieldNumber == 2 && wireType == 2 -> {
                    val len = reader.readVarint().toInt()
                    parsePosition(reader.slice(len), data)
                }
                fieldNumber == 5 && wireType == 0 -> data.timestamp = reader.readVarint()
                fieldNumber == 8 && wireType == 2 -> {
                    val len = reader.readVarint().toInt()
                    parseVehicleDescriptor(reader.slice(len), data)
                }
                else -> reader.skipField(wireType)
            }
        }
        return data
    }

    private fun parseTripDescriptor(reader: ProtoReader, data: VehiclePosData) {
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when {
                fieldNumber == 1 && wireType == 2 -> data.tripId = reader.readString()
                fieldNumber == 5 && wireType == 2 -> data.routeId = reader.readString()
                else -> reader.skipField(wireType)
            }
        }
    }

    private fun parseVehicleDescriptor(reader: ProtoReader, data: VehiclePosData) {
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when {
                fieldNumber == 1 && wireType == 2 -> data.vehicleId = reader.readString()
                fieldNumber == 2 && wireType == 2 -> data.vehicleLabel = reader.readString()
                else -> reader.skipField(wireType)
            }
        }
    }

    private fun parsePosition(reader: ProtoReader, data: VehiclePosData) {
        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07).toInt()
            when {
                fieldNumber == 1 && wireType == 5 -> data.lat = reader.readFloat().toDouble()
                fieldNumber == 2 && wireType == 5 -> data.lng = reader.readFloat().toDouble()
                fieldNumber == 5 && wireType == 5 -> data.speedMps = reader.readFloat()
                else -> reader.skipField(wireType)
            }
        }
    }

    private class ProtoReader(
        private val buffer: ByteArray,
        start: Int,
        private val end: Int
    ) {
        private var pos = start

        fun hasRemaining(): Boolean = pos < end

        fun slice(length: Int): ProtoReader {
            val safeLen = length.coerceAtLeast(0).coerceAtMost(end - pos)
            val sub = ProtoReader(buffer, pos, pos + safeLen)
            pos += safeLen
            return sub
        }

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < end) {
                val b = buffer[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
                if (shift >= 64) break
            }
            return result
        }

        fun readFloat(): Float {
            if (pos + 4 > end) {
                pos = end
                return 0f
            }
            val f = ByteBuffer.wrap(buffer, pos, 4).order(ByteOrder.LITTLE_ENDIAN).float
            pos += 4
            return f
        }

        fun readString(): String {
            val len = readVarint().toInt().coerceAtLeast(0).coerceAtMost(end - pos)
            val str = String(buffer, pos, len, Charsets.UTF_8)
            pos += len
            return str
        }

        fun skipField(wireType: Int) {
            when (wireType) {
                0 -> readVarint()
                1 -> pos = (pos + 8).coerceAtMost(end)
                2 -> {
                    val len = readVarint().toInt().coerceAtLeast(0)
                    pos = (pos + len).coerceAtMost(end)
                }
                5 -> pos = (pos + 4).coerceAtMost(end)
                else -> pos = end
            }
        }
    }
}
