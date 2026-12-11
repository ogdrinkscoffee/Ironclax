package com.kiosk.launcher.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import com.kiosk.launcher.data.DirectBootPolicyMirror
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.recovery.KioskHealthWorker

class KioskDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        if (isUserUnlocked(context)) {
            DevicePolicyHelper(context).applyPolicy()
            KioskHealthWorker.schedule(context)
        }
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        if (isUserUnlocked(context)) {
            DevicePolicyHelper(context).applyPolicy()
            KioskHealthWorker.schedule(context)
        }
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        if (isUserUnlocked(context)) {
            val prefs = KioskPreferences(context)
            prefs.kioskEnabled = false
            prefs.finishUpdateInstall()
            DirectBootPolicyMirror.syncFromPrefs(context, prefs)
        }
    }

    private fun isUserUnlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        val um = context.getSystemService(UserManager::class.java) ?: return true
        return runCatching { um.isUserUnlocked }.getOrDefault(true)
    }
}
