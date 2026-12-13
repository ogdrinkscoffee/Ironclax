package com.kiosk.launcher.admin

import android.content.Context
import android.os.Build
import com.kiosk.launcher.data.KioskPreferences

/**
 * Handles post-update housekeeping whenever a newer APK is installed.
 * Preserves all persisted preferences, PINs, allowlists, schedules, browser storage,
 * and self-improvement data, removing only stale downloaded APK installer artifacts.
 */
object KioskUpdateResetter {

    fun installedVersionCode(context: Context): Int = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }.getOrDefault(0)

    /**
     * Preserves all persisted preferences and OS-level kiosk state, deletes only stale
     * downloaded APK installer artifacts, and records [newVersionCode].
     */
    fun applyNonDestructiveUpdate(
        context: Context,
        prefs: KioskPreferences = KioskPreferences(context),
        newVersionCode: Int = installedVersionCode(context)
    ) {
        clearUpdateCaches(context)
        prefs.pendingV205UninstallLaunch = false
        prefs.setLastAppliedVersionCodeNow(newVersionCode)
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
    }
}
