package com.kiosk.launcher.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HoldToRemovePreferencesTest {

    @Test
    fun holdToRemoveAppsIsEnabledByDefaultAndPersistsToggle() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        assertTrue(prefs.holdToRemoveApps)

        prefs.holdToRemoveApps = false
        assertFalse(prefs.holdToRemoveApps)
        assertFalse(KioskPreferences(context).holdToRemoveApps)
    }

    @Test
    fun removeAppFromKioskScreenClearsAllowlistFoldersOrderAndQuickLaunch() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        prefs.setAppAllowed("org.wikipedia", true)
        prefs.setAppAllowed("com.example.notes", true)
        val soloFolder = prefs.createFolder("Solo", listOf("org.wikipedia"))
        val multiFolder = prefs.createFolder("Tools", listOf("org.wikipedia", "com.example.notes"))
        prefs.homeItemsOrder = listOf(
            "folder:${soloFolder.id}",
            "folder:${multiFolder.id}",
            "app:org.wikipedia",
            "app:com.example.notes"
        )
        prefs.setLockScreenQuickApps(listOf("org.wikipedia", "com.example.notes"))

        assertTrue(prefs.removeAppFromKioskScreen("org.wikipedia"))

        assertFalse("org.wikipedia" in prefs.allowedPackages())
        assertTrue("com.example.notes" in prefs.allowedPackages())

        val folders = prefs.homeFolders()
        assertEquals(1, folders.size)
        assertEquals(multiFolder.id, folders[0].id)
        assertEquals(listOf("com.example.notes"), folders[0].packageNames)

        assertEquals(listOf("folder:${multiFolder.id}", "app:com.example.notes"), prefs.homeItemsOrder)
        assertEquals(listOf("com.example.notes"), prefs.lockScreenQuickApps())
    }

    @Test
    fun removeAppFromKioskScreenTransitionsAllowAllModeToExplicitAllowlist() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        prefs.allowAllApps = true

        assertTrue(
            prefs.removeAppFromKioskScreen(
                packageName = "org.wikipedia",
                visiblePackagesSnapshot = listOf("org.wikipedia", "com.example.notes", "com.example.calc")
            )
        )

        assertFalse(prefs.allowAllApps)
        assertEquals(setOf("com.example.notes", "com.example.calc"), prefs.allowedPackages())
        assertFalse(prefs.isAllowed("org.wikipedia"))
        assertTrue(prefs.isAllowed("com.example.notes"))
    }
}
