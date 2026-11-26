package com.skyage.app

import com.skyage.app.data.FeedLimits
import com.skyage.app.data.FeedResponse
import com.skyage.app.data.feedNotice
import com.skyage.app.data.isConnectionFailure
import com.skyage.app.data.refusalFor
import com.skyage.app.data.retryAfterAtMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRefusalTest {
    private val now = 1_700_000_000_000L

    @Test
    fun aBurstThrottleDoesNotPretendTheDailyQuotaIsGone() {
        val refusal = refusalFor(429)!!
        assertEquals("Live feed is rate limited. Try again shortly.", refusal.message)
        assertFalse(refusal.quotaExhausted)
        assertEquals(refusal.message, feedNotice(refusal).text)
        assertFalse(isConnectionFailure(refusal))
        val limits = FeedLimits(remaining = 471).observe(FeedResponse(429), now)
        assertEquals(471, limits.remaining)
        assertEquals(now + 60_000, limits.cooldownUntilMs)
        assertFalse(limits.refusal(now)!!.quotaExhausted)
        assertNull(limits.refusal(now + 60_000))
    }

    @Test
    fun onlyAnExplicitZeroIsQuotaExhaustion() {
        val limits = FeedLimits().observe(FeedResponse(429, mapOf(
            "X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to "7200",
        )), now)
        assertEquals(now + 7_200_000, limits.resetAtMs)
        assertTrue(limits.refusal(now + 60_000)!!.quotaExhausted)
        assertEquals("Live feed limit reached. Try again later.", limits.refusal(now)!!.message)
        assertNull(limits.refusal(now + 7_200_000))
        assertNull(limits.remainingAt(now + 7_200_000))
    }

    @Test
    fun aSuccessfulResponseCanExhaustTheBudgetToo() {
        val limits = FeedLimits().observe(FeedResponse(200, mapOf(
            "x-ratelimit-remaining" to "0", "x-ratelimit-reset" to "3600",
        )), now)
        assertTrue(limits.refusal(now)!!.quotaExhausted)
        assertNull(limits.refusal(now + 3_600_000))
    }

    @Test
    fun exhaustedQuotaWithoutAResetUsesOneConservativeFifteenMinuteWindow() {
        val limits = FeedLimits().observe(FeedResponse(429, mapOf("X-RateLimit-Remaining" to "0")), now)
        assertEquals(now + 900_000, limits.resetAtMs)
        assertTrue(limits.refusal(now + 899_999)!!.quotaExhausted)
        assertNull(limits.refusal(now + 900_000))
        val recovered = limits.observe(FeedResponse(200), now + 900_000)
        assertNull(recovered.remaining)
        assertNull(recovered.resetAtMs)
        assertEquals(60_000L, recovered.interval(now + 900_000))
    }

    @Test
    fun headersAreCaseInsensitiveAndResetSecondsAreRelativeToReceipt() {
        val limits = FeedLimits().observe(FeedResponse(200, mapOf(
            "x-RaTeLiMiT-rEmAiNiNg" to " 470 ", "X-RATELIMIT-RESET" to "32407",
        )), now)
        assertEquals(470, limits.remaining)
        assertEquals(now + 32_407_000, limits.resetAtMs)
    }

    @Test
    fun absentOrInvalidHeadersPreserveKnownQuotaAndCooldown() {
        val limits = FeedLimits(100, now + 3_600_000, now + 120_000)
        assertEquals(limits, limits.observe(FeedResponse(503), now + 1_000))
        assertEquals(limits, limits.observe(FeedResponse(200, mapOf(
            "X-RateLimit-Remaining" to "-1", "X-RateLimit-Reset" to "nonsense", "Retry-After" to "bad",
        )), now + 1_000))
        assertEquals(limits, limits.observe(FeedResponse(200, mapOf(
            "X-RateLimit-Remaining" to "NaN", "X-RateLimit-Reset" to Long.MAX_VALUE.toString(),
        )), now + 1_000))
    }

    @Test
    fun retryAfterSecondsAndHttpDatesBothSetCooldown() {
        assertEquals(now + 120_000, retryAfterAtMs("120", now))
        assertEquals(now + 120_000, retryAfterAtMs("Tue, 14 Nov 2023 22:15:20 GMT", now))
        val limits = FeedLimits().observe(FeedResponse(429, mapOf(
            "Retry-After" to "Tue, 14 Nov 2023 22:15:20 GMT",
        )), now)
        assertEquals(now + 120_000, limits.cooldownUntilMs)
        assertNull(limits.remaining)
        assertNull(limits.refusal(now + 120_000))
    }

    @Test
    fun invalidRetryDatesAndOverflowingSecondsAreNotAccepted() {
        for (text in listOf(null, "", "tomorrow", "-1", Long.MAX_VALUE.toString(), "1.5")) {
            assertNull(retryAfterAtMs(text, now))
        }
        assertEquals(now, retryAfterAtMs("Tue, 14 Nov 2023 22:13:19 GMT", now))
        assertEquals(now, retryAfterAtMs("0", now))
        assertEquals(now + 60_000, FeedLimits().observe(FeedResponse(429, mapOf(
            "Retry-After" to "bad",
        )), now).cooldownUntilMs)
    }

    @Test
    fun evenZeroOrPastRetryAfterEnforcesTheMinimumRequestGap() {
        for (retry in listOf("0", "Tue, 14 Nov 2023 22:13:19 GMT")) {
            val limits = FeedLimits().observe(FeedResponse(429, mapOf("Retry-After" to retry)), now)
            assertEquals(now + 1_000, limits.cooldownUntilMs)
            assertFalse(limits.refusal(now)!!.quotaExhausted)
        }
    }

    @Test
    fun freshShorterRetryHeaderCannotShortenAnExistingCooldown() {
        val limits = FeedLimits(cooldownUntilMs = now + 600_000)
        assertEquals(now + 600_000, limits.observe(FeedResponse(429, mapOf("Retry-After" to "1")), now).cooldownUntilMs)
    }

    @Test
    fun expiredResetAndZeroResetDoNotKeepAQuotaExhausted() {
        val expired = FeedLimits(0, now - 1).observe(FeedResponse(200), now)
        assertNull(expired.remaining)
        assertNull(expired.resetAtMs)
        val immediate = FeedLimits().observe(FeedResponse(200, mapOf(
            "X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to "0",
        )), now)
        assertNull(immediate.refusal(now))
    }

    @Test
    fun anyOtherBadStatusIsTheServerNotQuotaAndSuccessIsNotARefusal() {
        val refusal = refusalFor(503)!!
        assertEquals("Live feed returned HTTP 503", refusal.message)
        assertFalse(refusal.quotaExhausted)
        assertFalse(isConnectionFailure(refusal))
        assertNull(refusalFor(200))
        assertNull(refusalFor(204))
        assertTrue(feedNotice(Exception("unrelated")).isError)
    }
}
