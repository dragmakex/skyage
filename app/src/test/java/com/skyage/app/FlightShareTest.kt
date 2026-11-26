package com.skyage.app

import com.skyage.app.data.Airport
import com.skyage.app.data.FeedStatus
import com.skyage.app.data.FlightPhase
import com.skyage.app.data.FlightView
import com.skyage.app.data.LiveState
import com.skyage.app.data.TrackedFlight
import com.skyage.app.ui.flightShareText
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FlightShareTest {

    private val originalLocale = Locale.getDefault()

    @Before
    fun pinLocaleToEnglish() {
        // `%,d` renders thousands with the reader's own separator; the test asserts on en-US.
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private fun airport(code: String, city: String, country: String, lat: Double, lon: Double) =
        Airport(
            name = "$city Airport",
            iata = code,
            icao = null,
            city = city,
            country = country,
            lat = lat,
            lon = lon,
            relevance = 0,
        )

    private val sfo = airport("SFO", "San Francisco", "United States", 37.6188, -122.3754)
    private val lhr = airport("LHR", "London", "United Kingdom", 51.4700, -0.4543)
    private val jfk = airport("JFK", "New York", "United States", 40.6394, -73.7793)

    private val flight = TrackedFlight(
        key = "UAL930|SFO|LHR",
        number = "UA930",
        callsign = "UAL930",
        airlineIata = "UA",
        airlineName = "United Airlines",
        originIata = "SFO",
        destIata = "LHR",
        addedAt = 0L,
    )

    private fun view(
        origin: Airport? = sfo,
        dest: Airport? = lhr,
        live: LiveState? = null,
        progress: Double? = null,
        remainingKm: Double? = null,
        airlineName: String = "United Airlines",
    ) = FlightView(
        flight = flight.copy(airlineName = airlineName),
        live = live,
        origin = origin,
        dest = dest,
        phase = FlightPhase.AIRBORNE,
        progress = progress,
        routeKm = null,
        remainingKm = remainingKm,
        feedStatus = FeedStatus.AVAILABLE,
    )

    @Test
    fun `a live flight shares route, progress and telemetry`() {
        val live = LiveState(
            icao24 = "abc123",
            callsign = "UAL930",
            originCountry = "",
            lat = 50.0,
            lon = -10.0,
            baroAltitudeM = 10668.0,
            velocityMs = 250.0,
            headingDeg = 90.0,
            verticalRateMs = 0.0,
            onGround = false,
            lastContact = 1L,
        )
        assertEquals(
            "UA930  SFO → LHR\nUnited Airlines\n64% flown · 4,119 km to go\n35,000 ft · 900 km/h",
            flightShareText(view(live = live, progress = 0.64, remainingKm = 4119.0)),
        )
    }

    @Test
    fun `a flight with no live fix shares only what is known`() {
        assertEquals(
            "UA930  SFO → LHR\nUnited Airlines",
            flightShareText(view()),
        )
    }

    @Test
    fun `a skipped route shares the number and airline alone`() {
        assertEquals(
            "UA930\nUnited Airlines",
            flightShareText(view(origin = null, dest = null)),
        )
    }

    @Test
    fun `an airline the dataset cannot resolve is left out`() {
        assertEquals(
            "UA930  SFO → LHR",
            flightShareText(view(airlineName = "")),
        )
    }

    @Test
    fun `a different route is not printed as another route`() {
        assertEquals(
            "UA930  SFO → JFK\nUnited Airlines",
            flightShareText(view(dest = jfk)),
        )
    }
}
