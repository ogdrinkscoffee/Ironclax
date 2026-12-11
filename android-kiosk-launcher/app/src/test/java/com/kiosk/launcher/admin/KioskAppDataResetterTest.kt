package com.kiosk.launcher.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KioskAppDataResetterTest {

    private lateinit var context: Context
    private lateinit var prefs: KioskPreferences
    private lateinit var dpm: DevicePolicyManager
    private lateinit var admin: ComponentName

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = KioskPreferences(context)
        dpm = context.getSystemService(DevicePolicyManager::class.java)
        admin = ComponentName(context, KioskDeviceAdminReceiver::class.java)
    }

    @Test
    fun resetAllPreservingDeviceOwnerClearsAppDataAndReleasesKioskWhileKeepingOwner() {
        shadowOf(dpm).setDeviceOwner(admin)
        assertTrue(dpm.isDeviceOwnerApp(context.packageName))

        dpm.setLockTaskPackages(admin, arrayOf(context.packageName, "com.example.allowed"))
        dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)

        // Populate every major subsystem of local app data
        prefs.setPin("987654321")
        prefs.setAppAccessPin("4444")
        prefs.setLockPasscode("5555")
        prefs.kioskEnabled = true
        prefs.kioskMode = KioskPreferences.MODE_SINGLE
        prefs.allowAllApps = true
        prefs.setAppAllowed("com.example.allowed", true)
        prefs.saveFolders(listOf(com.kiosk.launcher.data.KioskFolder("f1", "Tools", listOf("com.example.allowed"))))
        prefs.scheduleEnabled = true
        prefs.scheduleWindows = "09:00-17:00"
        prefs.customLockScreenEnabled = true
        prefs.startDigitalDetox(durationMinutes = 60, nowMs = System.currentTimeMillis())
        prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_CUSTOM
        prefs.privateDnsHost = "dns.custom.example"
        prefs.cloudLastSyncAtMs = 999_999L

        val repo = SelfImprovementRepository(context)
        repo.addHabit("Focus Sprint")
        repo.addTask("Inbox zero")

        val staleApk = File(context.cacheDir, "IronclaxOS-17.apk").apply { writeText("apk-bytes") }
        val policy = DevicePolicyHelper(context, prefs)

        KioskAppDataResetter.resetAllPreservingDeviceOwner(
            context = context,
            prefs = prefs,
            policy = policy,
            versionCode = 17
        )

        // Device Owner remains saved!
        assertTrue(policy.isDeviceOwner)
        assertTrue(dpm.isDeviceOwnerApp(context.packageName))

        // Active kiosk restrictions & lock task packages are cleared
        assertTrue(dpm.getLockTaskPackages(admin).isEmpty())
        assertFalse(shadowOf(dpm).hasUserRestriction(UserManager.DISALLOW_SAFE_BOOT))

        // Persisted app state is completely wiped and reset cleanly
        assertFalse(prefs.checkPin("987654321"))
        assertTrue(prefs.checkPin(KioskPreferences.DEFAULT_PIN))
        assertFalse(prefs.hasAppAccessPin())
        assertFalse(prefs.hasLockPasscode())
        assertFalse(prefs.kioskEnabled)
        assertEquals(KioskPreferences.MODE_MULTI, prefs.kioskMode)
        assertFalse(prefs.allowAllApps)
        assertTrue(prefs.allowedPackages().isEmpty())
        assertTrue(prefs.folders().isEmpty())
        assertFalse(prefs.scheduleEnabled)
        assertFalse(prefs.customLockScreenEnabled)
        assertFalse(prefs.isDigitalDetoxActive())
        assertEquals(0L, prefs.cloudLastSyncAtMs)
        assertEquals(17, prefs.lastAppliedVersionCode)

        // Self-improvement logs & stale update artifacts are erased
        assertTrue(repo.habits().isEmpty())
        assertTrue(repo.tasks().isEmpty())
        assertFalse(staleApk.exists())
    }
}
