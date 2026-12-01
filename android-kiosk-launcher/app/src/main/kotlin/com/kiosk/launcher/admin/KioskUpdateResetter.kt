package com.kiosk.launcher.admin

import android.content.Context
import android.os.Build
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.annotation.VisibleForTesting
import com.kiosk.launcher.data.KioskPreferences

/**
 * Performs a clean kiosk state reset whenever an updated APK is applied so new defaults,
 * policies, UI options, and fixes take effect immediately without inheriting stale overrides
 * from earlier builds. Preserves Device Owner status and explicit kiosk opt-in continuity
 * so an active kiosk smoothly re-enforces fresh defaults on the updated version.
 */
object KioskUpdateResetter {

    @Volatile
    private var resetPerformedInProcess = false

    fun wasResetInCurrentProcess(): Boolean = resetPerformedInProcess

    @VisibleForTesting
    internal fun clearProcessResetFlagForTest() {
        resetPerformedInProcess = false
    }

    fun installedVersionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }.getOrDefault(0)

    fun installedVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "?"

    /**
     * Releases OS-level device-owner locks and alarms before wiping persisted preferences,
     * deletes cached update APKs and browser data, writes the new version marker, and logs
     * the reset event so new update defaults are enforced cleanly.
     */
    fun performReset(
        context: Context,
        prefs: KioskPreferences = KioskPreferences(context),
        policy: DevicePolicyHelper = DevicePolicyHelper(context),
        newVersionCode: Int = installedVersionCode(context),
        newVersionName: String = installedVersionName(context)
    ) {
        val preservedKioskEnabled = prefs.kioskEnabled
        runCatching { policy.resetEnforcedStateBeforePrefsWipe() }
        prefs.clearAllForUpdate(
            versionCode = newVersionCode,
            preservedKioskEnabled = preservedKioskEnabled
        )
        clearUpdateCaches(context)
        resetPerformedInProcess = true
        val label = if (newVersionName.isNotBlank() && newVersionName != "?") {
            "Kiosk reset to defaults for update v${newVersionName.trim()} ($newVersionCode)"
        } else {
            "Kiosk reset to defaults for update ($newVersionCode)"
        }
        prefs.logPolicy(label)
    }

    fun clearUpdateCaches(context: Context) {
        listOfNotNull(context.cacheDir, context.filesDir).forEach { dir ->
            runCatching {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && KioskUpdateResetPolicy.isStaleUpdateArtifact(file.name)) {
                        file.delete()
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            runCatching {
                WebStorage.getInstance().deleteAllData()
            }
        }
    }
}
