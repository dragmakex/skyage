package com.skyage.app.ui.passport

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.data.Airport
import com.skyage.app.data.Trip
import com.skyage.app.data.VoyageStats
import com.skyage.app.data.tripDays
import com.skyage.app.ui.CardShape
import com.skyage.app.ui.theme.MarkDisplay
import com.skyage.app.ui.theme.MarkTitle
import com.skyage.app.ui.theme.Sky
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How long a figure takes to reach its new value, counted up from nothing. */
private const val ROLL_MS = 900

/** The sheen crosses the strip once per change of the page, then stops. */
private const val SHEEN_MS = 1400

/** The sheet itself arrives — there is no animation on paper in a real passport, so this is brief. */
private const val ENTER_MS = 320

/** The blacklight is switched, not swept: fast enough to feel instant, slow enough to see. */
private const val UV_MS = 420

/** 44 characters of monospace advance 0.6 em each — the width the zone is set to fill. */
private const val MRZ_EMS = 26.4f

/**
 * The Voyage log as a passport data page: the issuing state, the document's name and number, a
 * printed map behind the fields, a line of perforations, a holographic strip, the biometric glyph,
 * the airports printed along a runway, and the machine-readable zone under it.
 *
 * The sheet is opaque on purpose. Everything above and below it is liquid glass — the top bar, the
 * filter pills, the airport cards — so the page is the one thing that is paper, and the glass sits
 * around it rather than on it.
 *
 * The page moves when it changes and then holds still: figures roll to their new value, the year
 * bars grow, and one sheen crosses the strip. The blacklight is the only thing that stays lit, and
 * only while the user is holding it lit. Nothing loops, so a page nobody touches does not move, and
 * every one of these is a Compose animation, so the system's animation scale switches it off.
 */
@Composable
fun PassportPage(
    stats: VoyageStats,
    perYear: List<Pair<Int, Int>>,
    trips: List<Trip>,
    airports: List<Airport>,
    modifier: Modifier = Modifier,
) {
    // A figure starts at nothing and is counted up to its value, both the first time the page is
    // printed and every time the filter changes it. Seeding the animatable at 0 is what makes the
    // first look move: a value handed to an animate*AsState is already at its target on composition,
    // so the page simply appeared.
    val flights = remember { Animatable(0f) }
    val km = remember { Animatable(0f) }
    val airportCount = remember { Animatable(0f) }
    val countries = remember { Animatable(0f) }
    val airlines = remember { Animatable(0f) }
    val targets = listOf(
        flights to stats.flights.toFloat(),
        km to stats.km.toFloat(),
        airportCount to stats.airports.toFloat(),
        countries to stats.countries.toFloat(),
        airlines to stats.airlines.toFloat(),
    )
    // The figures run together, on a 40 ms stagger. Rolled one after another the page took 4.5 s
    // to become readable, which is four seconds of watching instead of reading.
    LaunchedEffect(stats) {
        targets.forEachIndexed { index, (figure, target) ->
            launch {
                delay(index * 40L)
                figure.animateTo(target, tween(ROLL_MS, easing = LinearOutSlowInEasing))
            }
        }
    }
    val rows = listOf(
        "Flights" to "%d".format(flights.value.roundToInt()),
        "Distance" to "%,d km".format(km.value.roundToInt()),
        "Airports" to "%d".format(airportCount.value.roundToInt()),
        "Countries" to "%d".format(countries.value.roundToInt()),
        "Airlines" to "%d".format(airlines.value.roundToInt()),
    )

    // The document number belongs to the log, not to the filter in front of it: it is derived from
    // the first day in the log and its length, so choosing a year does not mint a new document.
    val identity = remember(trips) {
        tripDays(trips)?.let { (first, last) ->
            serialFor(first, trips.size) to mrz(serialFor(first, trips.size), first, last)
        }
    }
    var lit by rememberSaveable { mutableStateOf(false) }
    val uv by animateFloatAsState(
        targetValue = if (lit) 1f else 0f,
        animationSpec = tween(UV_MS, easing = LinearOutSlowInEasing),
        label = "blacklight",
    )

    val enter = remember { Animatable(0f) }
    val sheen = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, tween(ENTER_MS))
    }
    LaunchedEffect(stats) {
        sheen.snapTo(0f)
        sheen.animateTo(1f, tween(SHEEN_MS))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 24f * density
            }
            .clip(CardShape)
            .pageFill(uv)
            .pageFrame(uv)
            .holoStripe(widthDp = 12f, insetDp = 8f, sheen = sheen.value)
            .perforations()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "SKYAGE",
                    style = MarkTitle.copy(fontSize = 11.sp, letterSpacing = 2.4.sp),
                    color = Sky.TertiaryLabel,
                )
                Text(
                    text = "VOYAGE",
                    style = MarkDisplay,
                    color = Sky.Label,
                    modifier = Modifier.padding(top = 3.dp, bottom = 2.dp),
                )
            }
            Box(Modifier.widthIn(max = 104.dp).fillMaxWidth().aspectRatio(2f)
                .clipToBounds().mapPrint(airports, uv))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BiometricGlyph()
                    Blacklight(lit) { lit = !lit }
                }
                if (identity != null) {
                    Text(
                        text = "NO. ${identity.first}",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = Sky.FinePrint,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
        }
        FieldRule()
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) FieldRule()
            PassportField(label, value)
        }
        YearBars(perYear)

        // The foot of the sheet: the airports of this log printed along the runway they land on,
        // and under them the zone a reader would scan.
        val codes = stats.visits.joinToString("  ") { it.code }
        if (codes.isNotEmpty()) {
            Text(
                text = codes,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    letterSpacing = 1.8.sp,
                ),
                color = lerp(Sky.TileBorder, Sky.Accent.copy(alpha = 0.7f), uv),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clearAndSetSemantics { },
            )
        }
        if (identity != null) {
            MrzBand(identity.second.lines, uv)
        }
    }
}

