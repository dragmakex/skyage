package com.skyage.app

import com.skyage.app.data.writeAtomic
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The followed list is written on every follow and un-follow, so the write itself has to be safe:
 * the file a reader finds is always one complete version, never the front half of a new one.
 */
class StoreWriteTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `the second write replaces the first`() {
        val target = File(folder.root, "flights.json")
        writeAtomic(target, "[1]")
        writeAtomic(target, "[2]")
        assertEquals("[2]", target.readText())
    }

    @Test
    fun `nothing is left beside the file it wrote`() {
        val target = File(folder.root, "flights.json")
        writeAtomic(target, "[]")
        assertEquals(listOf("flights.json"), folder.root.list()!!.toList())
    }

    @Test
    fun `a stale staged file does not survive the next write`() {
        val target = File(folder.root, "flights.json")
        File(folder.root, "flights.json.tmp").writeText("half a write")
        writeAtomic(target, "[]")
        assertEquals("[]", target.readText())
        assertEquals(listOf("flights.json"), folder.root.list()!!.toList())
    }
}
