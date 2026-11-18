package com.skyage.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skyage.app.ui.theme.Sky
import kotlinx.coroutines.delay

/**
 * Arrival motion shared by everything that appears in a list: fade in, rise a little, once.
 *
 * [index] staggers a row behind the one above it so a screen fills in the order it is read instead
 * of appearing all at once. The stagger is capped so the tenth row is not kept waiting.
 *
 * One-shot on purpose: it fires on first composition and never again, so a page nobody touches is
 * still. Every part of it is a Compose animation, so the system's animation scale removes it.
 */
@Composable
fun Modifier.appear(index: Int = 0, rise: Dp = 14.dp, durationMs: Int = 320): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (index > 0) delay(index.coerceAtMost(8) * 45L)
        progress.animateTo(1f, tween(durationMs, easing = LinearOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * rise.toPx()
    }
}

/**
 * The wait for the first snapshot, drawn as the radar that finds aircraft rather than as a spinner:
 * a wedge sweeping a ring once every [RADAR_PERIOD_MS].
 *
 * It is an infinite animation, and that is the point — it is a progress figure for an open request,
 * and the caller removes it from composition the moment the data lands, so it cannot outlive the
 * wait. The period is the one the reference app's own radar asset uses (180 frames at 60 fps).
 */
@Composable
fun RadarSweep(modifier: Modifier = Modifier, size: Dp = 84.dp) {
    val transition = rememberInfiniteTransition(label = "radar")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(RADAR_PERIOD_MS.toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweep",
    )

    Canvas(modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val centre = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(
            color = Sky.Accent.copy(alpha = 0.16f),
            radius = radius - 1.dp.toPx(),
            center = centre,
            style = Stroke(width = 1.dp.toPx()),
        )
        drawCircle(
            color = Sky.Accent.copy(alpha = 0.10f),
            radius = (radius - 1.dp.toPx()) * 0.55f,
            center = centre,
            style = Stroke(width = 1.dp.toPx()),
        )
        drawCircle(
            color = Sky.Accent.copy(alpha = 0.08f),
            radius = 1.5.dp.toPx(),
            center = centre,
        )
        rotate(angle, pivot = centre) {
            drawArc(
                brush = Brush.sweepGradient(
                    0f to Sky.Accent.copy(alpha = 0f),
                    1f to Sky.Accent.copy(alpha = 0.42f),
                    center = centre,
                ),
                startAngle = 0f,
                sweepAngle = 48f,
                useCenter = true,
                topLeft = Offset(centre.x - radius + 1.dp.toPx(), centre.y - radius + 1.dp.toPx()),
                size = Size(
                    (radius - 1.dp.toPx()) * 2f,
                    (radius - 1.dp.toPx()) * 2f,
                ),
            )
        }
        // A leading edge, so the wedge reads as a beam rather than as a smear.
        rotate(angle, pivot = centre) {
            drawLine(
                color = Sky.Accent.copy(alpha = 0.55f),
                start = centre,
                end = Offset(centre.x + radius - 1.dp.toPx(), centre.y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

/** One revolution of the radar, matching the 3 s the reference app's radar animation runs at. */
const val RADAR_PERIOD_MS = 3_000L
