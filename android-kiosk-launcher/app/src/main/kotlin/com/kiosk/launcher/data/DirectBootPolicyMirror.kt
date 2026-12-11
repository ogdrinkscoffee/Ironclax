package com.kiosk.launcher.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

/**
 * Mirrors minimal boot-critical kiosk state into Device-Protected Storage (Direct Boot)
 * so [com.kiosk.launcher.receiver.BootCompletedReceiver] and
 * [com.kiosk.launcher.admin.KioskDeviceAdminReceiver] can read kiosk opt-in and lock flags
 * on [android.content.Intent.ACTION_LOCKED_BOOT_COMPLETED] before the user unlocks Credential-Encrypted storage.
 */
object DirectBootPolicyMirror {

    private const val PREF_NAME = "kiosk_direct_boot_mirror"
    private const val KEY_KIOSK_ENABLED = "db_kiosk_enabled"
    private const val KEY_CUSTOM_LOCK = "db_custom_lock_screen"
    private const val KEY_LOCK_PENDING = "db_lock_pending"
    private const val KEY_SAFE_BOOT = "db_disallow_safe_boot"
    private const val KEY_FACTORY_RESET = "db_disallow_factory_reset"

    data class Snapshot(
        val kioskEnabled: Boolean,
        val customLockScreenEnabled: Boolean,
        val lockScreenPending: Boolean,
        val disallowSafeBoot: Boolean,
        val disallowFactoryReset: Boolean
    )

    private fun mirrorPrefs(context: Context): SharedPreferences {
        val target = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.applicationContext.createDeviceProtectedStorageContext()
        } else {
            context.applicationContext
        }
        return target.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    fun syncFromPrefs(context: Context, prefs: KioskPreferences) {
        runCatching {
            mirrorPrefs(context).edit()
                .putBoolean(KEY_KIOSK_ENABLED, prefs.kioskEnabled == true)
                .putBoolean(KEY_CUSTOM_LOCK, prefs.customLockScreenEnabled)
                .putBoolean(KEY_LOCK_PENDING, prefs.lockScreenPending)
                .putBoolean(KEY_SAFE_BOOT, prefs.disallowSafeBoot)
                .putBoolean(KEY_FACTORY_RESET, prefs.disallowFactoryReset)
                .apply()
        }
    }

    fun readSnapshot(context: Context): Snapshot = runCatching {
        val p = mirrorPrefs(context)
        Snapshot(
            kioskEnabled = p.getBoolean(KEY_KIOSK_ENABLED, false),
            customLockScreenEnabled = p.getBoolean(KEY_CUSTOM_LOCK, false),
            lockScreenPending = p.getBoolean(KEY_LOCK_PENDING, false),
            disallowSafeBoot = p.getBoolean(KEY_SAFE_BOOT, true),
            disallowFactoryReset = p.getBoolean(KEY_FACTORY_RESET, true)
        )
    }.getOrDefault(
        Snapshot(
            kioskEnabled = false,
            customLockScreenEnabled = false,
            lockScreenPending = false,
            disallowSafeBoot = true,
            disallowFactoryReset = true
        )
    )
}
