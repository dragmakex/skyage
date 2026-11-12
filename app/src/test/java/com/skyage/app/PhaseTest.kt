package com.skyage.app

import com.skyage.app.data.Airport
import com.skyage.app.data.FlightPhase
import com.skyage.app.data.LiveState
import com.skyage.app.data.arrivedAt
import com.skyage.app.data.phaseFor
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
}
