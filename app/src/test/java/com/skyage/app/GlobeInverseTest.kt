package com.skyage.app

import com.skyage.app.geo.GlobeView
import com.skyage.app.geo.inverseOrtho
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plate is drawn by inverting the projection per pixel, so a pixel the user can see must map
 * back to the point the forward projection put there. If these two ever disagree the plate slides
 * against the airport dots and the routes.
 */
class GlobeInverseTest {
    private val offset = DoubleArray(2)
    private val back = DoubleArray(2)

    private fun assertRoundTrip(lon0: Double, lat0: Double, lat: Double, lon: Double) {
        val view = GlobeView(lon0, lat0)
        val depth = view.project(lat, lon, offset)
        assertTrue("($lat,$lon) should be visible from ($lon0,$lat0)", depth > 1e-9)
        assertTrue(inverseOrtho(offset[0], offset[1], lon0, lat0, back))
        assertEquals("latitude", lat, back[0], 1e-6)
        val expected = if (lon - back[1] > 180) lon - 360 else if (back[1] - lon > 180) lon + 360 else lon
        assertEquals("longitude", expected, back[1], 1e-6)
    }

    @Test
    fun `every visible point maps back to itself`() {
        val cameras = listOf(0.0 to 0.0, 10.0 to 25.0, -170.0 to -40.0, 180.0 to 85.0, 60.0 to -85.0)
        for ((lon0, lat0) in cameras) {
            for (lat in -80..80 step 20) {
                for (lon in -170..170 step 20) {
                    val view = GlobeView(lon0, lat0)
                    if (view.project(lat.toDouble(), lon.toDouble(), offset) <= 1e-9) continue
                    assertRoundTrip(lon0, lat0, lat.toDouble(), lon.toDouble())
                }
            }
        }
    }

    @Test
    fun `a pole maps back to its own latitude`() {
        // At a pole every longitude names the same point, so only the latitude is a real answer.
        val cases = listOf(Triple(0.0, 40.0, 90.0), Triple(0.0, -40.0, -90.0), Triple(30.0, 40.0, 90.0))
        for ((lon0, lat0, lat) in cases) {
            val depth = GlobeView(lon0, lat0).project(lat, lon0, offset)
            assertTrue("a pole this close to the camera is visible", depth > 0.0)
            assertTrue(inverseOrtho(offset[0], offset[1], lon0, lat0, back))
            assertEquals("latitude at the pole", lat, back[0], 1e-6)
        }
    }

    @Test
    fun `a pole seen from the equator lands on the rim`() {
        // Seen from the equator the pole is the edge of the disc: no depth, and an offset of one
        // radius. The plate has no pixel there, the limb does.
        val depth = GlobeView(0.0, 0.0).project(90.0, 0.0, offset)
        assertEquals("depth at the limb", 0.0, depth, 1e-9)
        assertEquals("offset at the limb", 1.0, Math.hypot(offset[0], offset[1]), 1e-9)
    }

    @Test
    fun `the disc centre maps to the camera's own point`() {
        assertTrue(inverseOrtho(0.0, 0.0, 143.0, -12.0, back))
        assertEquals(-12.0, back[0], 1e-9)
        assertEquals(143.0, back[1], 1e-9)
    }

    @Test
    fun `outside the disc there is nothing to sample`() {
        assertFalse(inverseOrtho(1.0, 0.0, 0.0, 0.0, back))
        assertFalse(inverseOrtho(0.8, 0.8, 0.0, 0.0, back))
        assertTrue(inverseOrtho(0.7, 0.7, 0.0, 0.0, back))
    }
}
