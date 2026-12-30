package com.kiosk.launcher.receiver

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.util.Log
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskDeviceAdminReceiver
import com.kiosk.launcher.admin.KioskUpdateResetter
import com.kiosk.launcher.data.DirectBootPolicyMirror
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.recovery.KioskHealthWorker
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.ui.AppearanceController
import com.kiosk.launcher.ui.KioskLauncherActivity
import com.kiosk.launcher.ui.KioskLockScreenActivity

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED || !isUserUnlocked(context)) {
            enforceDirectBootSafePolicy(context)
            return
        }

        val prefs = KioskPreferences(context)
        val policy = DevicePolicyHelper(context)
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching {
                KioskUpdateResetter.applyNonDestructiveUpdate(context, prefs)
                AppearanceController.applyOnAppStart(prefs)
            }.onFailure { Log.e(TAG, "Non-destructive update migration failed", it) }
            runCatching {
                if (!prefs.migrateKioskState(homeIsKiosk = policy.isDefaultLauncher).enabled) {
                    policy.clearHomeLauncher()
                }
            }.onFailure { Log.w(TAG, "Home launcher migration check failed", it) }
            runCatching { prefs.finishUpdateInstall() }
                .onFailure { Log.w(TAG, "finishUpdateInstall failed", it) }
        }

        runCatching { policy.applyPolicy() }
            .onFailure { Log.e(TAG, "applyPolicy failed on boot/update", it) }
        runCatching {
            if (prefs.appTimerPolicy().integrity.resuspendOnUpdateAndBoot) {
                com.kiosk.launcher.usage.AppTimerEnforcer.reconcileAndEnforce(context, "boot_or_update:$action")
            }
        }.onFailure { Log.e(TAG, "AppTimerEnforcer reconcile failed on boot/update", it) }
        runCatching { DirectBootPolicyMirror.syncFromPrefs(context, prefs) }
            .onFailure { Log.w(TAG, "DirectBootPolicyMirror sync failed", it) }
        runCatching { ScreenLockService.sync(context) }
            .onFailure { Log.w(TAG, "ScreenLockService sync failed", it) }
        runCatching { KioskHealthWorker.schedule(context) }
            .onFailure { Log.w(TAG, "KioskHealthWorker schedule failed", it) }
        runCatching { com.kiosk.launcher.selfimprovement.FocusReminderScheduler.rescheduleAll(context) }
            .onFailure { Log.w(TAG, "FocusReminderScheduler rescheduleAll failed", it) }

        // Bring the kiosk back to the front after a reboot or update, but only when the
        // kiosk is enabled and owns Home: an un-opted or turned-off install must not
        // pull itself to the front.
        val shouldForeground = runCatching { prefs.kioskEnabled == true && policy.isDefaultLauncher }
            .onFailure { Log.w(TAG, "Unable to evaluate kiosk foreground state", it) }
            .getOrDefault(false)
        if (shouldForeground) {
            if (runCatching { prefs.customLockScreenEnabled }
                    .onFailure { Log.w(TAG, "Unable to read customLockScreenEnabled", it) }
                    .getOrDefault(false)
            ) {
                runCatching { LockScreenController.onScreenOff(context) }
                    .onFailure { Log.w(TAG, "LockScreenController.onScreenOff failed", it) }
            }
            val launchFlags = if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_CLEAR_TASK
            } else {
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            runCatching {
                context.startActivity(
                    Intent(context, KioskLauncherActivity::class.java).addFlags(launchFlags)
                )
            }.onFailure { Log.e(TAG, "Failed to launch KioskLauncherActivity on boot", it) }
            if (runCatching { ScreenLockReceiver.shouldTrigger(context) }
                    .onFailure { Log.w(TAG, "ScreenLockReceiver.shouldTrigger failed", it) }
                    .getOrDefault(false)
            ) {
                KioskLockScreenActivity.launch(context)
            }
        }
    }

    private fun enforceDirectBootSafePolicy(context: Context) {
        val mirror = DirectBootPolicyMirror.readSnapshot(context)
        if (!mirror.kioskEnabled) return
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return
        val isOwner = runCatching { dpm.isDeviceOwnerApp(context.packageName) }
            .onFailure { Log.w(TAG, "Direct-boot isDeviceOwnerApp check failed", it) }
            .getOrDefault(false)
        if (!isOwner) return
        val admin = ComponentName(context, KioskDeviceAdminReceiver::class.java)
        runCatching {
            if (mirror.disallowSafeBoot) dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
            if (mirror.disallowFactoryReset) dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
        }.onFailure { Log.e(TAG, "Failed to enforce direct-boot restrictions", it) }
    }

    private fun isUserUnlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        val um = context.getSystemService(UserManager::class.java) ?: return true
        return runCatching { um.isUserUnlocked }
            .onFailure { Log.w(TAG, "isUserUnlocked check failed", it) }
            .getOrDefault(true)
    }

    private companion object {
        const val TAG = "BootCompletedReceiver"
    }
}
