package com.kiosk.launcher.admin

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import com.kiosk.launcher.data.DirectBootPolicyMirror
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.recovery.KioskWatchdog
import com.kiosk.launcher.schedule.ScheduleAlarm
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.sync.CloudSyncManager
import com.kiosk.launcher.ui.AppearanceController

/**
 * Emergency reset mechanism for v2.0.4.
 * Clears Work Profile Admin (Profile Owner), Device Owner, Active Device Admin,
 * all UserManager restrictions, persistent Home launcher pins, lock-task packages,
 * uninstall blocks, and resets all local preferences.
 * This guarantees the user can immediately uninstall the APK from Android Settings.
 */
object KioskEmergencyResetter {

    const val RESET_VERSION_CODE = 24
    const val RESET_VERSION_NAME = "2.0.4"

    fun shouldPerformEmergencyReset(context: Context, prefs: KioskPreferences): Boolean {
        val currentCode = KioskUpdateResetter.installedVersionCode(context)
        return currentCode >= RESET_VERSION_CODE && !prefs.v204EmergencyResetCompleted
    }

    fun performReset(context: Context, prefs: KioskPreferences = KioskPreferences(context)) {
        val appContext = context.applicationContext
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = ComponentName(appContext, KioskDeviceAdminReceiver::class.java)

        // Cancel all background watchdogs and alarms
        AdminWindowExpiry.cancel(appContext)
        KioskWatchdog.sync(appContext, watch = false)
        ScheduleAlarm.cancel(appContext)

        if (dpm != null) {
            // 1. Release all user restrictions
            KioskRestrictions.allClearedRestrictionKeys().forEach { key ->
                runCatching { dpm.clearUserRestriction(admin, key) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS) }
                runCatching { dpm.setGlobalPrivateDnsModeOpportunistic(admin) }
            }

            // 2. Clear lock-task, system bars, keyguard, and apps control
            runCatching { dpm.setStatusBarDisabled(admin, false) }
            runCatching { dpm.setKeyguardDisabled(admin, false) }
            runCatching { dpm.setCameraDisabled(admin, false) }
            runCatching { dpm.setScreenCaptureDisabled(admin, false) }
            runCatching { dpm.setLockTaskPackages(admin, emptyArray()) }
            runCatching { dpm.clearPackagePersistentPreferredActivities(admin, appContext.packageName) }
            runCatching { dpm.setPackagesSuspended(admin, DevicePolicyHelper.UNSUPPORTED_BROWSERS, false) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { dpm.setUserControlDisabledPackages(admin, emptyList()) }
                runCatching { dpm.setAutoTimeEnabled(admin, false) }
            }

            // 3. Unblock uninstallation for all packages and this package
            runCatching { dpm.setUninstallBlocked(admin, appContext.packageName, false) }
            runCatching {
                appContext.packageManager.getInstalledPackages(0).forEach { pkg ->
                    runCatching { dpm.setUninstallBlocked(admin, pkg.packageName, false) }
                }
            }

            // 4. Clear Profile Owner (Work Profile Admin)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                if (runCatching { dpm.isProfileOwnerApp(appContext.packageName) }.getOrDefault(false)) {
                    runCatching { dpm.clearProfileOwner(admin) }
                }
            }

            // 5. Clear Device Owner if set
            if (runCatching { dpm.isDeviceOwnerApp(appContext.packageName) }.getOrDefault(false)) {
                @Suppress("DEPRECATION")
                runCatching { dpm.clearDeviceOwnerApp(appContext.packageName) }
            }

            // 6. Remove Active Admin
            if (runCatching { dpm.isAdminActive(admin) }.getOrDefault(false)) {
                @Suppress("DEPRECATION")
                runCatching { dpm.removeActiveAdmin(admin) }
            }
        }

        // 7. Sign out and wipe local caches & prefs
        runCatching { CloudSyncManager.getInstance(appContext).signOut() }
        KioskUpdateResetter.clearUpdateCaches(appContext)
        prefs.wipeAllData()
        prefs.kioskEnabled = false
        prefs.v204EmergencyResetCompleted = true
        prefs.setLastAppliedVersionCodeNow(RESET_VERSION_CODE)
        DirectBootPolicyMirror.syncFromPrefs(appContext, prefs)

        runCatching { ScreenLockService.sync(appContext) }
        runCatching { AppearanceController.applyAll(prefs) }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
