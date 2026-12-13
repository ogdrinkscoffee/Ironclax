package com.kiosk.launcher.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.widget.Toast
import com.kiosk.launcher.data.DirectBootPolicyMirror
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.recovery.KioskHealthWorker
import com.kiosk.launcher.recovery.KioskWatchdog
import com.kiosk.launcher.schedule.ScheduleAlarm
import com.kiosk.launcher.service.KioskDnsVpnService
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.sync.CloudSyncManager
import com.kiosk.launcher.ui.AppearanceController

/**
 * Emergency reset mechanism for v2.0.5.
 * Clears Work Profile Admin (Profile Owner), Device Owner, Active Device Admin,
 * parent profile restrictions, Always-On VPN, all UserManager restrictions,
 * persistent Home launcher pins, lock-task packages, suspended apps, uninstall blocks,
 * background workers/services, and wipes all local preferences so the app can immediately
 * launch Android's Uninstall prompt.
 */
object KioskEmergencyResetter {

    const val RESET_VERSION_CODE = 25
    const val RESET_VERSION_NAME = "2.0.5"

    fun shouldPerformEmergencyReset(context: Context, prefs: KioskPreferences): Boolean {
        val currentCode = KioskUpdateResetter.installedVersionCode(context)
        return currentCode >= RESET_VERSION_CODE && !prefs.v205EmergencyResetCompleted
    }

    @Synchronized
    fun performReset(context: Context, prefs: KioskPreferences = KioskPreferences(context)) {
        if (prefs.v205EmergencyResetCompleted) return
        val appContext = context.applicationContext
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = ComponentName(appContext, KioskDeviceAdminReceiver::class.java)

        // Cancel all background watchdogs, periodic workers, and alarms
        AdminWindowExpiry.cancel(appContext)
        KioskWatchdog.sync(appContext, watch = false)
        ScheduleAlarm.cancel(appContext)
        KioskHealthWorker.cancel(appContext)
        runCatching { appContext.stopService(Intent(appContext, ScreenLockService::class.java)) }
        runCatching { appContext.stopService(Intent(appContext, KioskDnsVpnService::class.java)) }

        if (dpm != null) {
            val extraRestrictionKeys = buildList {
                addAll(KioskRestrictions.allClearedRestrictionKeys())
                add(UserManager.DISALLOW_UNINSTALL_APPS)
                add(UserManager.DISALLOW_APPS_CONTROL)
                add(UserManager.DISALLOW_CONFIG_VPN)
                add(UserManager.DISALLOW_REMOVE_MANAGED_PROFILE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
                }
            }.distinct()

            // Clear parent profile restrictions first if running inside an org-owned Work Profile
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                runCatching { dpm.isProfileOwnerApp(appContext.packageName) }.getOrDefault(false)
            ) {
                val parentDpm = runCatching { dpm.getParentProfileInstance(admin) }.getOrNull()
                if (parentDpm != null) {
                    extraRestrictionKeys.forEach { key ->
                        runCatching { parentDpm.clearUserRestriction(admin, key) }
                    }
                    runCatching { parentDpm.setKeyguardDisabled(admin, false) }
                    runCatching { parentDpm.setCameraDisabled(admin, false) }
                    runCatching { parentDpm.setScreenCaptureDisabled(admin, false) }
                }
            }

            // 1. Release all user restrictions on this profile/device
            extraRestrictionKeys.forEach { key ->
                runCatching { dpm.clearUserRestriction(admin, key) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { dpm.setGlobalPrivateDnsModeOpportunistic(admin) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { dpm.setAlwaysOnVpnPackage(admin, null, false) }
            }

            // 2. Clear lock-task, system bars, keyguard, and app control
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
            } else {
                @Suppress("DEPRECATION")
                runCatching { dpm.setAutoTimeRequired(admin, false) }
            }

            // 3. Unblock uninstalls and unsuspend all installed packages + self
            runCatching { dpm.setUninstallBlocked(admin, appContext.packageName, false) }
            val installedPkgs = runCatching {
                appContext.packageManager.getInstalledPackages(0).map { it.packageName }
            }.getOrDefault(emptyList())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && installedPkgs.isNotEmpty()) {
                runCatching { dpm.setPackagesSuspended(admin, installedPkgs.toTypedArray(), false) }
            }
            installedPkgs.forEach { pkg ->
                runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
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

        // 7. Sign out and wipe all local caches, Direct Boot mirror, and prefs
        runCatching { CloudSyncManager.getInstance(appContext).signOut() }
        KioskUpdateResetter.clearUpdateCaches(appContext)
        prefs.wipeAllData()
        prefs.kioskEnabled = false
        prefs.hasCompletedOnboarding = true
        prefs.v204EmergencyResetCompleted = true
        prefs.v205EmergencyResetCompleted = true
        prefs.pendingV205UninstallLaunch = true
        prefs.setLastAppliedVersionCodeNow(RESET_VERSION_CODE)
        DirectBootPolicyMirror.syncFromPrefs(appContext, prefs)

        runCatching { ScreenLockService.sync(appContext) }
        runCatching { appContext.stopService(Intent(appContext, KioskDnsVpnService::class.java)) }
        runCatching { AppearanceController.applyAll(prefs) }
    }

    /**
     * Consumes the one-shot uninstall trigger written by [performReset] and immediately opens
     * Android's Uninstall prompt (falling back to App Info Settings if blocked or unresolved).
     */
    fun consumeAndLaunchUninstallIfPending(
        activity: Activity,
        prefs: KioskPreferences = KioskPreferences(activity)
    ): Boolean {
        if (!prefs.pendingV205UninstallLaunch) return false
        prefs.pendingV205UninstallLaunch = false

        val dpm = activity.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = ComponentName(activity, KioskDeviceAdminReceiver::class.java)
        val stillProfileOwner = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP &&
            runCatching { dpm?.isProfileOwnerApp(activity.packageName) == true }.getOrDefault(false)
        val stillDeviceOwner =
            runCatching { dpm?.isDeviceOwnerApp(activity.packageName) == true }.getOrDefault(false)
        val stillAdminActive =
            runCatching { dpm?.isAdminActive(admin) == true }.getOrDefault(false)

        if (stillProfileOwner || stillDeviceOwner || stillAdminActive) {
            Toast.makeText(
                activity,
                "All locks reset. If Android disables Uninstall, remove Work Profile or Device Admin in Settings first.",
                Toast.LENGTH_LONG
            ).show()
            openAppDetailsSettings(activity)
            return true
        }

        val deleteIntent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:${activity.packageName}")
        }
        val launchedDelete = runCatching {
            activity.startActivity(deleteIntent)
            true
        }.getOrDefault(false)
        if (!launchedDelete) {
            openAppDetailsSettings(activity)
        }
        return true
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }
}

