package com.kiosk.launcher.admin

/**
 * Pure policy rules for the optional mindful launch pause (0s, 5s, 10s, 15s).
 */
object MindfulPausePolicy {
    const val PAUSE_OFF = 0
    const val PAUSE_5S = 5
    const val PAUSE_10S = 10
    const val PAUSE_15S = 15

    val ALLOWED_SECONDS = listOf(PAUSE_OFF, PAUSE_5S, PAUSE_10S, PAUSE_15S)

    fun cycleNext(currentSeconds: Int): Int = when (currentSeconds) {
        PAUSE_OFF -> PAUSE_5S
        PAUSE_5S -> PAUSE_10S
        PAUSE_10S -> PAUSE_15S
        else -> PAUSE_OFF
    }

    fun clamp(seconds: Int): Int = when (seconds) {
        PAUSE_5S -> PAUSE_5S
        PAUSE_10S -> PAUSE_10S
        PAUSE_15S -> PAUSE_15S
        else -> PAUSE_OFF
    }

    fun progressPercent(elapsedMs: Long, totalSeconds: Int): Int {
        if (totalSeconds <= 0) return 100
        val totalMs = totalSeconds * 1000L
        return ((elapsedMs.toFloat() / totalMs) * 100f).toInt().coerceIn(0, 100)
    }

    fun remainingSeconds(elapsedMs: Long, totalSeconds: Int): Int {
        if (totalSeconds <= 0) return 0
        val remainingMs = (totalSeconds * 1000L) - elapsedMs
        return if (remainingMs > 0) ((remainingMs + 999L) / 1000L).toInt() else 0
    }
}
