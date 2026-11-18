package com.skyage.app.ui

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.dp
import com.skyage.app.data.Airport
import com.skyage.app.data.Trip
import com.skyage.app.data.tripMonths
import com.skyage.app.data.tripYears
import com.skyage.app.data.tripsByYear
import com.skyage.app.data.tripsIn
import com.skyage.app.data.voyageStats
import com.skyage.app.ui.passport.PassportPage
import com.skyage.app.ui.theme.Sky
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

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
                        body = "Follow a flight with a departure and destination to start your log.",
                        modifier = Modifier.padding(top = 48.dp),
                    )
                }
                return@LazyColumn
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterPill("All years", year == null) { year = null } }
                    items(years) { y -> FilterPill("$y", year == y) { year = y } }
                }
            }

            if (months.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterPill("All months", selectedMonth == null) { month = null } }
                        items(months) { m ->
                            FilterPill(m.monthShort(), selectedMonth == m) { month = m }
                        }
                    }
                }
            }

            item { PassportPage(stats, perYear, trips, airports) }

            item {
                // The log only knows the day a flight was added, and it says so rather than
                // implying it knows the day the flight operated.
                Text(
                    text = "AIRPORTS ON THESE ROUTES\n" +
                        "Only flights followed with both airports are logged. Dates are when you followed them.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Sky.TertiaryLabel,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }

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

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) Sky.AccentDeep else Sky.Fill, tween(240), label = "filter fill")
    Text(
        text = label.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Sky.Label else Sky.SecondaryLabel,
        modifier = Modifier
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp)
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

private fun Int.monthShort(): String =
    Month.of(this).getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(Locale.getDefault())
