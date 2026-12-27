package com.kiosk.launcher.ui

/**
 * Pure gating, step-bounds, and interactive-preview helpers for the one-time
 * Android workspace tutorial. Kept framework-free for plain JUnit tests.
 */
object WorkspaceTutorialPolicy {
    const val TOTAL_STEPS = 5

    enum class Destination { HOME, GROWTH, ADMIN }

    enum class ExitAction { COMPLETE, SKIP, CANCEL, DISMISS }

    fun shouldMarkCompleted(action: ExitAction): Boolean = action == ExitAction.COMPLETE

    fun shouldShowTutorial(
        alreadySeen: Boolean,
        lockScreenShowing: Boolean,
        panicLocked: Boolean,
        detoxActive: Boolean,
        adminWindowUnlocked: Boolean,
        installingUpdate: Boolean,
        onboardingLaunchedThisResume: Boolean
    ): Boolean {
        if (alreadySeen) return false
        if (lockScreenShowing) return false
        if (panicLocked) return false
        if (detoxActive) return false
        if (adminWindowUnlocked) return false
        if (installingUpdate) return false
        if (onboardingLaunchedThisResume) return false
        return true
    }

    fun clampStep(index: Int, total: Int = TOTAL_STEPS): Int {
        if (total <= 0) return 0
        return index.coerceIn(0, total - 1)
    }

    fun progressPercent(index: Int, total: Int = TOTAL_STEPS): Int {
        if (total <= 0) return 0
        val clamped = clampStep(index, total)
        return ((clamped + 1) * 100) / total
    }

    fun isLastStep(index: Int, total: Int = TOTAL_STEPS): Boolean {
        if (total <= 0) return true
        return clampStep(index, total) == total - 1
    }
}
