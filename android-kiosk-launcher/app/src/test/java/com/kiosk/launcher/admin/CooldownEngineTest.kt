package com.kiosk.launcher.admin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.KioskPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CooldownEngineTest {

    private lateinit var prefs: KioskPreferences

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = KioskPreferences(context)
        prefs.wipeAllData()
    }

    @Test
    fun pendingDisableRoundTripsJsonAndRejectsInvalidInput() {
        val original = CooldownEngine.PendingDisable(
            id = "cd-12345678",
            actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
            label = "Remove Device Owner",
            requestedAtMs = 1_700_000_000_000L,
            requestedElapsedMs = 25_000L,
            readyAtMs = 1_700_086_400_000L,
            readyElapsedMs = 86_425_000L,
            mode = KioskPreferences.RELEASE_MODE_COOLDOWN
        )

        val decoded = CooldownEngine.PendingDisable.fromJson(original.toJson())
        assertEquals(original, decoded)
        assertNull(CooldownEngine.PendingDisable.fromJson(null))
        assertNull(CooldownEngine.PendingDisable.fromJson(""))
        assertNull(CooldownEngine.PendingDisable.fromJson("{}"))
    }

    @Test
    fun cooldownUses24hDefaultAndResistsBackwardsOrForwardWallClockJump() {
        assertEquals(KioskPreferences.RELEASE_MODE_COOLDOWN, prefs.releaseMode)
        assertEquals(1440, prefs.coolOffDelayMinutes)

        val startWall = 1_700_000_000_000L
        val startElapsed = 10_000L
        val durationMs = 1440L * 60_000L

        val first = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
            label = "Remove Device Owner",
            isDeviceOwner = true,
            nowWallMs = startWall,
            nowElapsedMs = startElapsed
        )
        assertTrue(first is CooldownEngine.GateOutcome.PendingCooldown)
        val pending = (first as CooldownEngine.GateOutcome.PendingCooldown).pending
        assertEquals(durationMs, first.remainingMs)
        assertNotNull(CooldownEngine.currentPending(prefs))

        // Forward wall-clock tamper while monotonic elapsedRealtime only moved by 10 seconds
        val tampered = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
            label = "Remove Device Owner",
            isDeviceOwner = true,
            nowWallMs = startWall + durationMs + 60_000L,
            nowElapsedMs = startElapsed + 10_000L
        )
        assertTrue(tampered is CooldownEngine.GateOutcome.PendingCooldown)
        assertEquals(durationMs - 10_000L, (tampered as CooldownEngine.GateOutcome.PendingCooldown).remainingMs)
        assertEquals(pending.id, tampered.pending.id)

        // Genuine completion once both wall clock and monotonic clock elapse
        val completed = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
            label = "Remove Device Owner",
            isDeviceOwner = true,
            nowWallMs = startWall + durationMs + 1_000L,
            nowElapsedMs = startElapsed + durationMs + 1_000L
        )
        assertTrue(completed is CooldownEngine.GateOutcome.Allowed)
        assertNull(CooldownEngine.currentPending(prefs))
    }

    @Test
    fun cancelPendingClearsStoredCooldownRequest() {
        CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
            label = "Disable USB Lock",
            isDeviceOwner = true,
            nowWallMs = 1_700_000_000_000L,
            nowElapsedMs = 5_000L
        )
        assertNotNull(CooldownEngine.currentPending(prefs))

        CooldownEngine.cancelPending(prefs)
        assertNull(CooldownEngine.currentPending(prefs))
    }

    @Test
    fun ironcladBlocksLooseningWhileProtected() {
        prefs.releaseMode = KioskPreferences.RELEASE_MODE_IRONCLAD
        val outcome = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_DISABLE_DNS,
            label = "Disable DNS",
            isDeviceOwner = true
        )
        assertTrue(outcome is CooldownEngine.GateOutcome.BlockedIronclad)
    }

    @Test
    fun partnerCosignRequiresValidSingleUseCodeAndConsumesIt() {
        prefs.releaseMode = KioskPreferences.RELEASE_MODE_PARTNER_COSIGN
        prefs.setPartnerCoSignCode("ALLY-9482")
        assertTrue(prefs.hasPartnerCoSignCode())

        val missing = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
            label = "Disable Safe Boot",
            partnerCode = "WRONG",
            isDeviceOwner = true
        )
        assertTrue(missing is CooldownEngine.GateOutcome.RequiresPartnerCoSign)
        assertTrue(prefs.hasPartnerCoSignCode())

        val accepted = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
            label = "Disable Safe Boot",
            partnerCode = "ALLY-9482",
            isDeviceOwner = true
        )
        assertTrue(accepted is CooldownEngine.GateOutcome.Allowed)
        assertFalse(prefs.hasPartnerCoSignCode())

        val reused = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
            label = "Disable Safe Boot",
            partnerCode = "ALLY-9482",
            isDeviceOwner = true
        )
        assertTrue(reused is CooldownEngine.GateOutcome.RequiresPartnerCoSign)
    }

    @Test
    fun scheduleWifiModeRespectsTrustedSsidCaseInsensitively() {
        prefs.releaseMode = KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI
        prefs.scheduleEnabled = true
        prefs.scheduleWindows = "00:00-23:59"
        prefs.setTrustedWifiSsids(setOf("HomeOffice_5G"))

        val untrusted = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
            label = "Loosen policy",
            currentWifiSsid = "CoffeeShopFree",
            isDeviceOwner = true,
            nowWallMs = 1_700_000_000_000L
        )
        assertTrue(untrusted is CooldownEngine.GateOutcome.BlockedOutsideScheduleOrWifi)

        val trusted = CooldownEngine.evaluateOrStartRelease(
            prefs = prefs,
            actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
            label = "Loosen policy",
            currentWifiSsid = "\"homeoffice_5g\"",
            isDeviceOwner = true,
            nowWallMs = 1_700_000_000_000L
        )
        assertTrue(trusted is CooldownEngine.GateOutcome.Allowed)
    }
}
