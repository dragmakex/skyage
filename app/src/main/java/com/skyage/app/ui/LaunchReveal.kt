package com.skyage.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.ui.theme.Sky
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * True once per process, so a rotation or a return from the background does not replay the launch:
 * the reveal is the app starting, not the screen turning.
 */
private var launchedThisProcess = false

/**
 * The app opening: the wordmark settles out of a bloom of light on the night sky, a rule draws itself
 * under it, and the veil lifts off the globe underneath.
 *
 * It is an overlay, not a gate: the content is composed and its effects are running from the first
 * frame, so the snapshot is being fetched while the wordmark is still moving, and the whole thing is
 * over in about a second.
 */
@Composable
fun LaunchReveal(content: @Composable () -> Unit) {
    val play = remember {
        val first = !launchedThisProcess
        launchedThisProcess = true
        first
    }
    // State, not a plain var: the curtain has to leave the tree when it is done, or it sits on top
    // of the app forever at alpha zero.
    var showing by remember { mutableStateOf(play) }
    Box(Modifier.fillMaxSize()) {
        content()
        if (showing) LaunchCurtain(onDone = { showing = false })
    }
}

@Composable
private fun LaunchCurtain(onDone: () -> Unit) {
    val bloom = remember { Animatable(0f) }
    val mark = remember { Animatable(0f) }
    val tracking = remember { Animatable(16f) }
    val rule = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch { bloom.animateTo(1f, tween(520, easing = LinearOutSlowInEasing)) }
        launch {
            mark.animateTo(1f, tween(420, delayMillis = 170))
            tracking.animateTo(3.2f, tween(760, delayMillis = 170, easing = LinearOutSlowInEasing))
        }
        launch { rule.animateTo(1f, tween(420, delayMillis = 430)) }
        delay(880)
        veil.animateTo(0f, tween(300))
        onDone()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = veil.value }
            .background(Sky.Night)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        // A pool of aurora behind the wordmark: two soft blues, no third colour.
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * (0.25f + 0.55f * bloom.value)
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Sky.AuroraTop.copy(alpha = 0.30f * bloom.value),
                    0.45f to Sky.AuroraBlue.copy(alpha = 0.22f * bloom.value),
                    1f to Sky.Night.copy(alpha = 0f),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "SKYAGE",
                style = MaterialTheme.typography.titleLarge.copy(
                    letterSpacing = tracking.value.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = Sky.Label.copy(alpha = mark.value),
            )
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .width(132.dp * rule.value)
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Sky.Accent.copy(alpha = 0f),
                                Sky.Accent.copy(alpha = 0.9f * rule.value),
                                Sky.Accent.copy(alpha = 0f),
                            )
                        )
                    ),
            )
        }
    }
}
