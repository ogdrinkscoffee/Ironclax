package com.kiosk.launcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskUpdateResetter
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.ui.AppearanceController
import com.kiosk.launcher.ui.KioskLauncherActivity
import com.kiosk.launcher.ui.KioskLockScreenActivity

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val prefs = KioskPreferences(context)
        val policy = DevicePolicyHelper(context)
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (!KioskUpdateResetter.wasResetInCurrentProcess()) {
                runCatching {
                    KioskUpdateResetter.performReset(context, prefs, policy)
                    AppearanceController.applyAll(prefs)
                }
            }
            runCatching {
                if (!prefs.migrateKioskState(homeIsKiosk = policy.isDefaultLauncher).enabled) {
                    policy.clearHomeLauncher()
                }
            }
            runCatching { prefs.finishUpdateInstall() }
        }

        // Preferences live in credential-encrypted storage, which is unavailable during
        // direct boot. BOOT_COMPLETED fires after the first unlock; the guard covers
        // devices that still deliver it early.
        runCatching { policy.applyPolicy() }
        runCatching { ScreenLockService.sync(context) }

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
}
