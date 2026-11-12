package com.skyage.app.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Largest power of two that still leaves the plate at or above the size it is drawn at.
 * `inSampleSize` costs nothing above 1 and a decode that is bigger than the screen is pure waste.
 */
internal fun sampleSizeFor(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
    if (srcW <= 0 || srcH <= 0 || reqW <= 0 || reqH <= 0) return 1
    var sample = 1
    while (srcW / (sample * 2) >= reqW && srcH / (sample * 2) >= reqH) sample *= 2
    return sample
}

/** Decodes a bundled plate at no more than the requested size. Always call this off the main thread. */
internal fun decodePlate(
    assets: AssetManager,
    name: String,
    reqW: Int,
    reqH: Int,
): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    assets.open(name).use { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, reqW, reqH)
    }
    assets.open(name).use { BitmapFactory.decodeStream(it, null, options) }
}.getOrNull()

/**
 * A bundled plate, decoded once on an IO thread and null until it lands. A missing or unreadable
 * plate is not an error the user can act on: the map still draws, just without the imagery.
 */
@Composable
fun rememberPlate(name: String, reqWidthPx: Int, reqHeightPx: Int): ImageBitmap? {
    val assets = LocalContext.current.assets
    val plate by produceState<Bitmap?>(null, name, reqWidthPx, reqHeightPx) {
        value = withContext(Dispatchers.IO) { decodePlate(assets, name, reqWidthPx, reqHeightPx) }
    }
    return plate?.asImageBitmap()
}

/** One tile, repeated: a 1024 px page covers any screen without a second asset. */
private class RepeatedBrush(image: ImageBitmap) : ShaderBrush() {
    private val tiled = ImageShader(image, TileMode.Repeated, TileMode.Repeated)

    override fun createShader(size: Size): Shader = tiled
}

private const val PASSPORT_GRAIN = "passport_grain.jpg"

/** How much of the grain's own contrast shows through. Enough to read as paper, never as a picture. */
private const val PAPER_ALPHA = 0.06f

/**
 * The Voyage page's paper, drawn over the backdrop and under everything else. It is a surface, not
 * an illustration: the fibres are real (an ambientCG paper scan) and they never sit on a number.
 */
@Composable
fun Modifier.paperGrain(): Modifier {
    val window = LocalWindowInfo.current.containerSize
    val plate = rememberPlate(PASSPORT_GRAIN, window.width, window.height)
    val brush = remember(plate) { plate?.let { RepeatedBrush(it) } }
    return if (brush == null) this else drawBehind { drawRect(brush, alpha = PAPER_ALPHA) }
}

private const val EMPTY_MARK = "night_mark.png"

/**
 * The mark's own alpha already fades its two long edges. This scales the whole band down again so
 * the sentence below it stays the brightest thing on the sheet: at 0.45 the city lights peak around
 * luminance 110 against a glass at 30, which is a horizon, not a photograph.
 */
private const val EMPTY_MARK_ALPHA = 0.45f

private const val LOST_FEED_MARK = "night_world.png"

/** Dimmer than the empty state on purpose: a warning is something to read past, not to look at. */
private const val LOST_FEED_ALPHA = 0.35f

/** One band of a real plate, decoded on an IO thread at no more than the size it is drawn. */
@Composable
private fun MarkBand(name: String, alpha: Float, height: Dp, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.toInt()
        val heightPx = with(density) { height.toPx() }.toInt()
        val plate = rememberPlate(name, widthPx, heightPx)
        if (plate != null) {
            Image(
                bitmap = plate,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = alpha,
                modifier = Modifier.fillMaxWidth().height(height),
            )
        }
    }
}

/**
 * A quiet horizon of city lights above an empty list: the earth the app is about, at the moment
 * nothing is followed yet. It is a real NASA plate (see `docs/DATA-SOURCES.md`) and it is
 * decorative — TalkBack skips it, because the sentence under it already says everything it means.
 */
@Composable
fun EmptyMark(modifier: Modifier = Modifier, height: Dp = 120.dp) {
    MarkBand(EMPTY_MARK, EMPTY_MARK_ALPHA, height, modifier)
}

/**
 * The same plate at a wider window, for the one state where the app has nothing to report: the feed
 * went quiet. It is not a picture of a failure, it is the lit world the app can no longer hear, so
 * silence reads as lost reception rather than as a broken screen.
 */
@Composable
fun LostFeedMark(modifier: Modifier = Modifier, height: Dp = 72.dp) {
    MarkBand(LOST_FEED_MARK, LOST_FEED_ALPHA, height, modifier)
}
