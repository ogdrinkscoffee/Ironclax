package com.kiosk.launcher.admin

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import com.kiosk.launcher.data.KioskPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReleaseFrictionAndAutoUnlockTest {

    @Test
    fun oneTimeResetRunsOnlyBeforeMigrationVersion() {
        assertTrue(ReleaseFrictionPolicy.shouldRunOneTimeReset(0))
        assertFalse(ReleaseFrictionPolicy.shouldRunOneTimeReset(ReleaseFrictionPolicy.RESET_MIGRATION_VERSION))
        assertFalse(ReleaseFrictionPolicy.shouldRunOneTimeReset(ReleaseFrictionPolicy.RESET_MIGRATION_VERSION + 1))
    }

    @Test
    fun remotePreResetDetectionUsesResetEpoch() {
        assertTrue(ReleaseFrictionPolicy.isRemotePreReset(0L))
        assertTrue(ReleaseFrictionPolicy.isRemotePreReset(ReleaseFrictionPolicy.RESET_EPOCH_MS - 1L))
        assertFalse(ReleaseFrictionPolicy.isRemotePreReset(ReleaseFrictionPolicy.RESET_EPOCH_MS))
        assertFalse(ReleaseFrictionPolicy.isRemotePreReset(ReleaseFrictionPolicy.RESET_EPOCH_MS + 1_000L))
    }

    @Test
    fun partnerModeRequiresCodeBeforeActivationAndAvoidsSoftLock() {
        val requireCode = ReleaseFrictionPolicy.decideModeTransition(
            currentMode = KioskPreferences.RELEASE_MODE_COOLDOWN,
            targetMode = KioskPreferences.RELEASE_MODE_PARTNER_COSIGN,
            hasPartnerCode = false,
            isDeviceOwner = true,
            kioskActive = true
        )
        assertTrue(requireCode is ReleaseFrictionPolicy.ModeTransition.RequirePartnerCodeFirst)

        // Escaping an unconfigured Partner Co-Sign must be allowed rather than soft-locking.
        val escape = ReleaseFrictionPolicy.decideModeTransition(
            currentMode = KioskPreferences.RELEASE_MODE_PARTNER_COSIGN,
            targetMode = KioskPreferences.RELEASE_MODE_COOLDOWN,
            hasPartnerCode = false,
            isDeviceOwner = true,
            kioskActive = true
        )
        assertTrue(escape is ReleaseFrictionPolicy.ModeTransition.ApplyNow)
    }

    @Test
    fun enablingIroncladWarnsAndLeavingEnforcesGateWhileKioskActive() {
        val enter = ReleaseFrictionPolicy.decideModeTransition(
            currentMode = KioskPreferences.RELEASE_MODE_COOLDOWN,
            targetMode = KioskPreferences.RELEASE_MODE_IRONCLAD,
            hasPartnerCode = false,
            isDeviceOwner = true,
            kioskActive = true
        )
        assertTrue(enter is ReleaseFrictionPolicy.ModeTransition.ConfirmEnableHighFriction)

        val leaveLocked = ReleaseFrictionPolicy.decideModeTransition(
            currentMode = KioskPreferences.RELEASE_MODE_IRONCLAD,
            targetMode = KioskPreferences.RELEASE_MODE_COOLDOWN,
            hasPartnerCode = false,
            isDeviceOwner = true,
            kioskActive = true
        )
        assertTrue(leaveLocked is ReleaseFrictionPolicy.ModeTransition.RequireReleaseGate)

        val leavePaused = ReleaseFrictionPolicy.decideModeTransition(
            currentMode = KioskPreferences.RELEASE_MODE_IRONCLAD,
            targetMode = KioskPreferences.RELEASE_MODE_COOLDOWN,
            hasPartnerCode = false,
            isDeviceOwner = true,
            kioskActive = false
        )
        assertTrue(leavePaused is ReleaseFrictionPolicy.ModeTransition.ApplyNow)
    }

    @Test
    fun masterKioskGateControlsEnforcement() {
        assertTrue(ReleaseFrictionPolicy.shouldEnforceKioskRule(kioskEnabled = true, withinSchedule = true))
        assertFalse(ReleaseFrictionPolicy.shouldEnforceKioskRule(kioskEnabled = false, withinSchedule = true))
        assertFalse(ReleaseFrictionPolicy.shouldEnforceKioskRule(kioskEnabled = null, withinSchedule = true))
        assertFalse(ReleaseFrictionPolicy.shouldEnforceKioskRule(kioskEnabled = true, withinSchedule = false))
    }

    @Test
    fun autoUnlockMatchesExactAndTrimmedSecretsWithoutRunningDuringLockout() {
        val verifier: (String) -> Boolean = { it == "4829" }

        assertFalse(CredentialInputPolicy.shouldAutoUnlock("482", 0, 4, 50, verifier))
        assertFalse(CredentialInputPolicy.shouldAutoUnlock("9999", 0, 4, 50, verifier))
        assertTrue(CredentialInputPolicy.shouldAutoUnlock("4829", 0, 4, 50, verifier))
        assertTrue(CredentialInputPolicy.shouldAutoUnlock(" 4829 ", 0, 4, 50, verifier))
        assertFalse(CredentialInputPolicy.shouldAutoUnlock("4829", 15, 4, 50, verifier))
    }

    @Test
    fun submitActionAcceptsCommonSoftKeyboardActionsAndEnterKeys() {
        assertTrue(CredentialInputPolicy.isSubmitAction(EditorInfo.IME_ACTION_DONE, null, null))
        assertTrue(CredentialInputPolicy.isSubmitAction(EditorInfo.IME_ACTION_GO, null, null))
        assertTrue(CredentialInputPolicy.isSubmitAction(EditorInfo.IME_ACTION_SEND, null, null))
        assertTrue(CredentialInputPolicy.isSubmitAction(EditorInfo.IME_ACTION_NEXT, null, null))
        assertTrue(CredentialInputPolicy.isSubmitAction(0, KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_DOWN))
        assertTrue(CredentialInputPolicy.isSubmitAction(0, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.ACTION_DOWN))
        assertFalse(CredentialInputPolicy.isSubmitAction(0, KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_UP))
        assertEquals("secret", CredentialInputPolicy.normalizeOnSubmit("  secret  "))
    }
}
