package com.skyage.app.ui

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas

/**
 * Samples the plate for every pixel of the disc, rather than warping a mesh over it.
 *
 * A forward mesh has to put the far hemisphere somewhere, and the only place it can go is on top of
 * the near side, as bands of far-side texture stretched across the disc. Wherever those bands pile
 * up the plate is drawn again and again in the same pixel and its alpha accumulates to opaque white.
 * Inverting per pixel cannot produce that: a pixel outside the limb is simply not part of the disc.
 *
 * The same maths lives in `geo/Globe.kt` as [com.skyage.app.geo.inverseOrtho], where it has a test;
 * this copy is what actually runs.
 */
private const val ORTHO_AGSL = """
uniform float2 uCentre;
uniform float uRadius;
uniform float uAlpha;
uniform float uLon0;
uniform float uLat0;
uniform float2 uPlateSize;
uniform shader uPlate;

half4 main(float2 fragCoord) {
    float2 d = (fragCoord - uCentre) / uRadius;
    float nx = d.x;
    float ny = -d.y;                       // screen y grows down, north grows up
    float z2 = 1.0 - nx * nx - ny * ny;
    if (z2 <= 0.0) { return half4(0.0, 0.0, 0.0, 0.0); }
    float z = sqrt(z2);
    float sinLat0 = sin(uLat0);
    float cosLat0 = cos(uLat0);
    float sinLat = clamp(ny * cosLat0 + z * sinLat0, -1.0, 1.0);
    float lat = asin(sinLat);
    float lon = uLon0 + atan(nx, z * cosLat0 - ny * sinLat0);
    float u = fract((lon + 3.1415926536) / 6.2831853072);
    float v = 0.5 - lat / 3.1415926536;
    float2 p = clamp(float2(u, v) * uPlateSize, float2(0.5), uPlateSize - float2(0.5));
    return uPlate.eval(p) * uAlpha;
}
"""

/** One RuntimeShader and one Paint for the life of the screen; only the uniforms change per frame. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PlateShader(plate: ImageBitmap, private val alpha: Float) {
    private val runtime = RuntimeShader(ORTHO_AGSL).apply {
        setInputShader(
            "uPlate",
            BitmapShader(
                plate.asAndroidBitmap(),
                Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP,
            ),
        )
        setFloatUniform("uPlateSize", plate.width.toFloat(), plate.height.toFloat())
        setFloatUniform("uAlpha", alpha)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = runtime }

    fun draw(scope: DrawScope, centre: Offset, radius: Float, lonDeg: Double, latDeg: Double) {
        runtime.setFloatUniform("uCentre", centre.x, centre.y)
        runtime.setFloatUniform("uRadius", radius)
        runtime.setFloatUniform("uLon0", Math.toRadians(lonDeg).toFloat())
        runtime.setFloatUniform("uLat0", Math.toRadians(latDeg).toFloat())
        scope.drawContext.canvas.nativeCanvas.drawCircle(centre.x, centre.y, radius, paint)
    }
}
