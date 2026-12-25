package com.kiosk.launcher.admin

import android.app.Activity
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.kiosk.launcher.data.DirectBootPolicyMirror
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.ui.AppearanceController

/**
 * Resets all locally persisted Ironclax OS app data and active kiosk enforcement
 * while preserving Android Device Owner status so the device can be reconfigured
 * cleanly without reprovisioning via adb or factory reset.
 */
object KioskAppDataResetter {

    fun resetAllPreservingDeviceOwner(
        context: Context,
        prefs: KioskPreferences = KioskPreferences(context),
        policy: DevicePolicyHelper = DevicePolicyHelper(context),
        versionCode: Int = KioskUpdateResetter.installedVersionCode(context)
    ) {
        if (context is Activity && policy.isInLockTaskMode()) {
            policy.stopKiosk(context)
        }

        // Release active restrictions, lock-task packages, Private DNS lock, uninstall blocks,
        // recovery/schedule/admin-window alarms, and the persistent Home pin — without
        // relinquishing Device Owner.
        policy.resetEnforcedStateBeforePrefsWipe()
        policy.clearHomeLauncher()

        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
        }
        KioskUpdateResetter.clearUpdateCaches(context)

        runCatching { com.kiosk.launcher.sync.CloudSyncManager.signOut(context) }
        prefs.wipeAllData()
        // Explicitly keep kiosk mode off so KioskActivation never re-enables automatically
        // if another launcher isn't immediately chosen.
        prefs.kioskEnabled = false
        if (versionCode > 0) {
            prefs.setLastAppliedVersionCodeNow(versionCode)
        }
        DirectBootPolicyMirror.syncFromPrefs(context, prefs)
        com.kiosk.launcher.data.InstalledAppsRepository.invalidateCache()
        com.kiosk.launcher.ui.AppIconRenderer.clearCache()

        runCatching { ScreenLockService.sync(context) }
        runCatching { AppearanceController.applyAll(prefs) }
    }
}
