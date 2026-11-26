package com.skyage.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skyage.app.data.Airport
import com.skyage.app.data.arrivedAt
import com.skyage.app.data.BundledData
import com.skyage.app.data.FlightPhase
import com.skyage.app.data.FlightStore
import com.skyage.app.data.FlightView
import com.skyage.app.data.LiveState
import com.skyage.app.data.FeedStatus
import com.skyage.app.data.callsignKey
import com.skyage.app.data.Notice
import com.skyage.app.data.offRoute
import com.skyage.app.data.AdsbLolClient
import com.skyage.app.data.hasFreshPosition
import com.skyage.app.data.livePositions
import com.skyage.app.data.MAX_POSITION_AGE_SECONDS
import com.skyage.app.data.ParsedFlightNumber
import com.skyage.app.data.phaseFor
import com.skyage.app.data.TrackedFlight
import com.skyage.app.data.Trip
import com.skyage.app.data.feedNotice
import com.skyage.app.data.isConnectionFailure
import com.skyage.app.data.tripKey
import com.skyage.app.geo.crossTrackKm
import com.skyage.app.geo.distanceKm
import com.skyage.app.geo.progressAlongRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

data class UiState(
    val ready: Boolean = false,
    val views: List<FlightView> = emptyList(),
    val refreshing: Boolean = false,
    val lastUpdate: Long? = null,
    val message: Notice? = null,
    val airportQuery: String = "",
    val airportResults: List<Airport> = emptyList(),
    /** Every flight ever followed, for the voyage totals. */
    val trips: List<Trip> = emptyList(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val bundled = BundledData(app.assets)
    private val store = FlightStore(app)
    private val liveClient = AdsbLolClient()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var feedStatus = FeedStatus.CHECKING
    private var lastLive: Map<String, LiveState> = emptyMap()
    // Kept across polls: a callsign that drops out still tells us when and where it was last seen.
    private val lastKnown = mutableMapOf<String, LiveState>()
    private var tracked: List<TrackedFlight> = emptyList()
    private var trips: List<Trip> = emptyList()
    private var searchJob: Job? = null
    private var positionExpiryJob: Job? = null

    init {
        viewModelScope.launch {
            // Parsing the datasets and the saved flights is file IO: never do it on the main thread.
            val loaded = withContext(Dispatchers.IO) {
                bundled.ensureLoaded()
                store.load()
            }
            val seen = withContext(Dispatchers.IO) { store.loadSeen() }
            // The cache is read off the main thread; the map it feeds is only ever mutated here.
            lastKnown.putAll(seen.mapKeys { callsignKey(it.key) })
            tracked = loaded
            trips = withContext(Dispatchers.IO) { store.loadTrips() }
            _state.update { it.copy(ready = true, views = buildViews(), trips = trips) }
            refresh()
        }
    }

    fun refresh(force: Boolean = false) {
        if (_state.value.refreshing || tracked.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val states = try {
                    liveClient.snapshot(tracked.map { it.callsign }, force = force)
                } catch (e: Exception) {
                    // Only a connection that never opened is worth a second ask: a DNS answer
                    // cached negative during a VPN or Wi-Fi/LTE handoff clears in a second or two.
                    // A server that answered — a rate limit, a bad gateway — repeats itself, and
                    // the retry would spend another credit to hear the same refusal.
                    if (!isConnectionFailure(e)) throw e
                    delay(2_000)
                    liveClient.snapshot(tracked.map { it.callsign }, force = true)
                }
                feedStatus = FeedStatus.AVAILABLE
                lastLive = livePositions(states, System.currentTimeMillis() / 1000)
                lastKnown.putAll(lastLive)
                expireLivePositions()
                // Bounded by the followed flights, so this cannot grow without limit.
                val followed = tracked.map { callsignKey(it.callsign) }.toSet()
                val keep = lastKnown.filterKeys { it in followed }
                withContext(Dispatchers.IO) { store.saveSeen(keep) }
                _state.update {
                    it.copy(
                        refreshing = false,
                        lastUpdate = System.currentTimeMillis(),
                        message = null,
                        views = buildViews(),
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                feedStatus = FeedStatus.UNAVAILABLE
                lastLive = emptyMap()
                // The notice is the whole report: a shipping build says nothing in logcat, and a
                // user who cannot reach the feed gets the sentence instead of a stack trace.
                _state.update {
                    it.copy(
                        refreshing = false,
                        message = feedNotice(e),
                        views = buildViews(),
                    )
                }
            }
        }
    }

    private fun expireLivePositions() {
        positionExpiryJob?.cancel()
        positionExpiryJob = viewModelScope.launch {
            // Quota backoff may outlast a position. Expire its live status without spending a request.
            while (lastLive.isNotEmpty()) {
                val expiresAt = (lastLive.values.minOf { it.lastContact } + MAX_POSITION_AGE_SECONDS + 1) * 1000
                delay((expiresAt - System.currentTimeMillis()).coerceAtLeast(1))
                val nowSeconds = System.currentTimeMillis() / 1000
                lastLive = lastLive.filterValues { it.hasFreshPosition(nowSeconds) }
                _state.update { it.copy(views = buildViews()) }
            }
        }
    }

    fun pollIntervalMs(): Long = liveClient.pollIntervalMs()

    fun liveFor(flight: TrackedFlight): LiveState? =
        lastLive[callsignKey(flight.callsign)]

    fun allAirports(): List<Airport> = if (bundled.isLoaded()) bundled.allAirports() else emptyList()

    fun resolve(raw: String): ParsedFlightNumber? = bundled.parseFlightNumber(raw)

    fun searchAirports(query: String) {
        _state.update { it.copy(airportQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.update { it.copy(airportResults = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(120)
            val results = withContext(Dispatchers.Default) {
                bundled.searchAirports(query, limit = 30)
            }
            _state.update { it.copy(airportResults = results) }
        }
    }

    fun clearSearch() = _state.update { it.copy(airportQuery = "", airportResults = emptyList()) }

    fun addFlight(
        parsed: ParsedFlightNumber,
        origin: Airport?,
        dest: Airport?,
        flightDate: Long,
    ): Boolean {
        val key = listOf(parsed.callsign, origin?.code ?: "", dest?.code ?: "").joinToString("|")
        if (tracked.any { it.key == key }) {
            _state.update {
                it.copy(message = Notice("${parsed.displayNumber} is already being followed."))
            }
            return false
        }
        val flight = TrackedFlight(
            key = key,
            number = parsed.displayNumber,
            callsign = parsed.callsign,
            airlineIata = parsed.airlineIata,
            airlineName = parsed.airline.name,
            originIata = origin?.code,
            destIata = dest?.code,
            addedAt = System.currentTimeMillis(),
        )
        tracked = tracked + flight
        // Every followed flight enters the log, route or no route: the log is the list of flights
        // the user added, and an unknown airport end is stored blank instead of dropping the row.
        val trip = Trip(
            date = flightDate,
            number = flight.number,
            airlineIata = flight.airlineIata,
            originIata = origin?.code ?: "",
            destIata = dest?.code ?: "",
        )
        if (trips.none { tripKey(it) == tripKey(trip) }) {
            trips = trips + trip
            viewModelScope.launch(Dispatchers.IO) { store.saveTrips(trips) }
        }
        viewModelScope.launch(Dispatchers.IO) { store.save(tracked) }
        _state.update { it.copy(views = buildViews(), trips = trips, message = null) }
        return true
    }

    fun removeFlight(key: String) {
        tracked = tracked.filterNot { it.key == key }
        // Same rule as adding: the file write leaves the main thread, so a tap never waits on disk.
        val kept = tracked
        viewModelScope.launch(Dispatchers.IO) { store.save(kept) }
        _state.update { it.copy(views = buildViews()) }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun viewFor(key: String): FlightView? = _state.value.views.firstOrNull { it.flight.key == key }

    private fun buildViews(): List<FlightView> = tracked
        .map { f ->
            val origin = bundled.airportByCode(f.originIata)
            val dest = bundled.airportByCode(f.destIata)
            val key = callsignKey(f.callsign)
            val live = lastLive[key]?.takeIf { it.hasFreshPosition(System.currentTimeMillis() / 1000) }
            // A positionless or stale response must not erase the last genuinely observed fix.
            val known = if (live == null) lastKnown[key] else null
            val fix = live ?: known
            val routeKm = if (origin != null && dest != null) {
                distanceKm(origin.lat, origin.lon, dest.lat, dest.lon)
            } else null

            val positioned = origin != null && dest != null && fix?.lat != null && fix.lon != null
            val offRouteKm = if (positioned) {
                crossTrackKm(origin.lat, origin.lon, dest.lat, dest.lon, fix.lat, fix.lon)
            } else null

            val viaKm = if (positioned) {
                distanceKm(origin.lat, origin.lon, fix.lat, fix.lon) +
                    distanceKm(fix.lat, fix.lon, dest.lat, dest.lon)
            } else null

            // A callsign is not unique per route, so a position far from the route means the
            // aircraft we matched is probably a different flight. Report no progress instead of a
            // confident 0%.
            val progress = if (positioned && !offRoute(routeKm, offRouteKm, viaKm)) {
                progressAlongRoute(origin.lat, origin.lon, dest.lat, dest.lon, fix.lat, fix.lon)
            } else null

            // "Landed" is the same fact from two angles: an aircraft still transmitting on the
            // ground at its destination, or one that stopped transmitting there.
            val landed = arrivedAt(live ?: known, dest)
            val phase = phaseFor(live, landed)

            FlightView(
                flight = f,
                feedStatus = feedStatus,
                live = live,
                origin = origin,
                dest = dest,
                phase = phase,
                lastSeenAt = known?.lastContact,
                progress = progress,
                routeKm = routeKm,
                remainingKm = if (routeKm != null && progress != null) routeKm * (1 - progress) else null,
                offRouteKm = offRouteKm,
                viaKm = viaKm,
            )
        }
        .sortedWith(
            compareBy<FlightView> { if (it.phase == FlightPhase.AIRBORNE) 0 else 1 }
                .thenBy { it.flight.number }
        )
}
