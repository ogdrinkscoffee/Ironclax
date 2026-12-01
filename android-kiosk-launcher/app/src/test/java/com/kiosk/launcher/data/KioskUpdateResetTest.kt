package com.kiosk.launcher.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.admin.AppearancePolicy
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.admin.KioskUpdateResetPolicy
import com.kiosk.launcher.admin.KioskUpdateResetter
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KioskUpdateResetTest {

    private lateinit var context: Context
    private lateinit var prefs: KioskPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        KioskUpdateResetter.clearProcessResetFlagForTest()
        prefs = KioskPreferences(context)
    }

    @Test
    fun freshInstallHasNoExistingStateUntilMarked() {
        assertFalse(prefs.hasAnyPersistedState())
        assertEquals(
            KioskUpdateResetPolicy.Action.RECORD_FRESH_INSTALL,
            KioskUpdateResetPolicy.decide(17, prefs.lastAppliedVersionCode, prefs.hasAnyPersistedState())
        )

        prefs.setLastAppliedVersionCodeNow(17)
        assertEquals(17, prefs.lastAppliedVersionCode)
        assertFalse(prefs.hasAnyPersistedState())
    }

    @Test
    fun performResetWipesCustomizedSettingsSelfImprovementAndCachedApksToApplyNewDefaults() {
        // Seed customized old-version settings across every subsystem
        prefs.setPin("987654321")
        prefs.setAppAccessPin("4444")
        prefs.kioskMode = KioskPreferences.MODE_SINGLE
        prefs.allowAllApps = true
        prefs.setAppAllowed("com.example.old", true)
        prefs.holdToRemoveApps = false
        prefs.themeMode = AppearancePolicy.THEME_LIGHT
        prefs.appLocale = AppearancePolicy.LOCALE_AR
        prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_AUTO
        prefs.privateDnsHost = "dns.old.example"
        prefs.blockPasswordClipboard = true
        prefs.blockAllInAppBrowsers = true
        prefs.customLockScreenEnabled = true
        prefs.disallowAppsControl = true
        prefs.scheduleEnabled = true
        prefs.scheduleWindows = "09:00-17:00"
        prefs.updateFeedUrl = "https://old.example/latest.json"
        prefs.skippedUpdateVersionCode = 16
        prefs.lastUpdateCheckMs = 123456L
        prefs.beginUpdateInstall()
        prefs.kioskEnabled = true

        val repo = SelfImprovementRepository(context)
        repo.addHabit("Old habit")
        repo.addTask("Old task")
        repo.markCleanDay()

        val staleApk = File(context.cacheDir, "IronclaxOS-16.apk").apply { writeText("old-apk") }
        val keepOtherFile = File(context.cacheDir, "unrelated.txt").apply { writeText("keep") }

        assertTrue(prefs.hasAnyPersistedState())
        assertEquals(
            KioskUpdateResetPolicy.Action.RESET_AND_REAPPLY,
            KioskUpdateResetPolicy.decide(17, 16, prefs.hasAnyPersistedState())
        )

        KioskUpdateResetter.performReset(
            context = context,
            prefs = prefs,
            newVersionCode = 17,
            newVersionName = "1.4.5"
        )

        assertTrue(KioskUpdateResetter.wasResetInCurrentProcess())
        assertEquals(17, prefs.lastAppliedVersionCode)
        assertFalse(staleApk.exists())
        assertTrue(keepOtherFile.exists())

        // Verify defaults are cleanly restored
        assertTrue(prefs.checkPin(KioskPreferences.DEFAULT_PIN))
        assertFalse(prefs.checkPin("987654321"))
        assertFalse(prefs.hasAppAccessPin())
        assertEquals(KioskPreferences.MODE_MULTI, prefs.kioskMode)
        assertFalse(prefs.allowAllApps)
        assertTrue(prefs.allowedPackages().isEmpty())
        assertTrue(prefs.holdToRemoveApps)
        assertEquals(AppearancePolicy.DEFAULT_THEME_MODE, prefs.themeMode)
        assertEquals(AppearancePolicy.DEFAULT_LOCALE, prefs.appLocale)
        assertEquals(KioskNetworkPolicy.DNS_MODE_CLEANBROWSING, prefs.privateDnsMode)
        assertEquals("", prefs.privateDnsHost)
        assertFalse(prefs.blockPasswordClipboard)
        assertFalse(prefs.blockAllInAppBrowsers)
        assertFalse(prefs.customLockScreenEnabled)
        assertFalse(prefs.disallowAppsControl)
        assertFalse(prefs.scheduleEnabled)
        assertEquals("", prefs.scheduleWindows)
        assertEquals("", prefs.updateFeedUrl)
        assertEquals(0, prefs.skippedUpdateVersionCode)
        assertEquals(0L, prefs.lastUpdateCheckMs)
        assertFalse(prefs.isInstallingUpdate())
        assertEquals(true, prefs.kioskEnabled)

        // Self-improvement entries are reset as part of the full kiosk reset
        assertTrue(repo.habits().isEmpty())
        assertTrue(repo.tasks().isEmpty())
        assertEquals(0, prefs.streak)

        // Kiosk activation remains active without losing opt-in continuity across package replacement
        val decision = prefs.migrateKioskState(homeIsKiosk = true)
        assertTrue(decision.enabled)
        assertTrue(prefs.policyEvents().first().label.contains("Kiosk reset to defaults"))
    }
}
