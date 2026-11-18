package com.skyage.app

import com.skyage.app.data.feedNotice
import com.skyage.app.data.isConnectionFailure
import com.skyage.app.data.pollIntervalMs
import com.skyage.app.data.refusalFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The HTTP status of a refresh is a rule, not three lines buried in a socket call: a spent quota has
 * to read as the feed's refusal and slow the poll down, any other bad status has to leave the day's
 * budget count alone, and a good status is not a refusal at all.
 */
class FeedRefusalTest {

    @Test
    fun aSpentQuotaNamesItselfAndStopsAskingSoOften() {
        val refusal = refusalFor(429)
        assertEquals("Live feed limit reached. Try again later.", refusal?.message)
        // Not every 429 carries X-Rate-Limit-Remaining, so the budget is assumed gone: the poll
        // backs off to its slow heartbeat instead of spending the next credit on the same refusal.
        assertEquals(0, refusal?.creditsLeft)
        assertEquals(15 * 60_000L, pollIntervalMs(refusal?.creditsLeft))
        assertEquals("Live feed limit reached. Try again later.", feedNotice(refusal!!).text)
        assertFalse("a refusal is not a lost connection", isConnectionFailure(refusal))
    }

    @Test
    fun anyOtherBadStatusIsTheServersAndKeepsTheBudgetCount() {
        val refusal = refusalFor(503)
        assertEquals("Live feed returned HTTP 503", refusal?.message)
        // The server failed, the budget did not: the header's own count still decides the interval.
        assertNull(refusal?.creditsLeft)
        assertFalse(isConnectionFailure(refusal!!))
    }

    @Test
    fun aStatusTheFeedAnsweredWithIsNotARefusal() {
        assertNull(refusalFor(200))
        assertNull(refusalFor(204))
        assertTrue(feedNotice(Exception("unrelated")).isError)
    }
}
