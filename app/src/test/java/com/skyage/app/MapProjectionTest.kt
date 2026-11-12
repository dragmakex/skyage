package com.skyage.app

import com.skyage.app.ui.Projection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The route card warps a world plate onto its Mercator viewport. These pin the two things the plate
 * copies depend on: where a longitude lands, and how a route across the antimeridian is folded.
 */
class MapProjectionTest {

    /** One degree of longitude in pixels, read off the projection itself. */
    private fun degreePx(proj: Projection): Double =
        (proj.xRaw(1.0) - proj.xRaw(0.0)).toDouble()

    @Test
    fun longitudeIsLinearAcrossThePlate() {
        val proj = Projection.build(listOf(10.0 to 55.0), 1000f, 500f, shiftDeg = 0.0)
        val degree = degreePx(proj)
        assertEquals(degree * 90, (proj.xRaw(-90.0) - proj.xRaw(-180.0)).toDouble(), 0.5)
        assertEquals(degree * 90, (proj.xRaw(90.0) - proj.xRaw(0.0)).toDouble(), 0.5)
    }

    @Test
    fun thePlateIsOneWorldWideAndCopiesSitAWorldApart() {
        val proj = Projection.build(listOf(10.0 to 40.0), 1080f, 700f, shiftDeg = 0.0)
        val world = (proj.xRaw(180.0) - proj.xRaw(-180.0)).toDouble()
        assertTrue(world > 0.0)
        assertEquals(world, (proj.xRaw(190.0) - proj.xRaw(-170.0)).toDouble(), 0.5)
    }

    @Test
    fun aRouteAcrossTheAntimeridianIsFoldedOntoTheNextPlateCopy() {
        val route = listOf(55.0 to 170.0, 55.0 to -170.0)
        val folded = Projection.build(route, 1080f, 700f, shiftDeg = 360.0)
        // The route is drawn as a 20 degree hop, east past 180, not as a 340 degree sweep west.
        assertEquals(
            degreePx(folded) * 20,
            (folded.x(-170.0) - folded.x(170.0)).toDouble(),
            0.5,
        )
        // The plate keeps its own -180..180 order, because its copies are already a world apart.
        assertTrue(folded.xRaw(-170.0) < folded.xRaw(170.0))
    }

    @Test
    fun anOrdinaryRouteKeepsThePlateUnfolded() {
        val route = listOf(51.5 to -0.5, 40.7 to -74.0)
        val proj = Projection.build(route, 1080f, 700f, shiftDeg = 0.0)
        assertEquals(proj.xRaw(-74.0), proj.x(-74.0), 1e-6f)
        assertTrue(proj.x(-74.0) < proj.x(-0.5))
    }

    @Test
    fun latitudeStretchesAwayFromTheEquator() {
        val proj = Projection.build(listOf(0.0 to 0.0), 1080f, 700f, shiftDeg = 0.0)
        assertTrue(proj.y(60.0) < proj.y(0.0))
        assertTrue(proj.y(0.0) < proj.y(-60.0))
        // Mercator is not linear in latitude: a degree near the pole is worth more pixels.
        val equator = proj.y(0.0) - proj.y(10.0)
        val north = proj.y(60.0) - proj.y(70.0)
        assertTrue("$north should exceed $equator", north > equator)
    }

    @Test
    fun aCanvasWithNothingToShowStillProjectsFinitePixels() {
        val empty = Projection.build(emptyList(), 0f, 0f, shiftDeg = 0.0)
        assertEquals(360.0, empty.lonSpan, 1e-9)
        assertTrue(empty.x(12.0).isFinite())
        assertTrue(empty.y(12.0).isFinite())
    }
}
