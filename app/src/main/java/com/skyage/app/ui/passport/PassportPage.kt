package com.skyage.app.ui.passport

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.data.VoyageStats
import com.skyage.app.ui.CardShape
import com.skyage.app.ui.theme.Sky

/**
 * The Voyage log as a passport data page: a printed sheet, a ruled frame, a line of perforations, a
 * holographic strip, the biometric glyph, and then one label per rule with its number flush right.
 *
 * The sheet is opaque on purpose. Everything above and below it is liquid glass — the top bar, the
 * filter pills, the airport cards — so the page is the one thing that is paper, and the glass sits
 * around it rather than on it.
 */
@Composable
fun PassportPage(
    stats: VoyageStats,
    perYear: List<Pair<Int, Int>>,
    modifier: Modifier = Modifier,
) {
    val rows = listOf(
        "Flights" to "%d".format(stats.flights),
        "Distance" to "%,d km".format(stats.km.toInt()),
        "Airports" to "%d".format(stats.airports),
        "Countries" to "%d".format(stats.countries),
        "Airlines" to "%d".format(stats.airlines),
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .pageFill()
            .pageFrame()
            .holoStripe(widthDp = 12f, insetDp = 8f)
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
