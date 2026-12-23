package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenPoliciesTest {

    @Test
    fun `idle policy normalizes presets and cycles cleanly`() {
        assertEquals(0, LockScreenIdlePolicy.normalizeTimeoutSeconds(42))
        assertEquals(60, LockScreenIdlePolicy.normalizeTimeoutSeconds(60))
        assertEquals(30, LockScreenIdlePolicy.nextPresetSeconds(0))
        assertEquals(0, LockScreenIdlePolicy.nextPresetSeconds(900))
    }

    @Test
    fun `idle policy triggers only when enabled and elapsed threshold reached`() {
        assertFalse(LockScreenIdlePolicy.shouldAutoLock(false, 30, 1_000L, 60_000L))
        assertFalse(LockScreenIdlePolicy.shouldAutoLock(true, 0, 1_000L, 60_000L))
        assertFalse(LockScreenIdlePolicy.shouldAutoLock(true, 60, 1_000L, 59_000L))
        assertTrue(LockScreenIdlePolicy.shouldAutoLock(true, 60, 1_000L, 61_000L))
    }

    @Test
    fun `cooldown policy handles off, fixed, and escalating durations`() {
        assertEquals(0, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_OFF, 0))
        assertEquals(30, LockCooldownPolicy.computeLockoutSeconds(30, 3))
        assertEquals(15, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING, 0))
        assertEquals(30, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING, 1))
        assertEquals(60, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING, 2))
        assertEquals(120, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING, 3))
        assertEquals(240, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING, 4))
        assertEquals(240, LockCooldownPolicy.computeLockoutSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING, 9))
        assertEquals(LockCooldownPolicy.COOLDOWN_ESCALATING, LockCooldownPolicy.nextPresetSeconds(60))
        assertEquals(0, LockCooldownPolicy.nextPresetSeconds(LockCooldownPolicy.COOLDOWN_ESCALATING))
    }
}