/**
 * The zone itself. Set in monospace at the size that makes 44 characters fill the sheet, and sized
 * from the width rather than from the text scale: this is print, and at a 200 % font scale it should
 * stay the size the paper is, not push the page out of shape.
 */
@Composable
private fun MrzBand(lines: List<String>, uv: Float) {
    // The zone keeps its own ink when the page is lit: a reader scans it under plain light, and the
    // blacklight is for the print behind the page's numbers, not for the line a scanner reads.
    val ink = Sky.FinePrint
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .runwayStrip(uv)
            .padding(vertical = 12.dp)
            .clearAndSetSemantics { },
    ) {
        val size = with(LocalDensity.current) { (maxWidth / MRZ_EMS).toSp() }
        Column {
            lines.forEach { line ->
                Text(
                    text = line,
                    fontSize = size,
                    style = MarkTitle,
                    letterSpacing = 0.sp,
                    color = ink,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * The blacklight: the one control printed on the page. Tapping it lights the sheet's UV ink — the
 * inner rule, the map, the airports, the zone — and tapping it again puts the light away, so the
 * page at rest stays the page at rest.
 */
@Composable
private fun Blacklight(on: Boolean, onToggle: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(if (on) Sky.Accent.copy(alpha = 0.18f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (on) Sky.Accent.copy(alpha = 0.7f) else Sky.TileBorder,
                shape = CircleShape,
            )
            .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle() })
            // Says all of it on the node that carries the switch: a second semantics block would
            // split the control into a name without an action and a nameless switch beside it.
            .clearAndSetSemantics {
                contentDescription = "Blacklight"
                role = Role.Switch
                toggleableState = ToggleableState(on)
                onClick { onToggle(); true }
            }
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        // The switch merges its children, so naming the label here gives the control its name and
        // its state on one node: anything set on the Box would land on a second, actionless one.
        Text(
            text = "UV",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
            color = if (on) Sky.Accent else Sky.SecondaryLabel,
        )
    }
}
