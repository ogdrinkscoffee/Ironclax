package com.kiosk.launcher.selfimprovement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FocusTimerStateTest {

    @Test
    fun presetCountdownTracksRemainingAndCompletion() {
        val session = ActiveFocusSession.create(
            mode = FocusModes.PRESET,
            focusMinutes = 25,
            intention = "Deep work",
            nowElapsedMs = 1_000L,
            nowWallMs = 100_000L
        )
        assertEquals(25 * 60_000L, session.remainingMs(1_000L, 100_000L))
        assertEquals(15 * 60_000L, session.remainingMs(1_000L + 10 * 60_000L, 100_000L + 10 * 60_000L))
        assertFalse(session.isFinished(1_000L + 10 * 60_000L))
        assertTrue(session.isFinished(1_000L + 25 * 60_000L))
        assertEquals(25, session.completedWholeMinutes(1_000L + 25 * 60_000L))
    }

    @Test
    fun pauseAndResumePreserveExactRemainingTime() {
        val started = ActiveFocusSession.create(
            mode = FocusModes.PRESET,
            focusMinutes = 20,
            nowElapsedMs = 10_000L,
            nowWallMs = 50_000L
        )
        val paused = started.paused(10_000L + 5 * 60_000L, 50_000L + 5 * 60_000L)
        assertFalse(paused.running)
        assertEquals(15 * 60_000L, paused.remainingMs(99_999_999L, 99_999_999L))

        val resumed = paused.resumed(2_000_000L, 3_000_000L)
        assertTrue(resumed.running)
        assertEquals(15 * 60_000L, resumed.remainingMs(2_000_000L, 3_000_000L))
        assertEquals(10 * 60_000L, resumed.remainingMs(2_000_000L + 5 * 60_000L, 3_000_000L + 5 * 60_000L))
    }

    @Test
    fun pomodoroAdvancesBetweenFocusAndBreakAndIncrementsCycle() {
        val start = ActiveFocusSession.create(
            mode = FocusModes.POMODORO,
            focusMinutes = 25,
            breakMinutes = 5,
            nowElapsedMs = 1_000L
        )
        val onBreak = start.advancePomodoroPhase(1_000L + 25 * 60_000L)
        assertEquals(FocusPhases.BREAK, onBreak.phase)
        assertEquals(1, onBreak.pomodoroCycle)
        assertEquals(5 * 60_000L, onBreak.totalMs)

        val round2 = onBreak.advancePomodoroPhase(1_000L + 30 * 60_000L)
        assertEquals(FocusPhases.FOCUS, round2.phase)
        assertEquals(2, round2.pomodoroCycle)
        assertEquals(25 * 60_000L, round2.totalMs)
    }

    @Test
    fun strictExitOnlyTriggersAfterSixtySecondsOfFocus() {
        val session = ActiveFocusSession.create(
            mode = FocusModes.PRESET,
            focusMinutes = 25,
            strictMode = true,
            nowElapsedMs = 1_000L
        )
        assertFalse(session.shouldRequireStrictExit(1_000L + 30_000L))
        assertTrue(session.shouldRequireStrictExit(1_000L + 61_000L))
    }

    @Test
    fun jsonRoundTripPreservesAllFields() {
        val original = ActiveFocusSession.create(
            mode = FocusModes.POMODORO,
            focusMinutes = 50,
            breakMinutes = 10,
            intention = "Write report",
            linkedTaskId = "task-42",
            lockApps = true,
            strictMode = true,
            ambientSound = AmbientSounds.BROWN,
            nowElapsedMs = 5_000L,
            nowWallMs = 500_000L
        )
        val restored = ActiveFocusSession.fromJson(original.toJson())
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun formatClockHandlesMinutesAndHours() {
        assertEquals("00:00", ActiveFocusSession.formatClock(0L))
        assertEquals("25:00", ActiveFocusSession.formatClock(25 * 60_000L))
        assertEquals("1:05:09", ActiveFocusSession.formatClock((3600 + 300 + 9) * 1000L))
    }
}
