package com.skyage.app.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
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
