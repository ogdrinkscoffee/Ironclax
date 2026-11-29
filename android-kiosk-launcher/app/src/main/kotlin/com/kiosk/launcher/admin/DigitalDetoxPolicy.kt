package com.kiosk.launcher.admin

/**
 * Pure policy math and formatting for Digital Detox mode.
 *
 * Digital Detox optionally locks Admin Settings completely (even with the Admin passcode)
 * for a configurable duration between [MIN_MINUTES] (1 hour) and [MAX_MINUTES] (90 days).
 */
object DigitalDetoxPolicy {

    const val MINUTES_PER_HOUR = 60
    const val HOURS_PER_DAY = 24
    const val MINUTES_PER_DAY = MINUTES_PER_HOUR * HOURS_PER_DAY
    const val MIN_MINUTES = MINUTES_PER_HOUR // 1 hour
    const val MAX_DAYS = 90
    const val MAX_MINUTES = MAX_DAYS * MINUTES_PER_DAY // 90 days (129,600 min)
    const val DEFAULT_MINUTES = MINUTES_PER_DAY // 24 hours
    const val MILLIS_PER_MINUTE = 60_000L

    fun clampMinutes(minutes: Int): Int = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)

    fun clampMinutes(minutes: Long): Int =
        minutes.coerceIn(MIN_MINUTES.toLong(), MAX_MINUTES.toLong()).toInt()

    fun isActive(untilMs: Long, nowMs: Long): Boolean = untilMs > nowMs

    fun remainingMs(untilMs: Long, nowMs: Long): Long = (untilMs - nowMs).coerceAtLeast(0L)

    fun computeUntilMs(nowMs: Long, durationMinutes: Int): Long =
        nowMs + clampMinutes(durationMinutes).toLong() * MILLIS_PER_MINUTE

    fun elapsedPercent(startedMs: Long, untilMs: Long, nowMs: Long): Int {
        if (untilMs <= startedMs || nowMs <= startedMs) return 0
        if (nowMs >= untilMs) return 100
        val total = (untilMs - startedMs).toDouble()
        val elapsed = (nowMs - startedMs).toDouble()
        return ((elapsed / total) * 100.0).toInt().coerceIn(0, 100)
    }

    /** Breaks a minute count into (days, hours, minutes). */
    fun splitDuration(totalMinutes: Int): Triple<Int, Int, Int> {
        val clamped = clampMinutes(totalMinutes)
        val days = clamped / MINUTES_PER_DAY
        val remAfterDays = clamped % MINUTES_PER_DAY
        val hours = remAfterDays / MINUTES_PER_HOUR
        val mins = remAfterDays % MINUTES_PER_HOUR
        return Triple(days, hours, mins)
    }

    /** Formats a configured duration like "1h", "6h", "1d", "3d 12h", or "90d". */
    fun formatDurationShort(totalMinutes: Int): String {
        val (days, hours, mins) = splitDuration(totalMinutes)
        val parts = mutableListOf<String>()
        if (days > 0) parts += "${days}d"
        if (hours > 0) parts += "${hours}h"
        if (mins > 0 && days == 0) parts += "${mins}m"
        return if (parts.isEmpty()) "1h" else parts.joinToString(" ")
    }

    /** Formats remaining lock time cleanly, rounding partial minutes up so active state never says 0m. */
    fun formatRemaining(remainingMs: Long): String {
        if (remainingMs <= 0L) return "0m"
        val totalMinutes = ((remainingMs + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE)
            .coerceAtLeast(1L)
            .toInt()
        val days = totalMinutes / MINUTES_PER_DAY
        val remAfterDays = totalMinutes % MINUTES_PER_DAY
        val hours = remAfterDays / MINUTES_PER_HOUR
        val mins = remAfterDays % MINUTES_PER_HOUR
        return when {
            days > 0 && hours > 0 -> "${days}d ${hours}h ${mins}m"
            days > 0 -> "${days}d ${mins}m"
            hours > 0 -> "${hours}h ${mins}m"
            else -> "${mins}m"
        }
    }
}
