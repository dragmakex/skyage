package com.skyage.app.ui.passport

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateIntAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.data.VoyageStats
import com.skyage.app.ui.CardShape
import com.skyage.app.ui.theme.Sky

/** How long a figure takes to roll to its new value. Fast enough to read, slow enough to notice. */
private const val ROLL_MS = 620

/** The sheen crosses the strip once per change of the page, then stops. */
private const val SHEEN_MS = 900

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
    val flights by animateIntAsState(stats.flights, tween(ROLL_MS), label = "flights")
    val km by animateIntAsState(stats.km.toInt(), tween(ROLL_MS), label = "km")
    val airports by animateIntAsState(stats.airports, tween(ROLL_MS), label = "airports")
    val countries by animateIntAsState(stats.countries, tween(ROLL_MS), label = "countries")
    val airlines by animateIntAsState(stats.airlines, tween(ROLL_MS), label = "airlines")

    val rows = listOf(
        "Flights" to "%d".format(flights),
        "Distance" to "%,d km".format(km),
        "Airports" to "%d".format(airports),
        "Countries" to "%d".format(countries),
        "Airlines" to "%d".format(airlines),
    )

    val sheen = remember { Animatable(0f) }
    LaunchedEffect(stats) {
        sheen.snapTo(0f)
        sheen.animateTo(1f, tween(SHEEN_MS))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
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
