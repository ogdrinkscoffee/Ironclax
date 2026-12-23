package com.kiosk.launcher.ui

import android.app.admin.DevicePolicyManager
import android.content.Context
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.service.KioskGuardAccessibilityService

/**
 * Turns the screen off / locks the device using the strongest available mechanism:
 * 1. Device Admin / Owner `lockNow()`
 * 2. Accessibility Service `GLOBAL_ACTION_LOCK_SCREEN` (Android 9+)
 * 3. Falls back cleanly to launching the Ironclax custom lock screen directly.
 */
object ScreenLockHelper {

    fun lockNow(context: Context, prefs: KioskPreferences, policy: DevicePolicyHelper): Boolean {
        if (prefs.customLockScreenEnabled) {
            prefs.lockScreenPending = true
        }
        if (policy.isAdminActive) {
            val locked = runCatching {
                val dpm = context.getSystemService(DevicePolicyManager::class.java)
                dpm?.lockNow()
                true
            }.getOrDefault(false)
            if (locked) return true
        }
        if (KioskGuardAccessibilityService.requestLockScreen()) {
            return true
        }
        if (prefs.customLockScreenEnabled) {
            KioskLockScreenActivity.launch(context)
            return true
        }
        return false
    }
}
