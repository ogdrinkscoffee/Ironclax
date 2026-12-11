package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Test

class MindfulPausePolicyTest {

    @Test
    fun cyclingSequencesThroughAllowedSeconds() {
        assertEquals(5, MindfulPausePolicy.cycleNext(0))
        assertEquals(10, MindfulPausePolicy.cycleNext(5))
        assertEquals(15, MindfulPausePolicy.cycleNext(10))
        assertEquals(0, MindfulPausePolicy.cycleNext(15))
        assertEquals(0, MindfulPausePolicy.cycleNext(99))
    }

    @Test
    fun clampingPermitsOnlyValidDurations() {
        assertEquals(0, MindfulPausePolicy.clamp(0))
        assertEquals(5, MindfulPausePolicy.clamp(5))
        assertEquals(10, MindfulPausePolicy.clamp(10))
        assertEquals(15, MindfulPausePolicy.clamp(15))
        assertEquals(0, MindfulPausePolicy.clamp(7))
        assertEquals(0, MindfulPausePolicy.clamp(-5))
        assertEquals(0, MindfulPausePolicy.clamp(30))
    }

    @Test
    fun progressAndRemainingSecondsComputeAccurately() {
        assertEquals(0, MindfulPausePolicy.remainingSeconds(0L, 0))
        assertEquals(5, MindfulPausePolicy.remainingSeconds(100L, 5))
        assertEquals(4, MindfulPausePolicy.remainingSeconds(1_001L, 5))
        assertEquals(1, MindfulPausePolicy.remainingSeconds(4_500L, 5))
        assertEquals(0, MindfulPausePolicy.remainingSeconds(5_000L, 5))

        assertEquals(0, MindfulPausePolicy.progressPercent(0L, 5))
        assertEquals(20, MindfulPausePolicy.progressPercent(1_000L, 5))
        assertEquals(50, MindfulPausePolicy.progressPercent(2_500L, 5))
        assertEquals(100, MindfulPausePolicy.progressPercent(5_000L, 5))
        assertEquals(100, MindfulPausePolicy.progressPercent(6_000L, 5))
    }
}
