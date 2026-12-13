package com.kiosk.launcher.receiver

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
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
            if (com.kiosk.launcher.admin.KioskEmergencyResetter.shouldPerformEmergencyReset(context, prefs)) {
                runCatching {
                    com.kiosk.launcher.admin.KioskEmergencyResetter.performReset(context, prefs)
                }
            } else {
                runCatching {
                    KioskUpdateResetter.applyNonDestructiveUpdate(context, prefs)
                    AppearanceController.applyOnAppStart(prefs)
                }
            }
            runCatching {
                if (!prefs.migrateKioskState(homeIsKiosk = policy.isDefaultLauncher).enabled) {
                    policy.clearHomeLauncher()
                }
            }
            runCatching { prefs.finishUpdateInstall() }
        }

        runCatching { policy.applyPolicy() }
        runCatching { DirectBootPolicyMirror.syncFromPrefs(context, prefs) }
        runCatching { ScreenLockService.sync(context) }
        if (!prefs.v205EmergencyResetCompleted) {
            runCatching { KioskHealthWorker.schedule(context) }
        }

        // Bring the kiosk back to the front after a reboot or update, but only when the
        // kiosk is enabled and owns Home: an un-opted or turned-off install must not
        // pull itself to the front.
        if (runCatching { prefs.kioskEnabled == true && policy.isDefaultLauncher }.getOrDefault(false)) {
            if (runCatching { prefs.customLockScreenEnabled }.getOrDefault(false)) {
                runCatching { LockScreenController.onScreenOff(context) }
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
            }
            if (runCatching { ScreenLockReceiver.shouldTrigger(context) }.getOrDefault(false)) {
                KioskLockScreenActivity.launch(context)
            }
        }
    }

    private fun enforceDirectBootSafePolicy(context: Context) {
        val mirror = DirectBootPolicyMirror.readSnapshot(context)
        if (!mirror.kioskEnabled) return
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return
        if (!runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false)) return
        val admin = ComponentName(context, KioskDeviceAdminReceiver::class.java)
        runCatching {
            if (mirror.disallowSafeBoot) dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
            if (mirror.disallowFactoryReset) dpm.addUserRestriction(admin, UserManager.DISALLOW_FACTORY_RESET)
        }
    }

    private fun isUserUnlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        val um = context.getSystemService(UserManager::class.java) ?: return true
        return runCatching { um.isUserUnlocked }.getOrDefault(true)
    }
}
