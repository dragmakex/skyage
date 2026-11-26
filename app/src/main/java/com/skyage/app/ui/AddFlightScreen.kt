package com.skyage.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.skyage.app.UiState
import com.skyage.app.data.Airport
import com.skyage.app.data.ParsedFlightNumber
import com.skyage.app.data.localNoon
import com.skyage.app.data.tripDateLabel
import com.skyage.app.ui.theme.Sky
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private enum class Slot { ORIGIN, DEST }

/** An airport the user picked is kept field by field; a code alone can be ambiguous. */
private val AirportSaver = listSaver<Airport?, Any?>(
    save = {
        if (it == null) emptyList()
        else listOf(it.name, it.iata, it.icao, it.city, it.country, it.lat, it.lon, it.relevance)
    },
    restore = {
        if (it.isEmpty()) null else Airport(
            name = it[0] as String,
            iata = it[1] as String?,
            icao = it[2] as String?,
            city = it[3] as String,
            country = it[4] as String,
            lat = it[5] as Double,
            lon = it[6] as Double,
            relevance = it[7] as Int,
        )
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFlightScreen(
    state: UiState,
    onBack: () -> Unit,
    onSearchAirports: (String) -> Unit,
    onResolve: (String) -> ParsedFlightNumber?,
    onSave: (ParsedFlightNumber, Airport?, Airport?, Long) -> Boolean,
    onDismissMessage: () -> Unit,
) {
    // Remembered across rotation: losing a half-typed flight to a screen turn is not acceptable.
    var numberText by rememberSaveable { mutableStateOf("") }
    var origin by rememberSaveable(stateSaver = AirportSaver) { mutableStateOf<Airport?>(null) }
    var dest by rememberSaveable(stateSaver = AirportSaver) { mutableStateOf<Airport?>(null) }
    var slot by rememberSaveable { mutableStateOf<Slot?>(null) }
    // The flight day, not the day the user happened to add it. Saved as an epoch day so rotation
    // cannot lose the chosen date. Noon keeps the date filter from straddling a midnight.
    var flightEpochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val flightDate = localNoon(flightEpochDay)

    val parsed = remember(numberText) { onResolve(numberText) }
    val scroll = rememberScrollState()
    var searchTop by remember { mutableIntStateOf(0) }
    var panelBottom by remember { mutableIntStateOf(0) }

    // The results sit below a three-field form, which the keyboard then covers: pull the search
    // block to the top as soon as it has something to show. A search with no match is one line
    // tall, and there the line itself is what has to be brought above the keyboard.
    LaunchedEffect(slot, state.airportResults, panelBottom) {
        if (slot == null) return@LaunchedEffect
        val target = if (state.airportResults.isEmpty()) panelBottom else searchTop
        scroll.animateScrollTo(target.coerceIn(0, scroll.maxValue))
    }
    val canSave = parsed != null && slot == null

    GlassScaffold(
        topBar = {
            GlassTopBar(title = "Follow a flight", onBack = onBack)
        },
    ) { padding ->
        // The keyboard covers the lower half of this screen, and the airport results live there:
        // imePadding lifts the form above it and the whole body scrolls so nothing is unreachable.
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
        ) {
            GlassTextField(
                value = numberText,
                onValueChange = {
                    numberText = it
                    // Typing a new number invalidates the picked route.
                    origin = null
                    dest = null
                    slot = null
                    onDismissMessage()
                },
                label = "Flight number",
                placeholder = "UA123",
                isError = numberText.isNotBlank() && parsed == null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (parsed != null) {
                    AirlineBadge(parsed.airlineIata, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = when {
                        numberText.isBlank() -> "Airline code and number, e.g. BA286."
                        parsed != null -> parsed.airline.name
                        else -> "No airline uses that code."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (numberText.isNotBlank() && parsed == null) Sky.Alert
                    else Sky.SecondaryLabel,
                )
            }

            Spacer(Modifier.height(16.dp))

            FlightDateField(
                date = tripDateLabel(flightDate),
                onClick = { showDatePicker = true },
            )

            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AirportSlot(
                    label = "From",
                    airport = origin,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        slot = if (slot == Slot.ORIGIN) null else Slot.ORIGIN
                        onSearchAirports("")
                    },
                )
                AirportSlot(
                    label = "To",
                    airport = dest,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        slot = if (slot == Slot.DEST) null else Slot.DEST
                        onSearchAirports("")
                    },
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "Optional",
                style = MaterialTheme.typography.labelLarge,
                color = Sky.TertiaryLabel,
            )

            if (slot != null) {
                Spacer(Modifier.height(16.dp))
                GlassTextField(
                    value = state.airportQuery,
                    onValueChange = onSearchAirports,
                    label = if (slot == Slot.ORIGIN) "Search origin airport" else "Search destination",
                    placeholder = "JFK, Heathrow, Tokyo",
                    trailingIcon = {
                        IconButton(
                            onClick = { slot = null },
                            modifier = Modifier.semantics { contentDescription = "Close" },
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Sky.SecondaryLabel)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { searchTop = it.positionInParent().y.toInt() },
                )
                state.airportResults.forEach { airport ->
                    AirportRow(airport) {
                        if (slot == Slot.ORIGIN) origin = airport else dest = airport
                        slot = null
                    }
                }
                // An empty panel with no words reads as a stuck screen, not as "no match".
                if (state.airportQuery.isNotBlank() && state.airportResults.isEmpty()) {
                    Text(
                        text = "No airport matches that.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Sky.SecondaryLabel,
                        modifier = Modifier
                            .padding(start = 6.dp, top = 12.dp)
                            .onGloballyPositioned {
                                panelBottom = it.positionInParent().y.toInt() + it.size.height
                            },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // A refused save is also answered here: the button would otherwise do nothing visible.
            state.message?.let { notice -> Banner(notice.text, Modifier.padding(bottom = 12.dp)) }

            GlassButton(
                text = "Follow flight",
                onClick = {
                    val p = parsed ?: return@GlassButton
                    if (onSave(p, origin, dest, flightDate)) onBack()
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            )
        }
    }

    if (showDatePicker) {
        // Created only while the dialog is open, so reopening it starts from the current choice.
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = epochDayToPickerMillis(flightEpochDay),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            flightEpochDay = pickerMillisToEpochDay(it)
                        }
                        showDatePicker = false
                    },
                ) { Text("Done") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState, showModeToggle = false)
        }
    }
}

/** Material's picker counts days in UTC; the chosen epoch day is the value stored in the trip. */
private fun epochDayToPickerMillis(epochDay: Long): Long =
    LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun pickerMillisToEpochDay(millis: Long): Long =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()

@Composable
private fun FlightDateField(date: String, onClick: () -> Unit) {
    SurfaceCard(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "FLIGHT DATE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Sky.TertiaryLabel,
                )
                Text(
                    text = date,
                    style = MaterialTheme.typography.titleLarge,
                    color = Sky.Label,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Icon(
                Icons.Default.CalendarMonth,
                contentDescription = null,
                tint = Sky.SecondaryLabel,
            )
        }
    }
}

@Composable
private fun AirportSlot(
    label: String,
    airport: Airport?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    SurfaceCard(modifier = modifier.clickable(onClick = onClick)) {
        Column {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Sky.TertiaryLabel,
            )
            if (airport != null) {
                Text(
                    text = airport.code,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Sky.Label,
                )
            }
            Text(
                text = airport?.city ?: "Select",
                style = if (airport == null) {
                    MaterialTheme.typography.headlineMedium
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = if (airport == null) Sky.TertiaryLabel else Sky.SecondaryLabel,
            )
        }
    }
}

@Composable
private fun AirportRow(airport: Airport, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(52.dp)) {
            Text(
                text = airport.code,
                style = MaterialTheme.typography.titleMedium,
                color = Sky.Accent,
            )
        }
        Column {
            Text(
                text = airport.name,
                style = MaterialTheme.typography.bodyLarge,
                color = Sky.Label,
            )
            Text(
                text = listOfNotNull(airport.city, airport.country).joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = Sky.SecondaryLabel,
            )
        }
    }
}
