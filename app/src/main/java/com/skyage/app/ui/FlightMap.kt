package com.skyage.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.sp
import com.skyage.app.data.Airport
import com.skyage.app.data.LiveState
import com.skyage.app.data.offRoute
import com.skyage.app.geo.crossTrackKm
import com.skyage.app.geo.distanceKm
import com.skyage.app.geo.interpolateGreatCircle
import com.skyage.app.geo.mercatorY
import com.skyage.app.geo.progressAlongRoute
import com.skyage.app.geo.toRadians
import com.skyage.app.ui.theme.Sky
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The earth is a backdrop, not a poster: at this opacity the plate's flat sea sinks into the card's
 * own floor and the land reads as land, without competing with the route or the aircraft.
 */
private const val PLATE_ALPHA = 0.45f

/** Mercator x is linear in longitude, so the plate needs one column; y is not, hence 64 rows. */
private const val PLATE_ROWS = 64

/**
 * Self-contained route card: Web-Mercator, auto-fitted to the route, with the bundled plate warped
 * onto it for land and sea, so no tile server or API key is needed.
 */
@Composable
fun FlightMap(
    airports: List<Airport>,
    origin: Airport?,
    dest: Airport?,
    live: LiveState?,
    modifier: Modifier = Modifier,
    reveal: Float = 1f,
) {
    val dust = remember(airports) { Dust(airports.size) }
    val mesh = remember { PlateMesh(PLATE_ROWS) }
    val window = LocalWindowInfo.current.containerSize
    val plate = rememberPlate("globe_plate.jpg", window.width, window.height)

    Canvas(modifier = modifier) {
        drawRect(color = Sky.MapSea)

        val lat = live?.lat
        val lon = live?.lon
        val crossesAntimeridian =
            origin != null && dest != null && abs(origin.lon - dest.lon) > 180
        val shift = if (crossesAntimeridian) 360.0 else 0.0

        // Only treat the live position as part of this route when it is plausibly on it. A callsign
        // is not unique per route, so an off-route aircraft must not stretch the viewport.
        val onRoute = if (origin != null && dest != null && lat != null && lon != null) {
            val routeKm = distanceKm(origin.lat, origin.lon, dest.lat, dest.lon)
            val viaKm = distanceKm(origin.lat, origin.lon, lat, lon) +
                distanceKm(lat, lon, dest.lat, dest.lon)
            !offRoute(
                routeKm,
                crossTrackKm(origin.lat, origin.lon, dest.lat, dest.lon, lat, lon),
                viaKm,
            )
        } else true

        val points = ArrayList<Pair<Double, Double>>(3)
        origin?.let { points.add(it.lon to it.lat) }
        dest?.let { points.add(it.lon to it.lat) }
        if (lat != null && lon != null && onRoute) points.add(lon to lat)

        val proj = Projection.build(points, size.width, size.height, shift)

        plate?.let { drawPlate(it, proj, mesh) }
        drawGraticule(proj)
        drawAirportDust(airports, proj, dust)

        if (origin != null && dest != null) {
            drawRoute(origin, dest, proj, if (onRoute) live else null, reveal)
        }

        origin?.let { drawAirportMarker(it, proj, Sky.Label) }
        dest?.let { drawAirportMarker(it, proj, Sky.Accent) }

        if (onRoute && lat != null && lon != null && reveal > 0.001f) {
            drawAircraft(lon, lat, live.headingDeg, proj, reveal)
        }
    }
}

