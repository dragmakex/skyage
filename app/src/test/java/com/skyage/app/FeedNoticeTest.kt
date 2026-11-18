package com.skyage.app

import com.skyage.app.data.feedNotice
import com.skyage.app.data.isConnectionFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * A failed refresh is a state, not a message: it has to read the same for a handoff and a timeout,
 * stay honest when the server itself answered, and it must be marked as an error so the sheet shows
 * the lost-feed graphic instead of treating it like a refused save.
 */
class FeedNoticeTest {

    @Test
    fun unreachableHostSendsTheUserToTheConnection() {
        val expected = "Can't reach the live feed. Check your connection."
        assertEquals(expected, feedNotice(UnknownHostException("api.example")).text)
        assertEquals(expected, feedNotice(SocketTimeoutException("timeout")).text)
        assertEquals(expected, feedNotice(ConnectException("refused")).text)
    }

    @Test
    fun aServerThatAnsweredKeepsItsOwnWords() {
        val notice = feedNotice(IllegalStateException("HTTP 429"))
        assertEquals("HTTP 429", notice.text)
        assertFalse("a rate limit is not a lost connection", notice.text.contains("connection"))
    }

    @Test
    fun aRefusedRequestIsNotWorthRetrying() {
        // The retry in refresh() asks the feed again, which spends a credit; only ask again when
        // the connection itself was the problem.
        assertTrue(isConnectionFailure(UnknownHostException("api.example")))
        assertTrue(isConnectionFailure(SocketTimeoutException("timeout")))
        assertTrue(isConnectionFailure(ConnectException("refused")))
        assertFalse(isConnectionFailure(java.io.IOException("Live feed limit reached.")))
        assertFalse(isConnectionFailure(java.io.IOException("Live feed returned HTTP 503")))
    }

    @Test
    fun aSocketThePlatformAbortedIsStillTheConnection() {
        // Seen on the emulator: a reset surface as `SocketException: Software caused connection
        // abort`, which is our sentence to write, not the platform's to print.
        val abort = java.net.SocketException("Software caused connection abort")
        assertTrue(isConnectionFailure(abort))
        assertEquals(
            "Can't reach the live feed. Check your connection.",
            feedNotice(abort).text,
        )
        assertTrue(isConnectionFailure(java.io.InterruptedIOException("timed out")))
    }

    @Test
    fun anEmptyServerMessageFallsBackToPlainWords() {
        val notice = feedNotice(IllegalStateException("  "))
        assertEquals("Live positions are unavailable right now.", notice.text)
        assertEquals("Live positions are unavailable right now.", feedNotice(RuntimeException()).text)
    }

    @Test
    fun everyFailedRefreshIsMarkedAsAnError() {
        assertTrue(feedNotice(UnknownHostException("x")).isError)
        assertTrue(feedNotice(IllegalStateException("HTTP 429")).isError)
    }
}
