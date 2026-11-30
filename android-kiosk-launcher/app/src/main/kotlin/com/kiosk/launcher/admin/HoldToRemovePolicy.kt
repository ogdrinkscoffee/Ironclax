package com.kiosk.launcher.admin

import kotlin.math.hypot

/**
 * Pure timing and gesture-stability rules for removing an app from the kiosk screen
 * by holding its icon steadily for 10 seconds without needing to open Admin settings.
 */
object HoldToRemovePolicy {

    const val HOLD_DURATION_MS = 10_000L
    const val COUNTDOWN_REVEAL_DELAY_MS = 1_000L
    const val MAX_DRAG_DRIFT_DP = 24f

    fun remainingSeconds(
        elapsedMs: Long,
        totalDurationMs: Long = HOLD_DURATION_MS
    ): Int {
        val clampedElapsed = elapsedMs.coerceAtLeast(0L)
        val diff = (totalDurationMs - clampedElapsed).coerceAtLeast(0L)
        return ((diff + 999L) / 1000L).toInt()
    }

    fun progressPercent(
        elapsedMs: Long,
        totalDurationMs: Long = HOLD_DURATION_MS
    ): Int {
        if (totalDurationMs <= 0L) return 100
        val clamped = elapsedMs.coerceIn(0L, totalDurationMs)
        return ((clamped * 100L) / totalDurationMs).toInt().coerceIn(0, 100)
    }

    fun shouldCancelForMovement(
        dxPx: Float,
        dyPx: Float,
        maxDriftPx: Float
    ): Boolean = hypot(dxPx.toDouble(), dyPx.toDouble()) > maxDriftPx

    fun shouldRevealCountdown(
        enabled: Boolean,
        elapsedMs: Long,
        revealDelayMs: Long = COUNTDOWN_REVEAL_DELAY_MS
    ): Boolean = enabled && elapsedMs >= revealDelayMs

    fun isHoldComplete(
        enabled: Boolean,
        elapsedMs: Long,
        totalDurationMs: Long = HOLD_DURATION_MS
    ): Boolean = enabled && elapsedMs >= totalDurationMs
}
