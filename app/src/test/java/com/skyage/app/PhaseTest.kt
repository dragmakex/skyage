package com.skyage.app

import com.skyage.app.data.Airport
import com.skyage.app.data.FlightPhase
import com.skyage.app.data.LiveState
import com.skyage.app.data.arrivedAt
import com.skyage.app.data.phaseFor
import com.skyage.app.data.hasFreshPosition
import com.skyage.app.data.livePositions
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The verdict table of SPEC §3.2, one row per branch. The on-ground rows are the ones that matter:
 * a live fix on the ground is not a landing until the position says it stopped at the destination.
 */
class PhaseTest {

    private val jfk = Airport("John F. Kennedy", "JFK", "KJFK", "New York", "US", 40.6413, -73.7781, 0)
    private val lhr = Airport("Heathrow", "LHR", "EGLL", "London", "GB", 51.4700, -0.4543, 0)

    private fun state(lat: Double, lon: Double, onGround: Boolean) = LiveState(
        icao24 = "a1b2c3",
        callsign = "KLM641",
        originCountry = "Netherlands",
        lat = lat,
        lon = lon,
        baroAltitudeM = if (onGround) null else 10_000.0,
        velocityMs = null,
        headingDeg = null,
        verticalRateMs = null,
        onGround = onGround,
        lastContact = 1_700_000_000L,
    )

    private fun verdict(live: LiveState?, last: LiveState?, dest: Airport?) =
        phaseFor(live, arrivedAt(live ?: last, dest))

    @Test
    fun `a live fix in the air is airborne`() {
        assertEquals(FlightPhase.AIRBORNE, verdict(state(41.0, -69.0, onGround = false), null, jfk))
    }

    @Test
    fun `a live fix on the ground away from the destination is on the ground`() {
        // Heathrow, not the filed destination: a diversion or a stop, never an arrival.
        assertEquals(FlightPhase.ON_GROUND, verdict(state(51.47, -0.45, onGround = true), null, jfk))
    }

    @Test
    fun `a live fix on the ground at the destination has landed`() {
        assertEquals(FlightPhase.LANDED, verdict(state(40.65, -73.79, onGround = true), null, jfk))
    }

    @Test
    fun `a flight that stopped transmitting at its destination has landed`() {
        val last = state(40.65, -73.79, onGround = true)
        assertEquals(FlightPhase.LANDED, verdict(live = null, last = last, dest = jfk))
    }

    @Test
    fun `a flight with no live fix and no evidence of arrival has no data`() {
        assertEquals(FlightPhase.NO_DATA, verdict(live = null, last = null, dest = jfk))
        // Last heard over the ocean: a receiver gap is not a landing.
        assertEquals(
            FlightPhase.NO_DATA,
            verdict(live = null, last = state(41.0, -69.0, onGround = false), dest = lhr),
        )
    }

    @Test
    fun `a positioned aircraft with unknown ground status is not called airborne or landed`() {
        val live = state(40.65, -73.79, onGround = false).copy(onGround = null)
        assertEquals(FlightPhase.POSITION_ONLY, verdict(live, null, jfk))
    }

    @Test
    fun `a position stays live through the sixty second boundary`() {
        val fix = state(41.0, -69.0, onGround = false)
        assertEquals(true, fix.hasFreshPosition(fix.lastContact))
        assertEquals(true, fix.hasFreshPosition(fix.lastContact + 60))
        assertEquals(false, fix.hasFreshPosition(fix.lastContact + 61))
    }

    @Test
    fun `future and missing timestamps cannot establish a fresh fix`() {
        val fix = state(41.0, -69.0, onGround = false)
        assertEquals(false, fix.hasFreshPosition(fix.lastContact - 1))
        assertEquals(false, fix.copy(lastContact = 0).hasFreshPosition(0))
    }

    @Test
    fun `a current message without both coordinates is not a live position`() {
        val fix = state(41.0, -69.0, onGround = false)
        assertEquals(false, fix.copy(lat = null).hasFreshPosition(fix.lastContact))
        assertEquals(false, fix.copy(lon = null).hasFreshPosition(fix.lastContact))
    }

    @Test
    fun `a newer positionless alias cannot hide a fresh fix`() {
        val fix = state(41.0, -69.0, onGround = false)
        val message = fix.copy(callsign = "KLM0641", lat = null, lon = null, lastContact = fix.lastContact + 1)
        val live = livePositions(listOf(fix, message), fix.lastContact + 2)
        assertEquals(fix, live["KLM641"])
        assertEquals(emptyMap<String, LiveState>(), livePositions(listOf(fix), fix.lastContact + 61))
    }
}
