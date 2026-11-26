package com.skyage.app

import com.skyage.app.data.AdsbLolClient
import com.skyage.app.data.FeedRefusal
import com.skyage.app.data.FeedResponse
import com.skyage.app.data.callsignAliases
import com.skyage.app.data.callsignKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AdsbLolClientTest {
    private class Harness {
        var now = 1_700_000_000_000L
        val requests = mutableListOf<List<String>>()
        val starts = mutableListOf<Long>()
        val pauses = mutableListOf<Long>()
        var respond: ((List<String>, Int) -> FeedResponse)? = null
        val client = AdsbLolClient(
            clock = { now },
            request = { callsigns ->
                requests.add(callsigns)
                starts.add(now)
                respond?.invoke(callsigns, requests.size) ?: success(callsigns)
            },
            pause = { millis -> pauses.add(millis); now += millis },
        )

        fun success(callsigns: List<String>, headers: Map<String, String> = emptyMap()) = FeedResponse(
            200, headers, mapOf("now" to now, "ac" to callsigns.map { callsign ->
                mapOf("hex" to "abcdef", "flight" to callsign, "lat" to 50.0, "lon" to 8.0,
                    "seen_pos" to 0, "seen" to 0, "alt_baro" to 30_000)
            }),
        )
    }

    @Test
    fun numericIcaoAliasesIncludeEveryValidLeadingZeroWidth() {
        assertEquals(setOf("AAL1", "AAL01", "AAL001", "AAL0001"), callsignAliases(listOf("aal1")).toSet())
        assertEquals(callsignAliases(listOf("AAL1")), callsignAliases(listOf(" AAL0001 ", "AAL01", "AAL1")))
        assertEquals(setOf("DLH42", "DLH042", "DLH0042"), callsignAliases(listOf("DLH42")).toSet())
        assertEquals(listOf("DLH1234"), callsignAliases(listOf("DLH1234")))
        assertEquals(setOf("AAL0", "AAL00", "AAL000", "AAL0000"), callsignAliases(listOf("AAL0000")).toSet())
    }

    @Test
    fun alphanumericAndNonIcaoCallsignsRemainExact() {
        assertEquals(listOf("DLH12A", "N123AB", "UAL12345"), callsignAliases(listOf("DLH12A", "N123AB", "UAL12345")))
        assertEquals(emptyList<String>(), callsignAliases(listOf("", "  ")))
    }

    @Test
    fun nonAsciiAndPathSyntaxCannotEnterTheUrl() {
        for (callsign in listOf("AAL1/AAL2", "AAL1?", "AAL1,AAL2", "AA L1", "AAL１２", "ÄAL1", "ß1")) {
            assertThrows(IllegalArgumentException::class.java) { callsignAliases(listOf(callsign)) }
        }
    }

    @Test
    fun noFollowedCallsignsMakesNoRequest() = runBlocking {
        val h = Harness()
        assertTrue(h.client.snapshot(emptyList()).isEmpty())
        assertTrue(h.client.snapshot(listOf("  "), force = true).isEmpty())
        assertTrue(h.requests.isEmpty())
    }

    @Test
    fun normalizedRequestScopeCachesButNewFollowedFlightsFetch() = runBlocking {
        val h = Harness()
        val first = h.client.snapshot(listOf("AAL1", "BAW2"))
        assertEquals(setOf("AAL1", "BAW2"), first.map { callsignKey(it.callsign) }.toSet())
        assertEquals(first, h.client.snapshot(listOf("baw0002", "AAL01", "AAL1")))
        assertEquals(1, h.requests.size)
        h.client.snapshot(listOf("AAL1", "BAW2", "DLH3"))
        assertEquals(2, h.requests.size)
        assertTrue(h.requests.last().contains("DLH0003"))
    }

    @Test
    fun snapshotFiltersUnexpectedProviderRowsToTheFollowedScope() = runBlocking {
        val h = Harness()
        h.respond = { _, _ -> h.success(listOf("AAL0001", "BAW2")) }
        assertEquals(listOf("AAL0001"), h.client.snapshot(listOf("AAL1")).map { it.callsign })
    }

    @Test
    fun forceBypassesCacheButStillPacesRequestsAndCacheExpiresAtOneMinute() = runBlocking {
        val h = Harness()
        h.client.snapshot(listOf("DLH441"))
        h.client.snapshot(listOf("DLH441"), force = true)
        assertEquals(listOf(1_000L), h.pauses)
        assertEquals(2, h.requests.size)
        h.now += 59_999
        h.client.snapshot(listOf("DLH441"))
        assertEquals(2, h.requests.size)
        h.now += 1
        h.client.snapshot(listOf("DLH441"))
        assertEquals(3, h.requests.size)
    }

    @Test
    fun boundedBatchesIncludeAliasesAndAreSequentiallyPaced() = runBlocking {
        val h = Harness()
        val followed = (1..14).map { "AAL$it" }
        h.client.snapshot(followed)
        assertEquals(2, h.requests.size)
        assertTrue(h.requests.all { it.size <= 50 })
        assertEquals(callsignAliases(followed).toSet(), h.requests.flatten().toSet())
        assertEquals(1_000L, h.starts[1] - h.starts[0])
        assertEquals(listOf(1_000L), h.pauses)
    }

    @Test
    fun aLaterFailedBatchPublishesNoPartialCache() = runBlocking {
        val h = Harness()
        val followed = (1..51).map { "TST${it}X" }
        h.respond = { callsigns, count -> if (count == 2) FeedResponse(503) else h.success(callsigns) }
        var failure: FeedRefusal? = null
        try {
            h.client.snapshot(followed)
        } catch (e: FeedRefusal) {
            failure = e
        }
        assertEquals("Live feed returned HTTP 503", failure?.message)
        assertEquals(2, h.requests.size)
        assertEquals(51, h.client.snapshot(followed).size)
        assertEquals(4, h.requests.size)
    }

    @Test
    fun aFailedForceRefreshDoesNotOverwriteTheLastCompleteScopeCache() = runBlocking {
        val h = Harness()
        val first = h.client.snapshot(listOf("AAL1"))
        h.respond = { _, _ -> FeedResponse(503) }
        try {
            h.client.snapshot(listOf("AAL1"), force = true)
            throw AssertionError("Expected a feed refusal")
        } catch (_: FeedRefusal) {
            // The old complete snapshot is still valid inside its cache window.
        }
        assertEquals(first, h.client.snapshot(listOf("AAL1")))
        assertEquals(2, h.requests.size)
    }

    @Test
    fun aThrottleBlocksForceAndChangedScopesUntilRetryAfterExpires() = runBlocking {
        val h = Harness()
        h.respond = { callsigns, count ->
            if (count == 1) FeedResponse(429, mapOf("Retry-After" to "120", "X-RateLimit-Remaining" to "470"))
            else h.success(callsigns)
        }
        repeat(3) { attempt ->
            try {
                h.client.snapshot(listOf(if (attempt == 2) "BAW2" else "AAL1"), force = true)
                throw AssertionError("Expected a feed refusal")
            } catch (e: FeedRefusal) {
                assertFalse(e.quotaExhausted)
            }
        }
        assertEquals(1, h.requests.size)
        assertEquals(120_000L, h.client.pollIntervalMs())
        h.now += 120_000
        assertTrue(h.client.snapshot(listOf("BAW2"), force = true).isNotEmpty())
        assertEquals(2, h.requests.size)
    }

    @Test
    fun explicitExhaustionBlocksForceUntilRelativeResetAndThenRecovers() = runBlocking {
        val h = Harness()
        h.respond = { callsigns, count ->
            if (count == 1) h.success(callsigns, mapOf(
                "X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to "7200",
            )) else h.success(callsigns)
        }
        assertTrue(h.client.snapshot(listOf("AAL1")).isNotEmpty())
        assertEquals(7_200_000L, h.client.pollIntervalMs())
        h.now += 3_600_000
        try {
            h.client.snapshot(listOf("AAL1"), force = true)
            throw AssertionError("Expected quota refusal")
        } catch (e: FeedRefusal) {
            assertTrue(e.quotaExhausted)
        }
        assertEquals(1, h.requests.size)
        assertEquals(3_600_000L, h.client.pollIntervalMs())
        h.now += 3_600_000
        h.client.snapshot(listOf("AAL1"), force = true)
        assertEquals(2, h.requests.size)
        assertEquals(60_000L, h.client.pollIntervalMs())
    }

    @Test
    fun quotaExhaustionBetweenBatchesAbortsWithoutRequestingTheNextBatch() = runBlocking {
        val h = Harness()
        h.respond = { callsigns, _ -> h.success(callsigns, mapOf("X-RateLimit-Remaining" to "0")) }
        try {
            h.client.snapshot((1..51).map { "TST${it}X" })
            throw AssertionError("Expected quota refusal")
        } catch (e: FeedRefusal) {
            assertTrue(e.quotaExhausted)
        }
        assertEquals(1, h.requests.size)
    }

    @Test
    fun malformedSnapshotsAreFailuresAndAreNeverCached() = runBlocking {
        val h = Harness()
        h.respond = { _, _ -> FeedResponse(200, root = mapOf("now" to h.now)) }
        repeat(2) {
            try {
                h.client.snapshot(listOf("AAL1"))
                throw AssertionError("Expected malformed response failure")
            } catch (e: IOException) {
                assertFalse(e is FeedRefusal)
                assertEquals("Live feed returned an invalid aircraft list.", e.message)
            }
        }
        assertEquals(2, h.requests.size)
    }

    @Test
    fun cancellationIsPropagatedAndCannotPublishACacheEntry() = runBlocking {
        val h = Harness()
        h.respond = { callsigns, count ->
            if (count == 1) throw CancellationException("cancelled") else h.success(callsigns)
        }
        try {
            h.client.snapshot(listOf("AAL1"))
            throw AssertionError("Expected cancellation")
        } catch (e: CancellationException) {
            assertEquals("cancelled", e.message)
        }
        assertTrue(h.client.snapshot(listOf("AAL1")).isNotEmpty())
        assertEquals(2, h.requests.size)
    }
}