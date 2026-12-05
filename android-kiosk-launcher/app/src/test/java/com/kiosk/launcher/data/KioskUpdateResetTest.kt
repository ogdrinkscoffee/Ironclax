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
    fun applyNonDestructiveUpdatePreservesAllSettingsAndDeletesOnlyStaleApks() {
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
        prefs.kioskEnabled = true

        val repo = SelfImprovementRepository(context)
        repo.addHabit("Old habit")
        repo.addTask("Old task")
        repo.markCleanDay()

        val staleApk = File(context.cacheDir, "IronclaxOS-16.apk").apply { writeText("old-apk") }
        val staleTmp = File(context.filesDir, "IronclaxOS-16.apk.tmp").apply { writeText("old-tmp") }
        val keepOtherFile = File(context.cacheDir, "unrelated.txt").apply { writeText("keep") }

        assertTrue(prefs.hasAnyPersistedState())
        assertEquals(
            KioskUpdateResetPolicy.Action.CLEAN_UPDATE_ARTIFACTS_ONLY,
            KioskUpdateResetPolicy.decide(17, 16, prefs.hasAnyPersistedState())
        )

        KioskUpdateResetter.applyNonDestructiveUpdate(
            context = context,
            prefs = prefs,
            newVersionCode = 17
        )

        assertEquals(17, prefs.lastAppliedVersionCode)
        assertFalse(staleApk.exists())
        assertFalse(staleTmp.exists())
        assertTrue(keepOtherFile.exists())

        // Verify all customized settings are preserved
        assertTrue(prefs.checkPin("987654321"))
        assertTrue(prefs.checkAppAccessPin("4444"))
        assertEquals(KioskPreferences.MODE_SINGLE, prefs.kioskMode)
        assertTrue(prefs.allowAllApps)
        assertTrue(prefs.allowedPackages().contains("com.example.old"))
        assertFalse(prefs.holdToRemoveApps)
        assertEquals(AppearancePolicy.THEME_LIGHT, prefs.themeMode)
        assertEquals(AppearancePolicy.LOCALE_AR, prefs.appLocale)
        assertEquals(KioskNetworkPolicy.DNS_MODE_AUTO, prefs.privateDnsMode)
        assertEquals("dns.old.example", prefs.privateDnsHost)
        assertTrue(prefs.blockPasswordClipboard)
        assertTrue(prefs.blockAllInAppBrowsers)
        assertTrue(prefs.customLockScreenEnabled)
        assertTrue(prefs.disallowAppsControl)
        assertTrue(prefs.scheduleEnabled)
        assertEquals("09:00-17:00", prefs.scheduleWindows)
        assertEquals("https://old.example/latest.json", prefs.updateFeedUrl)
        assertEquals(16, prefs.skippedUpdateVersionCode)
        assertEquals(123456L, prefs.lastUpdateCheckMs)
        assertEquals(true, prefs.kioskEnabled)

        // Self-improvement entries are preserved intact
        assertEquals(1, repo.habits().size)
        assertEquals(1, repo.tasks().size)
        assertEquals(1, prefs.streak)

        // Kiosk activation remains active across package replacement
        val decision = prefs.migrateKioskState(homeIsKiosk = true)
        assertTrue(decision.enabled)
    }
}
