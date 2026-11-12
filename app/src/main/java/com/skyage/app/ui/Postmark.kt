package com.skyage.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.data.Postmark
import com.skyage.app.ui.theme.Sky

/** A stamp lands crooked or it does not look like a stamp. */
private const val TILT = -9f

private val SIZE = 104.dp

/**
 * The Voyage page's postmark: where the log ends, printed on the paper under the entries.
 *
 * Drawn rather than photographed — a generated mark, which the imagery doctrine allows; a scan of a
 * real stamp would be someone else's ink for no gain. It is ornament on the backdrop, so its type is
 * sized in dp (a printed shape does not grow at a 200 % font scale) and TalkBack skips it: the
 * entries below already say which airports the user has been through.
 */
@Composable
fun PagePostmark(postmark: Postmark, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val codeSize = with(density) { 22.dp.toSp() }
    val dateSize = with(density) { 10.dp.toSp() }
    Box(
        modifier = modifier
            .clearAndSetSemantics {}
            .rotate(TILT)
            .size(SIZE)
            .drawBehind {
                drawCircle(Sky.StampInk, style = Stroke(width = 2.dp.toPx()))
                drawCircle(
                    color = Sky.StampInk,
                    radius = size.minDimension / 2 - 7.dp.toPx(),
                    style = Stroke(width = 1.dp.toPx()),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = postmark.code,
                color = Sky.StampInk,
                fontSize = codeSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            Text(
                text = postmark.date,
                color = Sky.StampInk,
                fontSize = dateSize,
                letterSpacing = 0.5.sp,
            )
        }
    }
}
