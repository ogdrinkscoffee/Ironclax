package com.kiosk.launcher.admin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.KioskPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MonotonicClockGuardTest {

    private lateinit var prefs: KioskPreferences

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = KioskPreferences(context)
        prefs.wipeAllData()
    }

    @Test
    fun evaluateAllowsInitialAnchorRebootAndSmallClockDrift() {
        // Missing previous anchor
        assertFalse(MonotonicClockGuard.evaluate(0L, 0L, 1_000_000L, 5_000L).tamperDetected)

        // Device rebooted (elapsedRealtime reset below previous anchor)
        assertFalse(MonotonicClockGuard.evaluate(1_000_000_000L, 90_000L, 1_000_050_000L, 2_000L).tamperDetected)

        // Small NTP adjustment (-45s within 120s tolerance)
        assertFalse(MonotonicClockGuard.evaluate(1_000_000_000L, 10_000L, 999_955_000L, 15_000L).tamperDetected)
    }

    @Test
    fun evaluateDetectsBackwardsWallClockManipulationAndReportsExactDrift() {
        val prevWall = 1_700_000_000_000L
        val prevElapsed = 10_000L
        val currElapsed = 70_000L // +60s uptime
        // Expected min wall = prevWall + 60_000 - 120_000 = prevWall - 60_000
        val currWall = prevWall - 300_000L

        val result = MonotonicClockGuard.evaluate(prevWall, prevElapsed, currWall, currElapsed)
        assertTrue(result.tamperDetected)
        assertEquals(240_000L, result.driftMs)
    }

    @Test
    fun checkAndRecordIncrementsTamperWarningsOnlyWhenDateTimeLockedAndNotAdminUnlocked() {
        prefs.dateTimeLocked = true
        val t0 = 1_700_000_000_000L

        // Establish initial anchor
        val initial = MonotonicClockGuard.checkAndRecord(prefs, nowWallMs = t0)
        assertFalse(initial.tamperDetected)
        assertEquals(0, prefs.tamperWarningsCount)

        // Simulate backwards clock jump of 10 minutes
        val tampered = MonotonicClockGuard.checkAndRecord(prefs, nowWallMs = t0 - 600_000L)
        assertTrue(tampered.tamperDetected)
        assertEquals(1, prefs.tamperWarningsCount)

        // Admin unlock window suppresses additional warnings during deliberate clock maintenance
        prefs.grantTemporaryAdminWindow(5)
        val t1 = prefs.lastAnchorWallMs
        val whileUnlocked = MonotonicClockGuard.checkAndRecord(prefs, nowWallMs = t1 - 600_000L)
        assertTrue(whileUnlocked.tamperDetected)
        assertEquals(1, prefs.tamperWarningsCount)
    }
}
