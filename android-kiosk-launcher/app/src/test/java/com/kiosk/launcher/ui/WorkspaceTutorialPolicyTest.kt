package com.kiosk.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceTutorialPolicyTest {

    @Test
    fun showsOnlyWhenUnseenAndNoBlockerIsActive() {
        assertTrue(
            WorkspaceTutorialPolicy.shouldShowTutorial(
                alreadySeen = false,
                lockScreenShowing = false,
                panicLocked = false,
                detoxActive = false,
                adminWindowUnlocked = false,
                installingUpdate = false,
                onboardingLaunchedThisResume = false
            )
        )
    }

    @Test
    fun suppressesWhenAlreadySeenOrBlocked() {
        val base = listOf(
            WorkspaceTutorialPolicy.shouldShowTutorial(true, false, false, false, false, false, false),
            WorkspaceTutorialPolicy.shouldShowTutorial(false, true, false, false, false, false, false),
            WorkspaceTutorialPolicy.shouldShowTutorial(false, false, true, false, false, false, false),
            WorkspaceTutorialPolicy.shouldShowTutorial(false, false, false, true, false, false, false),
            WorkspaceTutorialPolicy.shouldShowTutorial(false, false, false, false, true, false, false),
            WorkspaceTutorialPolicy.shouldShowTutorial(false, false, false, false, false, true, false),
            WorkspaceTutorialPolicy.shouldShowTutorial(false, false, false, false, false, false, true)
        )
        base.forEach { assertFalse(it) }
    }

    @Test
    fun clampProgressAndLastStepHelpersBehaveCorrectly() {
        assertEquals(0, WorkspaceTutorialPolicy.clampStep(-3))
        assertEquals(0, WorkspaceTutorialPolicy.clampStep(0))
        assertEquals(2, WorkspaceTutorialPolicy.clampStep(2))
        assertEquals(WorkspaceTutorialPolicy.TOTAL_STEPS - 1, WorkspaceTutorialPolicy.clampStep(42))
        assertEquals(0, WorkspaceTutorialPolicy.clampStep(3, total = 0))

        assertEquals(20, WorkspaceTutorialPolicy.progressPercent(0, 5))
        assertEquals(60, WorkspaceTutorialPolicy.progressPercent(2, 5))
        assertEquals(100, WorkspaceTutorialPolicy.progressPercent(4, 5))
        assertEquals(0, WorkspaceTutorialPolicy.progressPercent(0, 0))

        assertFalse(WorkspaceTutorialPolicy.isLastStep(0, 5))
        assertFalse(WorkspaceTutorialPolicy.isLastStep(3, 5))
        assertTrue(WorkspaceTutorialPolicy.isLastStep(4, 5))
        assertTrue(WorkspaceTutorialPolicy.isLastStep(99, 5))
    }

    @Test
    fun onlyCompleteExitActionMarksTutorialCompleted() {
        assertTrue(WorkspaceTutorialPolicy.shouldMarkCompleted(WorkspaceTutorialPolicy.ExitAction.COMPLETE))
        assertFalse(WorkspaceTutorialPolicy.shouldMarkCompleted(WorkspaceTutorialPolicy.ExitAction.SKIP))
        assertFalse(WorkspaceTutorialPolicy.shouldMarkCompleted(WorkspaceTutorialPolicy.ExitAction.CANCEL))
        assertFalse(WorkspaceTutorialPolicy.shouldMarkCompleted(WorkspaceTutorialPolicy.ExitAction.DISMISS))
    }
}
