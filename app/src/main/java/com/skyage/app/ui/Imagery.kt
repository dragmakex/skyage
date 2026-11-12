package com.skyage.app.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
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
