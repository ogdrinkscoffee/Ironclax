package com.kiosk.launcher.admin

import com.kiosk.launcher.data.KioskPreferences

/**
 * Pure policy rules for the one-time Release Friction reset and safe mode transitions.
 */
object ReleaseFrictionPolicy {

    /**
     * UTC epoch (2026-12-24T18:00:00Z) marking the one-time reset of Release Friction
     * (Cooldown Timer, Ironclad, Partner Co-Sign, Schedule/Wi-Fi) back to Timer off (0m).
     * Cloud snapshots stamped strictly before this instant cannot resurrect old lock modes.
     */
    const val RESET_EPOCH_MS: Long = 1_798_135_200_000L

    /** Version tag for the single-run local migration flag. */
    const val RESET_MIGRATION_VERSION = 1

    sealed class ModeTransition {
        data object ApplyNow : ModeTransition()
        data object RequirePartnerCodeFirst : ModeTransition()
        data class ConfirmEnableHighFriction(val targetMode: String) : ModeTransition()
        data object RequireReleaseGate : ModeTransition()
    }

    sealed class DelayTransition {
        data object ApplyNow : DelayTransition()
        data class ConfirmNonZeroDelay(val minutes: Int) : DelayTransition()
        data object RequireReleaseGate : DelayTransition()
    }

    /** True only when this device has not yet run the v1 Release Friction reset migration. */
    fun shouldRunOneTimeReset(completedVersion: Int): Boolean =
        completedVersion < RESET_MIGRATION_VERSION

    /** True when a remote cloud document predates the one-time Release Friction reset epoch. */
    fun isRemotePreReset(remoteUpdatedAtMs: Long): Boolean =
        remoteUpdatedAtMs < RESET_EPOCH_MS

    /**
     * Evaluates switching from [currentMode] to [targetMode].
     * Prevents soft-locking Partner Co-Sign without a configured code, requires explicit
     * confirmation before entering Ironclad or Partner Co-Sign, and keeps release gates
     * enforced when loosening from an active lock while Kiosk Mode is enabled.
     */
    fun decideModeTransition(
        currentMode: String,
        targetMode: String,
        hasPartnerCode: Boolean,
        isDeviceOwner: Boolean,
        kioskActive: Boolean
    ): ModeTransition {
        val current = KioskPreferences.normalizeReleaseMode(currentMode)
        val target = KioskPreferences.normalizeReleaseMode(targetMode)
        if (current == target) return ModeTransition.ApplyNow

        // Require a partner code before Partner Co-Sign can ever become active.
        if (target == KioskPreferences.RELEASE_MODE_PARTNER_COSIGN && !hasPartnerCode) {
            return ModeTransition.RequirePartnerCodeFirst
        }

        // Gate weakening out of a strict mode when Device Owner + Kiosk Mode are both active.
        val leavingStrictMode = current != KioskPreferences.RELEASE_MODE_COOLDOWN
        if (leavingStrictMode && isDeviceOwner && kioskActive) {
            // If Partner Co-Sign has no code configured, allow escaping it instead of soft-locking.
            if (current == KioskPreferences.RELEASE_MODE_PARTNER_COSIGN && !hasPartnerCode) {
                return ModeTransition.ApplyNow
            }
            return ModeTransition.RequireReleaseGate
        }

        // Warn strongly before entering Ironclad, Partner Co-Sign, or Schedule/Wi-Fi.
        if (target != KioskPreferences.RELEASE_MODE_COOLDOWN) {
            return ModeTransition.ConfirmEnableHighFriction(target)
        }

        return ModeTransition.ApplyNow
    }

    /**
     * Evaluates changing the cooldown delay from [currentMinutes] to [targetMinutes].
     * Lowering delay while locked requires the release gate; raising from 0m warns first.
     */
    fun decideDelayTransition(
        currentMinutes: Int,
        targetMinutes: Int,
        isDeviceOwner: Boolean,
        kioskActive: Boolean
    ): DelayTransition {
        val current = KioskPreferences.clampCoolOffMinutes(currentMinutes)
        val target = KioskPreferences.clampCoolOffMinutes(targetMinutes)
        if (current == target) return DelayTransition.ApplyNow
        if (target < current && isDeviceOwner && kioskActive) {
            return DelayTransition.RequireReleaseGate
        }
        if (target > 0 && current == 0) {
            return DelayTransition.ConfirmNonZeroDelay(target)
        }
        return DelayTransition.ApplyNow
    }

    /** Parses comma/newline separated SSIDs into a clean, bounded, deduplicated set. */
    fun sanitizeTrustedSsids(raw: String, maxCount: Int = 20): Set<String> =
        raw.split(',', '\n')
            .map { it.trim().trim('"').take(64) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(maxCount)
            .toSet()

    /** True when the master Kiosk Mode switch permits enforcing kiosk blocks & locks. */
    fun shouldEnforceKioskRule(kioskEnabled: Boolean?, withinSchedule: Boolean): Boolean =
        kioskEnabled == true && withinSchedule
}
