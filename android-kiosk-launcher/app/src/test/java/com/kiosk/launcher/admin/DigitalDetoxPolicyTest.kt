package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitalDetoxPolicyTest {

    @Test
    fun clampMinutesEnforcesOneHourMinAndNinetyDaysMax() {
        assertEquals(60, DigitalDetoxPolicy.clampMinutes(0))
        assertEquals(60, DigitalDetoxPolicy.clampMinutes(30))
        assertEquals(60, DigitalDetoxPolicy.clampMinutes(60))
        assertEquals(1440, DigitalDetoxPolicy.clampMinutes(1440))
        assertEquals(129_600, DigitalDetoxPolicy.clampMinutes(129_600))
        assertEquals(129_600, DigitalDetoxPolicy.clampMinutes(200_000))
    }

    @Test
    fun isActiveAndRemainingMsTrackUntilTimestamp() {
        val now = 1_000_000L
        val until = DigitalDetoxPolicy.computeUntilMs(now, 60)
        assertTrue(DigitalDetoxPolicy.isActive(until, now))
        assertEquals(3_600_000L, DigitalDetoxPolicy.remainingMs(until, now))
        assertFalse(DigitalDetoxPolicy.isActive(until, until))
        assertEquals(0L, DigitalDetoxPolicy.remainingMs(until, until + 5000L))
    }

    @Test
    fun formattingProducesCompactDurationsAndRoundsPartialMinuteUpWhenActive() {
        assertEquals("1h", DigitalDetoxPolicy.formatDurationShort(60))
        assertEquals("1d 12h", DigitalDetoxPolicy.formatDurationShort(36 * 60))
        assertEquals("90d", DigitalDetoxPolicy.formatDurationShort(90 * 24 * 60))

        assertEquals("1m", DigitalDetoxPolicy.formatRemaining(15_000L))
        assertEquals("2h 5m", DigitalDetoxPolicy.formatRemaining((2 * 60 + 5) * 60_000L))
        assertEquals("3d 4h 10m", DigitalDetoxPolicy.formatRemaining(((3 * 24 + 4) * 60 + 10) * 60_000L))
        assertEquals("0m", DigitalDetoxPolicy.formatRemaining(0L))
    }
}
