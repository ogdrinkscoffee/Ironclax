package com.kiosk.launcher.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskAppDataResetter
import com.kiosk.launcher.admin.KioskDeviceAdminReceiver
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskFolder
import com.kiosk.launcher.data.KioskPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeItemsReorderDialogTest {

    private lateinit var context: Context
    private lateinit var prefs: KioskPreferences
    private lateinit var sampleApps: List<AppEntry>

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = KioskPreferences(context)
        sampleApps = listOf(
            AppEntry("com.example.alpha", "Alpha", ColorDrawable(Color.BLUE)),
            AppEntry("com.example.beta", "Beta", ColorDrawable(Color.GREEN)),
            AppEntry("com.example.gamma", "Gamma", ColorDrawable(Color.RED))
        )
    }

    @Test
    fun `kiosk home hides unallowed apps even when kioskEnabled is false`() {
        prefs.kioskEnabled = false
        prefs.allowAllApps = false
        prefs.setAllowedPackages(emptySet())

        assertTrue(HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).isEmpty())

        prefs.setAppAllowed("com.example.alpha", true)
        val singleItem = HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps)
        assertEquals(listOf("com.example.alpha"), singleItem.map { it.id })

        // Removing the app hides it immediately even when kiosk mode is off / previewing
        prefs.setAppAllowed("com.example.alpha", false)
        assertTrue(HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).isEmpty())
    }

    @Test
    fun `resetting app data leaves zero apps on kiosk home screen`() {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, KioskDeviceAdminReceiver::class.java)
        shadowOf(dpm).setDeviceOwner(admin)

        prefs.kioskEnabled = true
        prefs.allowAllApps = true
        prefs.setAppAllowed("com.example.alpha", true)
        prefs.saveHomeFolders(
            listOf(KioskFolder("folder_tools", "Tools", listOf("com.example.beta")))
        )
        assertEquals(3, HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).size)

        KioskAppDataResetter.resetAllPreservingDeviceOwner(
            context = context,
            prefs = prefs,
            policy = DevicePolicyHelper(context),
            versionCode = 45
        )

        assertFalse(prefs.kioskEnabled)
        assertFalse(prefs.allowAllApps)
        assertTrue(prefs.allowedPackages().isEmpty())
        assertTrue(HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).isEmpty())
    }

    @Test
    fun `removing app from kiosk screen works cleanly even when allowAllApps was enabled`() {
        prefs.allowAllApps = true
        assertEquals(3, HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).size)

        val removed = prefs.removeAppFromKioskScreen(
            packageName = "com.example.beta",
            visiblePackagesSnapshot = sampleApps.map { it.packageName }
        )
        assertTrue(removed)
        assertFalse(prefs.allowAllApps)

        val remainingIds = HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).map { it.id }
        assertEquals(listOf("com.example.alpha", "com.example.gamma"), remainingIds)
    }

    @Test
    fun `clearAllowedPackagesForScope removes every app cleanly`() {
        prefs.allowAllApps = true
        assertEquals(3, HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).size)

        prefs.clearAllowedPackagesForScope(weekend = false)
        assertFalse(prefs.allowAllApps)
        assertTrue(HomeItemsReorderDialog.buildOrderedItems(prefs, sampleApps).isEmpty())
    }
}
