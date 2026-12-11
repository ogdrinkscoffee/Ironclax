package com.kiosk.launcher.admin

import android.os.SystemClock
import com.kiosk.launcher.data.KioskPreferences

/**
 * Guards cooldown timers and schedule boundaries against manual wall-clock manipulation.
 *
 * Compares deltas in [System.currentTimeMillis] against monotonic [SystemClock.elapsedRealtime].
 * If the wall clock jumps backwards significantly without a reboot (elapsed >= lastElapsed),
 * records a tamper warning and logs an audit event.
 */
object MonotonicClockGuard {

    private const val BACKWARDS_JUMP_TOLERANCE_MS = 120_000L

    data class Result(
        val tamperDetected: Boolean,
        val driftMs: Long
    )

    fun evaluate(
        previousWallMs: Long,
        previousElapsedMs: Long,
        currentWallMs: Long,
        currentElapsedMs: Long
    ): Result {
        if (previousWallMs <= 0L || previousElapsedMs <= 0L || currentElapsedMs < previousElapsedMs) {
            return Result(tamperDetected = false, driftMs = 0L)
        }
        val expectedMinWallMs = previousWallMs + (currentElapsedMs - previousElapsedMs) - BACKWARDS_JUMP_TOLERANCE_MS
        if (currentWallMs < expectedMinWallMs) {
            return Result(
                tamperDetected = true,
                driftMs = expectedMinWallMs - currentWallMs
            )
        }
        return Result(tamperDetected = false, driftMs = 0L)
    }

    fun checkAndRecord(prefs: KioskPreferences, nowWallMs: Long = System.currentTimeMillis()): Result {
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val result = evaluate(
            previousWallMs = prefs.lastAnchorWallMs,
            previousElapsedMs = prefs.lastAnchorElapsedMs,
            currentWallMs = nowWallMs,
            currentElapsedMs = nowElapsedMs
        )
        if (result.tamperDetected && prefs.dateTimeLocked && !prefs.isAdminTemporarilyUnlocked()) {
            prefs.tamperWarningsCount += 1
            prefs.appendAuditEvent(
                type = "clock_tamper",
                detail = "System clock shifted backwards by ${result.driftMs / 1000L}s during active lock"
            )
            prefs.logPolicy("Tamper Alert: backwards clock jump detected")
        }
        prefs.lastAnchorWallMs = nowWallMs
        prefs.lastAnchorElapsedMs = nowElapsedMs
        return result
    }
}
