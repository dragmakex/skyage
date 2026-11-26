package com.skyage.app.ui

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.skyage.app.data.Airport
import com.skyage.app.data.Trip
import com.skyage.app.data.tripDateLabel
import com.skyage.app.data.tripMonths
import com.skyage.app.data.tripRouteLabel
import com.skyage.app.data.tripYears
import com.skyage.app.data.tripsByYear
import com.skyage.app.data.tripsIn
import com.skyage.app.data.tripsNewestFirst
import com.skyage.app.data.voyageStats
import com.skyage.app.geo.distanceKm
import com.skyage.app.ui.passport.PassportPage
import com.skyage.app.ui.theme.Sky
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Keeps a nullable Int filter across a rotation; the default saver cannot hold null. */
private val NullableIntSaver = Saver<Int?, Int>(save = { it ?: -1 }, restore = { if (it < 0) null else it })

/**
 * Where the user has been: every followed flight, counted by airport and country, filtered by the
 * year and month it was logged.
 */
@Composable
fun VoyageScreen(
    trips: List<Trip>,
    airports: List<Airport>,
    onBack: () -> Unit,
) {
    // rememberSaveable: turning the phone should not throw the filter away.
    var year by rememberSaveable(stateSaver = NullableIntSaver) { mutableStateOf<Int?>(null) }
    var month by rememberSaveable(stateSaver = NullableIntSaver) { mutableStateOf<Int?>(null) }

    val byCode = remember(airports) { airports.associateBy { it.code } }
    val years = remember(trips) { tripYears(trips) }
    val months = remember(trips, year) { tripMonths(trips, year) }
    // A month can disappear from the list when the year changes; drop the filter rather than show
    // an empty screen for a month that no longer has anything in it.
    val selectedMonth = month?.takeIf { it in months }

    val shown = remember(trips, year, selectedMonth) { tripsIn(trips, year, selectedMonth) }
    val stats = remember(shown, byCode) { voyageStats(shown) { byCode[it] } }
    val perYear = remember(shown) { tripsByYear(shown) }
    val log = remember(shown) { tripsNewestFirst(shown) }
    GlassScaffold(
        backdrop = Modifier.paperGrain(),
        // The page prints its own name; a second one in the bar would be the same word twice.
        topBar = { GlassTopBar(title = null, onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (trips.isEmpty()) {
                item {
                    CenteredMessage(
                        title = "Nothing logged yet",
                        body = "Follow a flight to start your log.",
                        modifier = Modifier.padding(top = 48.dp),
                    )
                }
                return@LazyColumn
            }

            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    item { FilterPill("All years", year == null) { year = null } }
                    items(years) { y -> FilterPill("$y", year == y) { year = y } }
                }
            }

            if (months.size > 1) {
                item {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        item { FilterPill("All months", selectedMonth == null) { month = null } }
                        items(months) { m ->
                            FilterPill(m.monthShort(), selectedMonth == m) { month = m }
                        }
                    }
                }
            }

            item { PassportPage(stats, perYear, trips, airports) }

            item { SectionHeading(title = "✈️ Flight log") }

            itemsIndexed(
                log,
                key = { _, trip -> "${trip.date}|${trip.number}|${trip.originIata}|${trip.destIata}" },
            ) { index, trip ->
                FlightLogRow(trip = trip, airports = byCode, index = index)
            }

            item { SectionHeading(title = "🏢 Airports") }

            itemsIndexed(stats.visits, key = { _, visit -> visit.code }) { index, visit ->
                SurfaceCard(modifier = Modifier.fillMaxWidth().appear(index)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AirlineBadge(iata = visit.code, size = 34.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                text = listOfNotNull(
                                    visit.city.takeIf { it.isNotBlank() },
                                    visit.country.takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.titleMedium,
                                color = Sky.Label,
                            )
                            Text(
                                text = if (visit.visits == 1) "On 1 logged flight" else "On ${visit.visits} logged flights",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Sky.SecondaryLabel,
                            )
                        }
                    }
                }
            }

        }
    }
}

/**
 * A section reads as a new group before its rows start: a hairline and a named title. The
 * reference app groups its flight list the same way; the type and rule here are ours.
 */
@Composable
private fun SectionHeading(title: String) {
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Sky.TileBorder))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = Sky.Label,
            modifier = Modifier.padding(start = 4.dp, top = 12.dp),
        )
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) Sky.AccentDeep else Sky.Fill, tween(240), label = "filter fill")
    Box(
        modifier = Modifier
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .height(48.dp)
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Sky.Label else Sky.SecondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

/** One row of the flight log: the airline, the number, the route, the flight day, its length. */
@Composable
private fun FlightLogRow(trip: Trip, airports: Map<String, Airport>, index: Int) {
    val origin = airports[trip.originIata]
    val dest = airports[trip.destIata]
    val places = listOfNotNull(
        origin?.city?.takeIf { it.isNotBlank() },
        dest?.city?.takeIf { it.isNotBlank() },
    ).distinct().joinToString(" · ")
    val km = if (origin != null && dest != null) {
        distanceKm(origin.lat, origin.lon, dest.lat, dest.lon).takeIf { it > 0.0 }
    } else {
        null
    }
    val detail = listOfNotNull(
        places.takeIf { it.isNotEmpty() },
        km?.let { "%,d km".format(it.roundToInt()) },
    ).joinToString(" · ")

    SurfaceCard(modifier = Modifier.fillMaxWidth().appear(index)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AirlineBadge(iata = trip.airlineIata, size = 38.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = trip.number,
                        style = MaterialTheme.typography.titleMedium,
                        color = Sky.Label,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = tripDateLabel(trip.date),
                        style = MaterialTheme.typography.labelSmall,
                        color = Sky.TertiaryLabel,
                    )
                }
                Text(
                    text = tripRouteLabel(trip),
                    style = MaterialTheme.typography.titleLarge,
                    color = Sky.Label,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Sky.SecondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

private fun Int.monthShort(): String =
    Month.of(this).getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(Locale.getDefault())
