package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldToRemovePolicyTest {

    @Test
    fun holdDurationIsTenSecondsAndCountdownRoundsUp() {
        assertEquals(10_000L, HoldToRemovePolicy.HOLD_DURATION_MS)
        assertEquals(10, HoldToRemovePolicy.remainingSeconds(0L))
        assertEquals(10, HoldToRemovePolicy.remainingSeconds(1L))
        assertEquals(9, HoldToRemovePolicy.remainingSeconds(1_000L))
        assertEquals(1, HoldToRemovePolicy.remainingSeconds(9_001L))
        assertEquals(0, HoldToRemovePolicy.remainingSeconds(10_000L))
        assertEquals(0, HoldToRemovePolicy.remainingSeconds(12_000L))
    }

    @Test
    fun progressPercentClampsWithinZeroAndHundred() {
        assertEquals(0, HoldToRemovePolicy.progressPercent(-500L))
        assertEquals(0, HoldToRemovePolicy.progressPercent(0L))
        assertEquals(50, HoldToRemovePolicy.progressPercent(5_000L))
        assertEquals(100, HoldToRemovePolicy.progressPercent(10_000L))
        assertEquals(100, HoldToRemovePolicy.progressPercent(15_000L))
    }

    @Test
    fun movementWithinDriftThresholdDoesNotCancel() {
        assertFalse(HoldToRemovePolicy.shouldCancelForMovement(10f, 10f, 30f))
        assertFalse(HoldToRemovePolicy.shouldCancelForMovement(24f, 0f, 24f))
        assertTrue(HoldToRemovePolicy.shouldCancelForMovement(25f, 0f, 24f))
        assertTrue(HoldToRemovePolicy.shouldCancelForMovement(20f, 20f, 24f))
    }

    @Test
    fun revealAndCompletionRespectEnabledFlag() {
        assertFalse(HoldToRemovePolicy.shouldRevealCountdown(enabled = false, elapsedMs = 2_000L))
        assertFalse(HoldToRemovePolicy.shouldRevealCountdown(enabled = true, elapsedMs = 999L))
        assertTrue(HoldToRemovePolicy.shouldRevealCountdown(enabled = true, elapsedMs = 1_000L))

        assertFalse(HoldToRemovePolicy.isHoldComplete(enabled = false, elapsedMs = 10_000L))
        assertFalse(HoldToRemovePolicy.isHoldComplete(enabled = true, elapsedMs = 9_999L))
        assertTrue(HoldToRemovePolicy.isHoldComplete(enabled = true, elapsedMs = 10_000L))
    }
}
