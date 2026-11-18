package com.skyage.app

import com.skyage.app.data.readOr
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The followed list is the one thing the app cannot rebuild, and it is read at startup, so a file
 * that is missing or written by something else must cost the data in it and never the launch.
 *
 * The decoders themselves are not driven here: `org.json` is a stub on the JVM test classpath, so
 * a throw stands in for what a truncated or foreign `flights.json` produces — the guard is what
 * turns that throw into an empty list, and the guard is what this test pins.
 */
class StoreReadTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a file that will not parse costs what is in it and never the app`() {
        val file = File(folder.root, "flights.json").apply { writeText("[{\"key\":") }
        assertEquals(emptyList<String>(), readOr(file, emptyList<String>()) { _: String -> error("truncated") })
    }

    @Test
    fun `a path that is not a file is empty, not an exception`() {
        val dir = folder.newFolder("flights.json")
        assertEquals(emptyList<String>(), readOr(dir, emptyList<String>()) { _: String -> error("decoded a directory") })
    }

    @Test
    fun `a missing file is empty without asking a decoder`() {
        val file = File(folder.root, "trips.dat")
        val result = readOr(file, emptyList<String>()) { _: String ->
            error("decoded a file that is not there")
        }
        assertEquals(emptyList<String>(), result)
    }

    @Test
    fun `a file that parses is read`() {
        val file = File(folder.root, "trips.dat").apply { writeText("1700000000000|UA123|United|LHR|JFK") }
        assertEquals(listOf("1700000000000|UA123|United|LHR|JFK"), readOr(file, emptyList()) { listOf(it) })
    }
}
