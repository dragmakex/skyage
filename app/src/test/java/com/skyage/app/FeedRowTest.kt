package com.skyage.app

import com.skyage.app.data.stateFromRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live feed is an untrusted positional array: a truncated row, a JSON null or a field of the
 * wrong type must cost at most that field. Dropping a whole aircraft over one bad column loses a
 * position the feed did report, and throwing on the row loses the entire snapshot.
 */
class FeedRowTest {

    private fun row(vararg cols: Any?): List<Any?> = cols.toList()

    @Test
    fun aCompleteRowDecodesEveryField() {
        val state = stateFromRow(
            row(
                "3c6444", " DLH441  ", "Germany", 1, 1_700_000_000L,
                8.5706, 50.0333, 11_278.0, false, 249.4, 104.2, -0.3,
            )
        )!!
        assertEquals("3c6444", state.icao24)
        assertEquals("DLH441", state.callsign)
        assertEquals("Germany", state.originCountry)
        assertEquals(1_700_000_000L, state.lastContact)
        assertEquals(8.5706, state.lon!!, 1e-9)
        assertEquals(50.0333, state.lat!!, 1e-9)
        assertEquals(11_278.0, state.baroAltitudeM!!, 1e-9)
        assertFalse(state.onGround)
        assertEquals(249.4, state.velocityMs!!, 1e-9)
        assertEquals(104.2, state.headingDeg!!, 1e-9)
        assertEquals(-0.3, state.verticalRateMs!!, 1e-9)
    }

    @Test
    fun aTruncatedRowIsSkippedRatherThanRead() {
        assertNull(stateFromRow(row("3c6444", "DLH441", "Germany", 1, 1L, 8.5, 50.0, 10_000.0)))
        assertNull(stateFromRow(emptyList()))
    }

    @Test
    fun anAircraftWithNoPositionIsKeptButReportsNoFix() {
        // OpenSky nulls the position of an aircraft it hears but cannot locate; it still has a
        // callsign and a last-contact time, which is what the "lost" copy is built from.
        val state = stateFromRow(
            row("3c6444", "DLH441", "Germany", 1, 1_700_000_000L, null, null, null, false, null, null)
        )!!
        assertNull(state.lat)
        assertNull(state.lon)
        assertEquals(1_700_000_000L, state.lastContact)
    }

    @Test
    fun aWronglyTypedFieldCostsThatFieldAndNotTheRow() {
        val state = stateFromRow(
            row("3c6444", "DLH441", "Germany", 1, "soon", 8.5706, "north", null, "maybe", "fast", 104.2)
        )!!
        assertEquals("DLH441", state.callsign)
        assertEquals(8.5706, state.lon!!, 1e-9)
        assertNull(state.lat)
        assertNull(state.velocityMs)
        assertEquals(0L, state.lastContact)
        assertFalse("an unreadable on-ground flag is not a claim of ground", state.onGround)
        assertEquals(104.2, state.headingDeg!!, 1e-9)
        // A row that ends before the optional vertical rate is still a usable row.
        assertNull(state.verticalRateMs)
        // And a row of nothing but nulls is an aircraft we heard but know nothing about.
        assertTrue(stateFromRow(List(11) { null })!!.callsign.isEmpty())
    }
}
