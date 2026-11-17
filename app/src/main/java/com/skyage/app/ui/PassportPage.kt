package com.skyage.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.data.VoyageStats
import com.skyage.app.ui.theme.Sky

/**
 * The Voyage page as a passport data page: a ruled frame, a line of perforations, the biometric
 * glyph every passport carries, and then one label per rule with its number on the right.
 *
 * Labels on the left and values flush right is what stops the numbers from being spread across the
 * card with a hand's width of nothing between them; a data page is a form, and a form is read down
 * one edge, not across two.
 */
@Composable
internal fun PassportPage(stats: VoyageStats, modifier: Modifier = Modifier) {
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
            // Opaque security paper, not glass: the page sits on the grained backdrop and a glass
            // page on a glass sheet is the one thing the design language forbids.
            .drawBehind {
                // A passport page is lighter than what it lies on. The grain backdrop sits at
                // about the same brightness as the surface fill, so the page needs its own lift
                // or it reads as a hole rather than a document.
                drawRect(Sky.Surface)
                drawRect(Sky.Label.copy(alpha = 0.045f))
                // The ruled frame printed just inside the trim, as on the reference data page.
                val inset = 8.dp.toPx()
                drawRect(
                    color = Sky.TileBorder,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(1.dp.toPx()),
                )
            }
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
            if (index > 0) Rule()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = Sky.TertiaryLabel,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = Sky.Label,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun Rule() {
    Box(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(Sky.TileBorder) })
}

/**
 * The circle-in-a-frame glyph printed on every passport's data page since 1998. Drawn, not
 * imported: an icon of a standard is not anybody's artwork.
 */
@Composable
private fun BiometricGlyph(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(18.dp)
            .clearAndSetSemantics { }
            .drawBehind {
                val stroke = 1.2.dp.toPx()
                drawRect(
                    color = Sky.SecondaryLabel,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke),
                )
                drawCircle(
                    color = Sky.SecondaryLabel,
                    radius = size.minDimension * 0.18f,
                    center = center,
                    style = Stroke(stroke),
                )
                drawCircle(
                    color = Sky.SecondaryLabel,
                    radius = size.minDimension * 0.07f,
                    center = center,
                )
            },
    )
}

/**
 * The microperforations down a passport's spine. Ornament, so it is drawn at fixed dp and skipped
 * by TalkBack — a printed shape does not grow at a 200 % font scale.
 */
@Composable
private fun Modifier.perforations(): Modifier = drawBehind {
    val radius = 0.9.dp.toPx()
    val step = 7.dp.toPx()
    val inset = 10.dp.toPx()
    var x = inset
    while (x < size.width - inset) {
        drawCircle(Sky.TileBorder, radius, Offset(x, inset * 0.55f))
        drawCircle(Sky.TileBorder, radius, Offset(x, size.height - inset * 0.55f))
        x += step
    }
}
