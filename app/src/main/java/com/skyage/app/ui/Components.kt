package com.skyage.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skyage.app.data.Airport
import com.skyage.app.data.FlightPhase
import com.skyage.app.ui.theme.MarkTitle
import com.skyage.app.ui.theme.Sky

internal val CardShape = RoundedCornerShape(20.dp)

/** Content card. Glass, so it reads the same on the map, the sheet and the detail screen. */
@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.liquidGlass(CardShape).padding(16.dp)) { content() }
}

@Composable
fun PhaseBadge(view: com.skyage.app.data.FlightView) {
    val (label, color) = when (view.phase) {
        FlightPhase.AIRBORNE -> "IN AIR" to Sky.OnTime
        FlightPhase.ON_GROUND -> "ON GROUND" to Sky.Warn
        FlightPhase.NO_DATA -> com.skyage.app.data.signalLabel(view.feedStatus, view.lastSeenAt) to Sky.TertiaryLabel
        FlightPhase.POSITION_ONLY -> "POSITION ONLY" to Sky.SecondaryLabel
        FlightPhase.LANDED -> "LANDED" to Sky.Accent
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 5.dp),
        )
    }
}

/** Airport-to-airport header. Codes use the dataset's IATA where available.
 * [compact] trims it for list rows. Renders nothing when neither end is known. */
@Composable
fun RouteHeader(
    origin: Airport?,
    originCode: String?,
    dest: Airport?,
    destCode: String?,
    compact: Boolean = false,
) {
    val left = origin?.code ?: originCode
    val right = dest?.code ?: destCode
    if (left == null && right == null) return
    val style = if (compact) {
        MaterialTheme.typography.titleLarge
    } else {
        MaterialTheme.typography.displaySmall
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        left?.let { Text(it, style = style, color = Sky.Label, fontWeight = FontWeight.Medium) }
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(Sky.TileBorder)
        )
        right?.let { Text(it, style = style, color = Sky.Label, fontWeight = FontWeight.Medium) }
    }
}

/** Thin progress rail. Null renders an empty track. */
@Composable
/** The rail fills from the origin on arrival: the trip's length is read as the line draws itself. */
fun ProgressRail(fraction: Double?, modifier: Modifier = Modifier) {
    val target = (fraction ?: 0.0).coerceIn(0.0, 1.0).toFloat()
    val fill = remember { Animatable(0f) }
    LaunchedEffect(target) { fill.animateTo(target, tween(720, easing = LinearOutSlowInEasing)) }
    val f = fill.value
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color(0x33FFFFFF)),
    ) {
        if (f > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.horizontalGradient(listOf(Sky.Accent, Color(0xFF6FA8FF)))
                    )
            )
        }
    }
}

@Composable
fun StatCell(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    sub: String? = null,
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Sky.TertiaryLabel,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = Sky.Label,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (sub != null) {
            Text(
                text = sub,
                style = MaterialTheme.typography.bodyMedium,
                color = Sky.SecondaryLabel,
            )
        }
    }
}

@Composable
fun CenteredMessage(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title.uppercase(),
            style = MarkTitle,
            color = Sky.Label,
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = Sky.SecondaryLabel,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * The wordmark: the name tracked out over one hairline of accent. It is the same object on the
 * launch curtain and in the home header, so the app opens on the mark it then wears.
 *
 * [tracking], [alpha] and [ruleFraction] exist so the curtain can animate it; at rest they are the
 * values here. The rule fades at both ends, which is why it can sit against either edge.
 */
@Composable
internal fun Wordmark(
    modifier: Modifier = Modifier,
    tracking: Float = 3.2f,
    alpha: Float = 1f,
    ruleFraction: Float = 1f,
    ruleWidth: Dp = 132.dp,
    align: Alignment.Horizontal = Alignment.Start,
) {
    Column(
        modifier = modifier.semantics { contentDescription = "Skyage" },
        horizontalAlignment = align,
    ) {
        Text(
            text = "SKYAGE",
            style = MarkTitle.copy(letterSpacing = tracking.sp),
            color = Sky.Label.copy(alpha = alpha),
        )
        Box(
            Modifier
                .padding(top = 12.dp)
                .width(ruleWidth * ruleFraction)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Sky.Accent.copy(alpha = 0f),
                            Sky.Accent.copy(alpha = 0.9f * ruleFraction),
                            Sky.Accent.copy(alpha = 0f),
                        ),
                    ),
                ),
        )
    }
}

private val liveDataCredit = buildAnnotatedString {
    append("Live data: ")
    withLink(LinkAnnotation.Url("https://www.adsb.lol/")) { append("adsb.lol") }
    append(" · ")
    // The version lives in the linked licence; the visible line stays short.
    withLink(LinkAnnotation.Url("https://opendatacommons.org/licenses/odbl/1-0/")) {
        append("ODbL")
    }
}

@Composable
internal fun LiveDataAttribution(modifier: Modifier = Modifier) {
    Text(
        text = liveDataCredit,
        style = MaterialTheme.typography.labelSmall,
        color = Sky.SecondaryLabel,
        modifier = modifier,
    )
}
