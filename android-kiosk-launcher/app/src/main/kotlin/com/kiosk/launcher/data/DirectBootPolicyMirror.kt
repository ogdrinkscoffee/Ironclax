package com.kiosk.launcher.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode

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
        try {
            val committed = mirrorPrefs(context).edit()
                .putBoolean(KEY_KIOSK_ENABLED, prefs.kioskEnabled == true)
                .putBoolean(KEY_CUSTOM_LOCK, prefs.customLockScreenEnabled)
                .putBoolean(KEY_LOCK_PENDING, prefs.lockScreenPending)
                .putBoolean(KEY_SAFE_BOOT, prefs.disallowSafeBoot)
                .putBoolean(KEY_FACTORY_RESET, prefs.disallowFactoryReset)
                .commit()
            if (!committed) {
                DiagnosticRingBuffer.recordError(
                    context,
                    AppFailure(
                        code = ErrorCode.STORAGE_FAILURE,
                        tag = DiagnosticRingBuffer.TAG_POLICY,
                        message = "DirectBoot mirror commit returned false"
                    )
                )
            }
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.STORAGE_FAILURE,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "DirectBoot mirror sync failed",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    fun readSnapshot(context: Context): Snapshot {
        return try {
            val p = mirrorPrefs(context)
            Snapshot(
                kioskEnabled = p.getBoolean(KEY_KIOSK_ENABLED, false),
                customLockScreenEnabled = p.getBoolean(KEY_CUSTOM_LOCK, false),
                lockScreenPending = p.getBoolean(KEY_LOCK_PENDING, false),
                disallowSafeBoot = p.getBoolean(KEY_SAFE_BOOT, true),
                disallowFactoryReset = p.getBoolean(KEY_FACTORY_RESET, true)
            )
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.STORAGE_FAILURE,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "DirectBoot mirror read failed; using safe defaults",
                    causeName = e.javaClass.simpleName
                )
            )
            Snapshot(
                kioskEnabled = false,
                customLockScreenEnabled = false,
                lockScreenPending = false,
                disallowSafeBoot = true,
                disallowFactoryReset = true
            )
        }
    }
}
