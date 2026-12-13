package com.kiosk.launcher.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.KioskPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KioskEmergencyResetterTest {

    private lateinit var context: Context
    private lateinit var prefs: KioskPreferences
    private lateinit var dpm: DevicePolicyManager
    private lateinit var admin: ComponentName

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0).apply {
            @Suppress("DEPRECATION")
            versionCode = KioskEmergencyResetter.RESET_VERSION_CODE
            longVersionCode = KioskEmergencyResetter.RESET_VERSION_CODE.toLong()
        }
        shadowOf(context.packageManager).installPackage(pkgInfo)
        prefs = KioskPreferences(context)
        dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        admin = ComponentName(context, KioskDeviceAdminReceiver::class.java)
    }

    @Test
    fun performResetClearsWorkProfileOwnerAdminRestrictionsAndPrefsThenSchedulesUninstall() {
        val shadowDpm = shadowOf(dpm)
        shadowDpm.setActiveAdmin(admin)
        shadowDpm.setProfileOwner(admin)

        prefs.kioskEnabled = true
        prefs.setPin("987654")
        prefs.v204EmergencyResetCompleted = true

        assertTrue(dpm.isProfileOwnerApp(context.packageName))
        assertTrue(dpm.isAdminActive(admin))
        assertTrue(KioskEmergencyResetter.shouldPerformEmergencyReset(context, prefs))

        KioskEmergencyResetter.performReset(context, prefs)

        assertFalse(dpm.isProfileOwnerApp(context.packageName))
        assertFalse(dpm.isAdminActive(admin))
        assertFalse(prefs.kioskEnabled == true)
        assertTrue(prefs.v205EmergencyResetCompleted)
        assertTrue(prefs.pendingV205UninstallLaunch)
        assertEquals(KioskEmergencyResetter.RESET_VERSION_CODE, prefs.lastAppliedVersionCode)
        assertFalse(KioskEmergencyResetter.shouldPerformEmergencyReset(context, prefs))
    }

    @Test
    fun consumeAndLaunchUninstallIfPendingOpensActionDeleteOnce() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        prefs.pendingV205UninstallLaunch = true

        val launched = KioskEmergencyResetter.consumeAndLaunchUninstallIfPending(activity, prefs)
        assertTrue(launched)
        assertFalse(prefs.pendingV205UninstallLaunch)

        val started = shadowOf(activity).peekNextStartedActivity()
        assertNotNull(started)
        assertEquals(Intent.ACTION_DELETE, started.action)
        assertEquals("package:${activity.packageName}", started.dataString)

        val launchedAgain = KioskEmergencyResetter.consumeAndLaunchUninstallIfPending(activity, prefs)
        assertFalse(launchedAgain)
    }
}
