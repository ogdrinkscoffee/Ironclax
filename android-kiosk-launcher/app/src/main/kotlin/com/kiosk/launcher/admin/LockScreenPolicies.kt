package com.kiosk.launcher.admin

/**
 * Pure timeout and unlock-cooldown policies for the Ironclax custom lock screen.
 * Kept free of Android framework dependencies for direct JUnit testing.
 */
object LockScreenIdlePolicy {

    const val TIMEOUT_OFF = 0
    val PRESET_SECONDS: List<Int> = listOf(0, 30, 60, 120, 300, 900)

    fun normalizeTimeoutSeconds(raw: Int): Int =
        if (raw in PRESET_SECONDS) raw else TIMEOUT_OFF

    fun nextPresetSeconds(current: Int): Int {
        val idx = PRESET_SECONDS.indexOf(normalizeTimeoutSeconds(current))
        return PRESET_SECONDS[(idx + 1) % PRESET_SECONDS.size]
    }

    fun shouldAutoLock(
        lockScreenEnabled: Boolean,
        timeoutSeconds: Int,
        lastInteractionElapsedMs: Long,
        nowElapsedMs: Long
    ): Boolean {
        if (!lockScreenEnabled) return false
        val normalized = normalizeTimeoutSeconds(timeoutSeconds)
        if (normalized <= 0 || lastInteractionElapsedMs <= 0L) return false
        val elapsedMs = nowElapsedMs - lastInteractionElapsedMs
        return elapsedMs >= normalized * 1000L
    }
}

object LockCooldownPolicy {

    const val COOLDOWN_OFF = 0
    const val COOLDOWN_ESCALATING = -1
    const val DEFAULT_COOLDOWN_SECONDS = 30
    const val MAX_FIXED_COOLDOWN_SECONDS = 300
    const val MAX_FAILED_ATTEMPTS = 5

    val PRESET_SECONDS: List<Int> = listOf(0, 15, 30, 60, COOLDOWN_ESCALATING)

    fun normalizeCooldownSeconds(raw: Int): Int = when {
        raw == COOLDOWN_ESCALATING -> COOLDOWN_ESCALATING
        raw in PRESET_SECONDS -> raw
        raw > 0 -> raw.coerceAtMost(MAX_FIXED_COOLDOWN_SECONDS)
        else -> COOLDOWN_OFF
    }

    fun nextPresetSeconds(current: Int): Int {
        val idx = PRESET_SECONDS.indexOf(normalizeCooldownSeconds(current))
        return PRESET_SECONDS[(idx + 1) % PRESET_SECONDS.size]
    }

    /**
     * Computes lockout duration in seconds once [MAX_FAILED_ATTEMPTS] failed unlock tries occur.
     * Escalating mode doubles from 15s -> 30s -> 60s -> 120s -> 300s cap based on [lockoutCount].
     */
    fun computeLockoutSeconds(configuredSeconds: Int, lockoutCount: Int): Int {
        val normalized = normalizeCooldownSeconds(configuredSeconds)
        return when (normalized) {
            COOLDOWN_OFF -> 0
            COOLDOWN_ESCALATING -> {
                val shift = lockoutCount.coerceIn(0, 4)
                (15 shl shift).coerceAtMost(MAX_FIXED_COOLDOWN_SECONDS)
            }
            else -> normalized
        }
    }
}