private fun DrawScope.drawGraticule(proj: Projection, line: Color = Color(0x14FFFFFF)) {
    val step = when {
        proj.lonSpan > 120 -> 30
        proj.lonSpan > 45 -> 15
        proj.lonSpan > 15 -> 5
        else -> 1
    }
    var lon = -180
    while (lon <= 180) {
        val x = proj.x(lon.toDouble())
        if (x > -2f && x < size.width + 2f) {
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        }
        lon += step
    }
    var lat = -80
    while (lat <= 80) {
        val y = proj.y(lat.toDouble())
        if (y > -2f && y < size.height + 2f) {
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        lat += step
    }
}

/**
 * The dot grid's reusable buffers: packed x,y pairs plus the paint. Compose dropped the raw
 * FloatArray `drawPoints` overload in 1.8, and a `List<Offset>` would allocate thousands of
 * objects on every frame, so this goes straight to the platform canvas.
 */
private class Dust(airportCount: Int) {
    val xy = FloatArray(airportCount * 6)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x734C8DFF
        strokeWidth = 2f
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
}

/**
 * Every airport in the dataset as one faint dot: one native call; the ±360° copies keep the grid
 * continuous across the antimeridian.
 */
private fun DrawScope.drawAirportDust(airports: List<Airport>, proj: Projection, dust: Dust) {
    var i = 0
    for (copy in -360..360 step 360) {
        for (a in airports) {
            dust.xy[i] = proj.x(a.lon + copy)
            dust.xy[i + 1] = proj.y(a.lat)
            i += 2
        }
    }
    drawContext.canvas.nativeCanvas.drawPoints(dust.xy, dust.paint)
}

/**
 * Warps the equirectangular plate onto the Mercator card, row by row. The mesh is one cell wide
 * because longitude is linear in both spaces; only latitude needs subdividing into rows.
 *
 * shortcut: one world plate, so a short hop's map magnifies it and goes soft; upgrade to a
 * per-viewport crop if that ever costs more than it is worth.
 */
private fun DrawScope.drawPlate(plate: ImageBitmap, proj: Projection, mesh: PlateMesh) {
    val verts = mesh.verts
    val left = proj.xRaw(-180.0)
    val right = proj.xRaw(180.0)
    var i = 0
    for (row in 0..PLATE_ROWS) {
        val y = proj.y(90.0 - 180.0 * row / PLATE_ROWS)
        verts[i++] = left
        verts[i++] = y
        verts[i++] = right
        verts[i++] = y
    }

    val canvas = drawContext.canvas.nativeCanvas
    val bitmap = plate.asAndroidBitmap()
    val world = right - left
    // A route across the antimeridian must not fall off the plate's edge, so the neighbouring
    // copies are drawn a world apart. The canvas clips whatever lands outside the card.
    val save = canvas.save()
    canvas.translate(-world, 0f)
    canvas.drawBitmapMesh(bitmap, 1, PLATE_ROWS, verts, 0, null, 0, mesh.paint)
    canvas.translate(world, 0f)
    canvas.drawBitmapMesh(bitmap, 1, PLATE_ROWS, verts, 0, null, 0, mesh.paint)
    canvas.translate(world, 0f)
    canvas.drawBitmapMesh(bitmap, 1, PLATE_ROWS, verts, 0, null, 0, mesh.paint)
    canvas.restoreToCount(save)
}

/** The plate mesh's reusable vertex buffer and paint, so a redraw allocates nothing. */
private class PlateMesh(rows: Int) {
    val verts = FloatArray((rows + 1) * 4)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
        alpha = (PLATE_ALPHA * 255).roundToInt()
    }
}

private fun DrawScope.drawRoute(
    origin: Airport,
    dest: Airport,
    proj: Projection,
    live: LiveState?,
    reveal: Float,
) {
    val samples = 96
    val pts = (0..samples).map { i ->
        val (la, lo) = interpolateGreatCircle(
            origin.lat, origin.lon, dest.lat, dest.lon, i / samples.toDouble()
        )
        Offset(proj.x(lo), proj.y(la))
    }

    fun buildPath(subset: List<Offset>): Path = Path().apply {
        subset.forEachIndexed { index, p ->
            if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
    }

    // The whole filed route ghosts in first, then the flown part is drawn along it: the card tells
    // the story of the trip in the order the aircraft flew it.
    drawPath(
        buildPath(pts),
        color = Color(0x66FFFFFF).copy(alpha = 0.4f * reveal),
        style = Stroke(
            width = 2.5f,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
        ),
    )

    val liveLat = live?.lat
    val liveLon = live?.lon
    if (liveLat != null && liveLon != null) {
        val progress = progressAlongRoute(
            origin.lat, origin.lon, dest.lat, dest.lon, liveLat, liveLon
        )
        if (progress != null && progress > 0.001 && reveal > 0.001f) {
            val upTo = (progress * samples * reveal).roundToInt().coerceIn(1, samples)
            drawPath(
                buildPath(pts.subList(0, upTo + 1)),
                color = Sky.Accent,
                style = Stroke(width = 3f, cap = StrokeCap.Round),
            )
        }
    }
}

private fun DrawScope.drawAirportMarker(airport: Airport, proj: Projection, color: Color) {
    val center = Offset(proj.x(airport.lon), proj.y(airport.lat))
    drawCircle(Color(0x33FFFFFF), radius = 9f, center = center)
    drawCircle(color, radius = 4f, center = center)

    val label = airport.iata ?: airport.icao ?: return
    val textPx = 11.sp.toPx()
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        textSize = textPx
        isFakeBoldText = true
        textAlign = android.graphics.Paint.Align.CENTER
    }
    drawContext.canvas.nativeCanvas.drawText(label, center.x, center.y - 14f, paint)
}

