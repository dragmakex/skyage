package com.skyage.app

import com.skyage.app.UiState
import com.skyage.app.data.FlightPhase
import com.skyage.app.data.FlightView
import com.skyage.app.data.TrackedFlight
import com.skyage.app.ui.awaitingFirstSnapshot
import com.skyage.app.ui.heardWhen
import com.skyage.app.ui.noSignalCopy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class NoSignalCopyTest {

    private lateinit var original: TimeZone

    /** The app speaks the phone's zone, so every test states the zone it is testing. */
    @Before
    fun pinZone() {
        original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreZone() {
        TimeZone.setDefault(original)
    }

    @Test
    fun `a fix short of the airport says how far short`() {
        // Grouping follows the device locale, so build the expectation the same way the app does.
        val distance = "%,d".format(2_300)
        assertEquals(
            "Last heard at 12:21, $distance km from DEL. Nothing since: it may have landed " +
                "elsewhere, or flown out of receiver coverage.",
            noSignalCopy("at 12:21", 2_300.4, "DEL"),
        )
    }

    @Test
    fun `a fix with no usable distance still gives the time`() {
        assertEquals(
            "Last heard at 12:21, and nothing since. It may have landed, or flown out of " +
                "receiver coverage.",
            noSignalCopy("at 12:21", null, "DEL"),
        )
    }

    @Test
    fun `never seen reads differently from lost`() {
        assertEquals(
            "No matching callsign in the latest update. The aircraft may be outside coverage or using a different callsign. Arrival is unknown.",
            noSignalCopy(null, null, "DEL"),
        )
    }

    /** 2026-11-10T14:30:00Z, a fixed "now" so the day boundaries cannot drift with the clock. */
    private val now = 1_794_311_400_000L

    private fun utc(year: Int, month: Int, day: Int) = java.time.LocalDateTime
        .of(year, month, day, 13, 51)
        .toInstant(java.time.ZoneOffset.UTC)
        .epochSecond

    @Test
    fun `a fix from today gives the time alone`() {
        assertEquals("at 13:51", heardWhen(utc(2026, 11, 10), now))
    }

    @Test
    fun `a fix from yesterday says so`() {
        assertEquals("yesterday at 13:51", heardWhen(utc(2026, 11, 9), now))
    }

    @Test
    fun `an older fix names the day, in the device month names`() {
        val older = heardWhen(utc(2026, 11, 7), now)
        org.junit.Assert.assertTrue(older, Regex("^on 7 \\S+ at 13:51$").matches(older))
    }

    @Test
    fun `a fix dated in the future is not claimed as today`() {
        val later = heardWhen(utc(2026, 11, 12), now)
        assertTrue(later, later.startsWith("on "))
    }

    @Test
    fun `the time is the phone's own, with no zone suffix`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Amsterdam"))
        // 13:51 UTC is 14:51 in Amsterdam on the same day; the stored instant does not move.
        assertEquals("at 14:51", heardWhen(utc(2026, 11, 10), now))
    }

    @Test
    fun `midnight is judged in the phone's zone, not in UTC`() {
        // 22:30 UTC on the 10th is 23:30 in UTC but already the 11th in Tokyo: the fix is "today"
        // for neither reader by accident — assert the day boundary follows the device.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        val fixAt2230Utc = java.time.LocalDateTime.of(2026, 11, 10, 22, 30)
            .toInstant(java.time.ZoneOffset.UTC).epochSecond
        val nowAt2330Utc = java.time.LocalDateTime.of(2026, 11, 10, 23, 0)
            .toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        assertEquals("at 07:30", heardWhen(fixAt2230Utc, nowAt2330Utc))
    }
}

/** The radar is an infinite animation, so the rule that bounds it is the rule that must hold. */
class AwaitingFirstSnapshotTest {
    private fun state(
        refreshing: Boolean = true,
        lastUpdate: Long? = null,
        flights: Int = 1,
    ) = UiState(
        ready = true,
        refreshing = refreshing,
        lastUpdate = lastUpdate,
        views = List(flights) { flightView(it) },
    )

    private fun flightView(i: Int) = FlightView(
        flight = TrackedFlight("k$i", "KL$i", "KLM$i", "KL", "KLM"),
        live = null,
        origin = null,
        dest = null,
        phase = FlightPhase.NO_DATA,
        progress = null,
        routeKm = null,
        remainingKm = null,
    )

    @Test
    fun `sweeps while the first snapshot is in the air`() {
        assertTrue(awaitingFirstSnapshot(state()))
    }

    @Test
    fun `stops once a snapshot has landed`() {
        assertFalse(awaitingFirstSnapshot(state(lastUpdate = 1_774_000_000_000L)))
    }

    @Test
    fun `stops when the request is over, refused or failed`() {
        assertFalse(awaitingFirstSnapshot(state(refreshing = false)))
    }

    @Test
    fun `stays away when there is nothing to look for`() {
        assertFalse(awaitingFirstSnapshot(state(flights = 0)))
    }
}
