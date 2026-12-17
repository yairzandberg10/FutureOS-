package com.future.futureui.lockscreen.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {
    private val sec = 1_000L
    private val min = 60 * sec
    private val hour = 60 * min

    @Test
    fun fiveFreeAttempts() {
        for (n in 0..4) {
            assertEquals(0L, LockoutPolicy.delayMs(n, escalate = true))
            assertEquals(0L, LockoutPolicy.delayMs(n, escalate = false))
        }
    }

    @Test
    fun soldPhoneEscalatesPastFifteenMinutes() {
        val expected = listOf(30 * sec, 1 * min, 5 * min, 15 * min, 1 * hour, 4 * hour, 8 * hour, 24 * hour, 24 * hour, 24 * hour)
        expected.forEachIndexed { i, ms -> assertEquals("failure ${i + 5}", ms, LockoutPolicy.delayMs(i + 5, escalate = true)) }
        assertEquals(24 * hour, LockoutPolicy.delayMs(10_000, escalate = true))
        assertEquals(24 * hour, LockoutPolicy.maxDelayMs(escalate = true))
    }

    @Test
    fun devPhoneKeepsTheOldSchedule() {
        val expected = listOf(30 * sec, 1 * min, 2 * min, 4 * min, 8 * min, 15 * min, 15 * min)
        expected.forEachIndexed { i, ms -> assertEquals("failure ${i + 5}", ms, LockoutPolicy.delayMs(i + 5, escalate = false)) }
        assertEquals(15 * min, LockoutPolicy.maxDelayMs(escalate = false))
    }

    @Test
    fun wallClockMovedBackCannotExtendPastTheCap() {
        // the deadline is a year away on the wall clock (clock moved back): capped
        assertEquals(24 * hour, LockoutPolicy.remainingMs(365 * 24 * hour, 0L, 0L, 0L, 24 * hour))
    }

    @Test
    fun wallClockMovedForwardCannotShortenWithinTheSameBoot() {
        // wall clock says it is over, elapsedRealtime says 10 minutes are left
        assertEquals(10 * min, LockoutPolicy.remainingMs(untilWall = 1_000L, nowWall = 5 * hour, untilElapsed = 20 * min, nowElapsed = 10 * min, maxMs = hour))
    }

    @Test
    fun afterRebootTheWallClockCounts() {
        // elapsedRealtime restarted from 0 and the stored elapsed deadline is meaningless-small
        assertEquals(3 * min, LockoutPolicy.remainingMs(untilWall = 13 * min, nowWall = 10 * min, untilElapsed = 0L, nowElapsed = 5 * sec, maxMs = hour))
        assertEquals(0L, LockoutPolicy.remainingMs(untilWall = 0L, nowWall = 10 * min, untilElapsed = 0L, nowElapsed = 5 * sec, maxMs = hour))
    }

    @Test
    fun countdownText() {
        assertEquals("00:30", LockoutPolicy.clock(30))
        assertEquals("15:00", LockoutPolicy.clock(900))
        assertEquals("1:00:00", LockoutPolicy.clock(3600))
        assertEquals("23:59:59", LockoutPolicy.clock(86_399))
        assertEquals("00:00", LockoutPolicy.clock(-5))
    }

    @Test
    fun hebrewWords() {
        assertEquals("שנייה", LockoutPolicy.words(1))
        assertEquals("שתי שניות", LockoutPolicy.words(2))
        assertEquals("30 שניות", LockoutPolicy.words(30))
        assertEquals("דקה", LockoutPolicy.words(60))
        assertEquals("5 דקות", LockoutPolicy.words(300))
        assertEquals("שעה", LockoutPolicy.words(3600))
        assertEquals("שעתיים", LockoutPolicy.words(7200))
        assertEquals("4 שעות", LockoutPolicy.words(4 * 3600))
    }
}
