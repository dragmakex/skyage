package com.skyage.app

import com.skyage.app.ui.sampleSizeFor
import org.junit.Assert.assertEquals
import org.junit.Test

/** A plate decoded bigger than the screen is a slow first frame for no visible gain. */
class PlateSampleTest {

    @Test
    fun plateSmallerThanTheRequestIsDecodedAsIs() {
        assertEquals(1, sampleSizeFor(2048, 1024, 2160, 2424))
    }

    @Test
    fun plateTwiceTheRequestIsSampledInHalf() {
        assertEquals(2, sampleSizeFor(4096, 2048, 1080, 1000))
    }

    @Test
    fun plateIsNeverSampledBelowTheRequestedSize() {
        assertEquals(1, sampleSizeFor(600, 300, 1000, 500))
    }

    @Test
    fun unknownDimensionsAreNotSampled() {
        assertEquals(1, sampleSizeFor(0, 1024, 1000, 500))
        assertEquals(1, sampleSizeFor(2048, 1024, 0, 0))
    }
}