private fun DrawScope.drawAircraft(
    lon: Double,
    lat: Double,
    heading: Double?,
    proj: Projection,
    alpha: Float = 1f,
) {
    val center = Offset(proj.x(lon), proj.y(lat))
    drawCircle(Color(0x224C8DFF).copy(alpha = 0.13f * alpha), radius = 26f, center = center)
    drawCircle(Color(0x444C8DFF).copy(alpha = 0.27f * alpha), radius = 16f, center = center)

    rotate(degrees = (heading ?: 0.0).toFloat(), pivot = center) {
        val plane = Path().apply {
            moveTo(center.x, center.y - 11f)
            lineTo(center.x + 7.5f, center.y + 9f)
            lineTo(center.x, center.y + 4.5f)
            lineTo(center.x - 7.5f, center.y + 9f)
            close()
        }
        drawPath(plane, color = Sky.Label.copy(alpha = alpha))
    }
}

/** Fits Mercator coordinates into a canvas, preserving aspect ratio. */
internal class Projection(
    private val scale: Double,
    private val centerX: Double,
    private val centerY: Double,
    private val w: Float,
    private val h: Float,
    private val shiftDeg: Double,
) {
    val lonSpan: Double = if (scale > 0) Math.toDegrees(w / scale) else 360.0

    /** Longitudes east of the antimeridian are folded back so a route stays contiguous. */
    private fun shift(lonDeg: Double): Double =
        if (shiftDeg != 0.0 && lonDeg < 0) lonDeg + shiftDeg else lonDeg

    fun x(lonDeg: Double): Float = xRaw(shift(lonDeg))

    /**
     * Longitude to x in the plate's own -180..180 space. The antimeridian fold that keeps a route
     * contiguous must not reach the plate: its copies are already a world apart.
     */
    fun xRaw(lonDeg: Double): Float = ((toRadians(lonDeg) - centerX) * scale + w / 2).toFloat()

    fun y(latDeg: Double): Float = ((centerY - mercatorY(latDeg)) * scale + h / 2).toFloat()

    companion object {
        internal fun build(
            points: List<Pair<Double, Double>>,
            w: Float,
            h: Float,
            shiftDeg: Double,
        ): Projection {
            if (points.isEmpty() || w <= 0f || h <= 0f) {
                return Projection(
                    scale = min(w / (2 * Math.PI), h / 3.4),
                    centerX = 0.0,
                    centerY = (mercatorY(50.0) + mercatorY(-40.0)) / 2,
                    w = w,
                    h = h,
                    shiftDeg = 0.0,
                )
            }

            val xs = points.map { lon ->
                toRadians(if (shiftDeg != 0.0 && lon.first < 0) lon.first + shiftDeg else lon.first)
            }
            val ys = points.map { mercatorY(it.second) }
            var minX = xs.min()
            var maxX = xs.max()
            var minY = ys.min()
            var maxY = ys.max()

            if (maxX - minX < 0.02) { minX -= 0.01; maxX += 0.01 }
            if (maxY - minY < 0.02) { minY -= 0.01; maxY += 0.01 }

            val scale = min(w / (maxX - minX), h / (maxY - minY)) * 0.72

            return Projection(
                scale = scale,
                centerX = (minX + maxX) / 2,
                centerY = (minY + maxY) / 2,
                w = w,
                h = h,
                shiftDeg = shiftDeg,
            )
        }
    }
}
