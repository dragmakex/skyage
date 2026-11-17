package com.skyage.app

import com.skyage.app.ui.passport.mrz
import com.skyage.app.ui.passport.mrzCheckDigit
import com.skyage.app.ui.passport.serialFor
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The zone is only convincing if its arithmetic is real, so the check digits are tested against the
 * worked example printed in ICAO 9303 itself — `L898902C36UTO7408122F1204159ZE184226B<<<<<10` —
 * rather than against our own implementation reading its own output back.
 */
class MrzTest {

    @Test
    fun `check digits match the worked example in the standard`() {
        assertEquals(6, mrzCheckDigit("L898902C3"))
        assertEquals(2, mrzCheckDigit("740812"))
        assertEquals(9, mrzCheckDigit("120415"))
        // The composite digit seals the number, both dates and the personal field, each with its
        // own digit already appended — the one value a reader verifies the whole line against.
        assertEquals(
            0,
            mrzCheckDigit("L898902C36" + "740812" + "2" + "120415" + "9" + "ZE184226B<<<<<" + "1"),
        )
    }

    @Test
    fun `every line is exactly the 44 characters the layout allows`() {
        val zone = mrz("250314017", LocalDate.of(2025, 3, 14), LocalDate.of(2025, 11, 2))
        assertEquals(44, zone.first.length)
        assertEquals(44, zone.second.length)
        assertTrue(zone.first.startsWith("P<SKY"))
        assertTrue(zone.second.startsWith("250314017"))
    }

    @Test
    fun `the printed line verifies field by field`() {
        val zone = mrz("250314017", LocalDate.of(2025, 3, 14), LocalDate.of(2025, 11, 2))
        val line = zone.second
        // Positions are fixed by the layout: number 1-9, birth 14-19, expiry 22-27, personal 29-42.
        assertEquals(mrzCheckDigit(line.substring(0, 9)), line[9] - '0')
        assertEquals(mrzCheckDigit(line.substring(13, 19)), line[19] - '0')
        assertEquals(mrzCheckDigit(line.substring(21, 27)), line[27] - '0')
        assertEquals(mrzCheckDigit(line.substring(28, 42)), line[42] - '0')
    }

    @Test
    fun `the serial carries the day the log opened and how long it is`() {
        assertEquals("250314017", serialFor(LocalDate.of(2025, 3, 14), 17))
        // A log longer than the field can hold is cut, not allowed to push the line out of shape.
        assertEquals("250314999", serialFor(LocalDate.of(2025, 3, 14), 4_000))
    }
}
