package com.skyage.app.ui.passport

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.ui.theme.Sky

/** Long enough to see the bars arrive, short enough not to wait for them. */
private const val GROW_MS = 900

private val BAR_SHAPE = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)

/**
 * Flights per year, as bars. Three tints: the current year in the accent, the year before it in the
 * deep accent, everything older in the border blue — the reference page's primary / secondary /
 * tertiary chart inks.
 *
 * Renders nothing below two years: one bar is a number the field above already states.
 */
@Composable
fun YearBars(counts: List<Pair<Int, Int>>, modifier: Modifier = Modifier) {
    if (counts.size < 2) return
    val peak = counts.maxOf { it.second }.coerceAtLeast(1)
    // Bars rise from the rule once, left to right, and stay up.
    val grow = remember { Animatable(0f) }
    LaunchedEffect(counts) {
        grow.snapTo(0f)
        grow.animateTo(1f, tween(GROW_MS))
    }
    val stagger = 0.06f
    Column(modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text(
            text = "FLIGHTS BY YEAR",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
            color = Sky.TertiaryLabel,
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(54.dp).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            counts.forEachIndexed { index, (_, count) ->
                val fromEnd = counts.lastIndex - index
                val rise = ((grow.value - index * stagger) / (1f - stagger * counts.lastIndex))
                    .coerceIn(0f, 1f)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(bottom = 1.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(count.toFloat() / peak * rise)
                            .clip(BAR_SHAPE)
                            .background(
                                when (fromEnd) {
                                    0 -> Sky.Accent
                                    1 -> Sky.AccentDeep
                                    else -> Sky.TileBorder
                                },
                            ),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            counts.forEach { (year, _) ->
                Text(
                    text = "$year",
                    style = MaterialTheme.typography.labelSmall,
                    color = Sky.TertiaryLabel,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
