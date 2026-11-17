package com.skyage.app.ui.passport

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.skyage.app.data.VoyageStats
import com.skyage.app.ui.CardShape
import com.skyage.app.ui.theme.Sky

/** How long a figure takes to reach its new value, counted up from nothing. */
private const val ROLL_MS = 900

/** The sheen crosses the strip once per change of the page, then stops. */
private const val SHEEN_MS = 1400

/** The sheet itself arrives — there is no animation on paper in a real passport, so this is brief. */
private const val ENTER_MS = 320

/**
 * The Voyage log as a passport data page: a printed sheet, a ruled frame, a line of perforations, a
 * holographic strip, the biometric glyph, and then one label per rule with its number flush right.
 *
 * The sheet is opaque on purpose. Everything above and below it is liquid glass — the top bar, the
 * filter pills, the airport cards — so the page is the one thing that is paper, and the glass sits
 * around it rather than on it.
 *
 * The page moves when it changes and then holds still: figures roll to their new value, the year
 * bars grow, and one sheen crosses the strip. Nothing loops, so a page nobody touches is a page
 * that does not move — and every one of these is a Compose animation, so the system's animation
 * scale switches it off by itself.
 */
@Composable
fun PassportPage(
    stats: VoyageStats,
    perYear: List<Pair<Int, Int>>,
    modifier: Modifier = Modifier,
) {
    // A figure starts at nothing and is counted up to its value, both the first time the page is
    // printed and every time the filter changes it. Seeding the animatable at 0 is what makes the
    // first look move: a value handed to an animate*AsState is already at its target on composition,
    // so the page simply appeared.
    val flights = remember { Animatable(0f) }
    val km = remember { Animatable(0f) }
    val airports = remember { Animatable(0f) }
    val countries = remember { Animatable(0f) }
    val airlines = remember { Animatable(0f) }
    val targets = listOf(
        flights to stats.flights.toFloat(),
        km to stats.km.toFloat(),
        airports to stats.airports.toFloat(),
        countries to stats.countries.toFloat(),
        airlines to stats.airlines.toFloat(),
    )
    LaunchedEffect(stats) {
        targets.forEach { (figure, target) ->
            figure.animateTo(target, tween(ROLL_MS, easing = LinearOutSlowInEasing))
        }
    }
    val rows = listOf(
        "Flights" to "%d".format(flights.value.roundToInt()),
        "Distance" to "%,d km".format(km.value.roundToInt()),
        "Airports" to "%d".format(airports.value.roundToInt()),
        "Countries" to "%d".format(countries.value.roundToInt()),
        "Airlines" to "%d".format(airlines.value.roundToInt()),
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
            .pageFill()
            .pageFrame()
            .holoStripe(widthDp = 12f, insetDp = 8f, sheen = sheen.value)
            .perforations()
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "VOYAGE",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.4.sp),
                color = Sky.SecondaryLabel,
                modifier = Modifier.weight(1f),
            )
            BiometricGlyph()
        }
        Spacer(Modifier.height(10.dp))
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) FieldRule()
            PassportField(label, value)
        }
        YearBars(perYear)
    }
}
