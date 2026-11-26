package com.skyage.app

import com.skyage.app.data.decodeSnapshot
import com.skyage.app.data.stateFromAircraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class FeedRowTest {
    private val now = 1_700_000_000_000L
    private fun row(vararg fields: Pair<String, Any?>): Map<String, Any?> = mapOf(
        "hex" to "3c6444", "flight" to " DLH441  ", "seen" to 1.0,
        "lat" to 50.0333, "lon" to 8.5706, "seen_pos" to 10.25,
    ) + fields

    @Test
    fun objectFieldsConvertReportedUnitsAndUsePositionTime() {
        val state = stateFromAircraft(row(
            "alt_baro" to 37_000, "gs" to 450.0, "track" to 104.2, "baro_rate" to -600,
        ), now.toDouble())!!
        assertEquals("3c6444", state.icao24)
        assertEquals("DLH441", state.callsign)
        assertEquals("", state.originCountry)
        assertEquals(1_699_999_989L, state.lastContact)
        assertEquals(50.0333, state.lat!!, 1e-9)
        assertEquals(8.5706, state.lon!!, 1e-9)
        assertEquals(11_277.6, state.baroAltitudeM!!, 1e-9)
        assertEquals(231.5, state.velocityMs!!, 1e-9)
        assertEquals(104.2, state.headingDeg!!, 1e-9)
        assertEquals(-3.048, state.verticalRateMs!!, 1e-9)
        assertEquals(false, state.onGround)
    }

    @Test
    fun onlyReportedBarometricAltitudeDeterminesGroundStatus() {
        val ground = stateFromAircraft(row("alt_baro" to "ground"), now.toDouble())!!
        assertEquals(true, ground.onGround)
        assertNull(ground.baroAltitudeM)
        assertEquals(false, stateFromAircraft(row("alt_baro" to 0), now.toDouble())!!.onGround)
        for (altitude in listOf(null, "unknown", "12000", Double.NaN, Double.POSITIVE_INFINITY)) {
            val unknown = stateFromAircraft(row("alt_baro" to altitude, "alt_geom" to 12_000), now.toDouble())!!
            assertNull(unknown.onGround)
            assertNull(unknown.baroAltitudeM)
        }
    }

    @Test
    fun aRecentMessageCannotFreshenAnOldPosition() {
        val state = stateFromAircraft(row("seen_pos" to 60.001, "seen" to 0), now.toDouble())!!
        assertNull(state.lat)
        assertNull(state.lon)
        assertEquals(now / 1_000, state.lastContact)
    }

    @Test
    fun freshnessIncludesTransportAgeAndAcceptsSixtySecondsExactly() {
        assertEquals(50.0333, stateFromAircraft(row("seen_pos" to 60), now.toDouble())!!.lat!!, 1e-9)
        assertEquals(50.0333, stateFromAircraft(row("seen_pos" to 59), now.toDouble(), now + 1_000)!!.lat!!, 1e-9)
        assertNull(stateFromAircraft(row("seen_pos" to 59), now.toDouble(), now + 1_001)!!.lat)
        assertNull(stateFromAircraft(row("seen_pos" to -1), now.toDouble())!!.lat)
        assertNull(stateFromAircraft(row("seen_pos" to 0), now.toDouble(), now - 1)!!.lat)
    }

    @Test
    fun missingOrInvalidCoordinateClearsThePairButRetainsTheAircraft() {
        for ((field, value) in listOf(
            "lat" to null, "lon" to null, "lat" to 90.01, "lon" to -180.01,
            "lat" to Double.NaN, "lon" to Double.POSITIVE_INFINITY, "lat" to "north",
            "seen_pos" to null, "seen_pos" to Double.NaN,
        )) {
            val state = stateFromAircraft(row(field to value), now.toDouble())!!
            assertEquals("DLH441", state.callsign)
            assertNull(state.lat)
            assertNull(state.lon)
            assertEquals(now / 1_000 - 1, state.lastContact)
        }
        val edge = stateFromAircraft(row("lat" to -90, "lon" to 180), now.toDouble())!!
        assertEquals(-90.0, edge.lat!!, 0.0)
        assertEquals(180.0, edge.lon!!, 0.0)
    }

    @Test
    fun estimatedLastPositionAndGeometricValuesAreNotInventedFixes() {
        val state = stateFromAircraft(row(
            "lat" to null, "lon" to null, "seen" to null,
            "lastPosition" to mapOf("lat" to 50.0, "lon" to 8.0, "seen_pos" to 0),
            "alt_geom" to 10_000, "geom_rate" to 600,
        ), now.toDouble())!!
        assertNull(state.lat)
        assertNull(state.lon)
        assertNull(state.baroAltitudeM)
        assertNull(state.verticalRateMs)
        assertNull(state.onGround)
        assertEquals(0L, state.lastContact)
    }

    @Test
    fun optionalAndWronglyTypedNumbersAreAbsentNotZero() {
        val state = stateFromAircraft(row(
            "gs" to "fast", "track" to 361, "baro_rate" to Double.NEGATIVE_INFINITY,
        ), now.toDouble())!!
        assertNull(state.velocityMs)
        assertNull(state.headingDeg)
        assertNull(state.verticalRateMs)
        assertNull(state.baroAltitudeM)
        assertNull(state.onGround)
        assertNull(stateFromAircraft(row("gs" to -1), now.toDouble())!!.velocityMs)
        assertNull(stateFromAircraft(row("track" to -1), now.toDouble())!!.headingDeg)
        val zero = stateFromAircraft(row("gs" to 0, "track" to 0, "baro_rate" to 0), now.toDouble())!!
        assertEquals(0.0, zero.velocityMs!!, 0.0)
        assertEquals(0.0, zero.headingDeg!!, 0.0)
        assertEquals(0.0, zero.verticalRateMs!!, 0.0)
    }

    @Test
    fun unidentifiedRowsAreSkippedAndAnEmptyAircraftArrayIsARealSuccess() {
        assertNull(stateFromAircraft(emptyMap<String, Any?>(), now.toDouble()))
        assertNull(stateFromAircraft(row("flight" to "bad/path"), now.toDouble()))
        assertEquals(emptyList<Any>(), decodeSnapshot(mapOf("now" to now, "ac" to emptyList<Any>()), now))
        val states = decodeSnapshot(mapOf("now" to now, "ac" to listOf(null, 123, emptyMap<String, Any?>(), row())), now)
        assertEquals(listOf("DLH441"), states.map { it.callsign })
    }

    @Test
    fun malformedRootCannotMasqueradeAsAnEmptySuccess() {
        for (root in listOf(
            emptyMap(), mapOf("now" to now), mapOf("now" to now, "ac" to null),
            mapOf("now" to now, "ac" to "not an array"), mapOf("ac" to emptyList<Any>()),
            mapOf("now" to Double.NaN, "ac" to emptyList<Any>()),
            mapOf("now" to "soon", "ac" to emptyList<Any>()),
        )) assertThrows(IOException::class.java) { decodeSnapshot(root, now) }
    }
}
