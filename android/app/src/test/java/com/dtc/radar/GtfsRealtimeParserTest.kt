package com.dtc.radar

import com.dtc.radar.data.GtfsRealtimeParser
import com.dtc.radar.data.TransitEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GtfsRealtimeParserTest {

    @Test
    fun parsesVehiclePositionEntity() {
        // Build minimal GTFS-RT FeedMessage with 1 VehiclePosition
        val posBytes = ByteArrayOutputStream().apply {
            // field 1: lat = 28.6139f (tag = (1 << 3) | 5 = 0x0D)
            write(0x0D)
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(28.6139f).array())
            // field 2: lng = 77.2090f (tag = (2 << 3) | 5 = 0x15)
            write(0x15)
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(77.2090f).array())
        }.toByteArray()

        val tripBytes = ByteArrayOutputStream().apply {
            val route = "534_UP".toByteArray()
            write((5 shl 3) or 2)
            write(route.size)
            write(route)
        }.toByteArray()

        val vehicleDescBytes = ByteArrayOutputStream().apply {
            val label = "DL1PC1234".toByteArray()
            write((2 shl 3) or 2)
            write(label.size)
            write(label)
        }.toByteArray()

        val vpBytes = ByteArrayOutputStream().apply {
            write((1 shl 3) or 2); write(tripBytes.size); write(tripBytes)
            write((2 shl 3) or 2); write(posBytes.size); write(posBytes)
            write((8 shl 3) or 2); write(vehicleDescBytes.size); write(vehicleDescBytes)
        }.toByteArray()

        val entityBytes = ByteArrayOutputStream().apply {
            val id = "bus-1".toByteArray()
            write((1 shl 3) or 2); write(id.size); write(id)
            write((4 shl 3) or 2); write(vpBytes.size); write(vpBytes)
        }.toByteArray()

        val feedBytes = ByteArrayOutputStream().apply {
            write((2 shl 3) or 2); write(entityBytes.size); write(entityBytes)
        }.toByteArray()

        val parsed = GtfsRealtimeParser.parseFeed(feedBytes)
        assertEquals(1, parsed.size)
        assertEquals("534_UP", parsed[0].routeId)
        assertEquals("DL1PC1234", parsed[0].vehicleLabel)
        assertEquals(28.6139, parsed[0].latitude!!, 0.001)
        assertEquals(77.2090, parsed[0].longitude!!, 0.001)
    }

    @Test
    fun etaPredictorFindsNextStop() {
        val engine = TransitEngine()
        val eta = engine.findNextStopWithEta(28.6139, 77.2090, 20)
        assertTrue(eta.name.isNotBlank())
        assertTrue(eta.etaMinutes >= 1)
    }
}
