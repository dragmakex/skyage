package com.skyage.app

import com.skyage.app.data.pollIntervalMs
import org.junit.Assert.assertEquals
import org.junit.Test

/** Adaptive polling must also cover the actual quota window, batch cost and retry cooldown. */
class PollIntervalTest {

    @Test
    fun pollsEveryMinuteWhileTheBudgetIsHealthy() {
        assertEquals(60_000L, pollIntervalMs(400))
        assertEquals(60_000L, pollIntervalMs(150))
    }

    @Test
    fun slowsDownAsTheBudgetRunsLow() {
        assertEquals(5 * 60_000L, pollIntervalMs(149))
        assertEquals(15 * 60_000L, pollIntervalMs(39))
        assertEquals(15 * 60_000L, pollIntervalMs(0))
    }

    @Test
    fun firstLaunchWithoutHeadersUsesOneMinute() {
        assertEquals(60_000L, pollIntervalMs(null))
    }

    @Test
    fun allAdaptiveBoundariesAreInclusive() {
        assertEquals(300_000L, pollIntervalMs(40))
        assertEquals(900_000L, pollIntervalMs(1))
    }

    @Test
    fun quotaPacingSpreadsRemainingRequestsAcrossTheResetWindow() {
        assertEquals(72_000L, pollIntervalMs(200, 1_000, 14_401_000))
        assertEquals(600_000L, pollIntervalMs(100, 1_000, 60_001_000))
        assertEquals(3_000_000L, pollIntervalMs(20, 1_000, 60_001_000))
        assertEquals(72_001L, pollIntervalMs(200, 1_000, 14_401_001))
    }

    @Test
    fun eachSnapshotBatchCountsAgainstQuotaPacing() {
        assertEquals(144_000L, pollIntervalMs(200, 1_000, 14_401_000, requestsPerSnapshot = 2))
    }

    @Test
    fun cooldownCanExtendEitherAdaptiveOrQuotaPacing() {
        assertEquals(600_000L, pollIntervalMs(null, 1_000, cooldownUntilMs = 601_000))
        assertEquals(900_000L, pollIntervalMs(10, 1_000, cooldownUntilMs = 601_000))
        assertEquals(60_000L, pollIntervalMs(null, 1_000, cooldownUntilMs = 999))
    }

    @Test
    fun exhaustedQuotaWaitsForTheAdvertisedResetNotRepeatedFifteenMinuteRequests() {
        assertEquals(7_200_000L, pollIntervalMs(0, 1_000, 7_201_000))
        assertEquals(3_600_000L, pollIntervalMs(0, 3_601_000, 7_201_000))
        assertEquals(60_000L, pollIntervalMs(0, 7_201_000, 7_201_000))
        assertEquals(60_000L, pollIntervalMs(0, 7_201_001, 7_201_000))
    }

    @Test
    fun expiredResetDiscardsTheOldRemainingCountButNotACooldown() {
        assertEquals(60_000L, pollIntervalMs(1, 1_000, 999))
        assertEquals(120_000L, pollIntervalMs(0, 1_000, 999, cooldownUntilMs = 121_000))
    }
}
