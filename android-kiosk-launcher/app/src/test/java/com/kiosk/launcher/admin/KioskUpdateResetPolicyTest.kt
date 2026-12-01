package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Test

class KioskUpdateResetPolicyTest {

    @Test
    fun returnsNoneWhenInstalledVersionIsMissingOrAlreadyApplied() {
        assertEquals(
            KioskUpdateResetPolicy.Action.NONE,
            KioskUpdateResetPolicy.decide(
                installedVersionCode = 0,
                lastAppliedVersionCode = 0,
                hasExistingPrefs = false
            )
        )
        assertEquals(
            KioskUpdateResetPolicy.Action.NONE,
            KioskUpdateResetPolicy.decide(
                installedVersionCode = 17,
                lastAppliedVersionCode = 17,
                hasExistingPrefs = true
            )
        )
    }

    @Test
    fun recordsFreshInstallWithoutResetWhenNoExistingPrefsExist() {
        assertEquals(
            KioskUpdateResetPolicy.Action.RECORD_FRESH_INSTALL,
            KioskUpdateResetPolicy.decide(
                installedVersionCode = 17,
                lastAppliedVersionCode = 0,
                hasExistingPrefs = false
            )
        )
    }

    @Test
    fun resetsAndReappliesWhenUpgradingFromLegacyBuildWithoutVersionMarker() {
        assertEquals(
            KioskUpdateResetPolicy.Action.RESET_AND_REAPPLY,
            KioskUpdateResetPolicy.decide(
                installedVersionCode = 17,
                lastAppliedVersionCode = 0,
                hasExistingPrefs = true
            )
        )
    }

    @Test
    fun resetsAndReappliesWhenVersionCodeChanges() {
        assertEquals(
            KioskUpdateResetPolicy.Action.RESET_AND_REAPPLY,
            KioskUpdateResetPolicy.decide(
                installedVersionCode = 17,
                lastAppliedVersionCode = 16,
                hasExistingPrefs = true
            )
        )
        assertEquals(
            KioskUpdateResetPolicy.Action.RESET_AND_REAPPLY,
            KioskUpdateResetPolicy.decide(
                installedVersionCode = 17,
                lastAppliedVersionCode = 12,
                hasExistingPrefs = false
            )
        )
    }
}
