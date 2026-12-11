package com.kiosk.launcher.admin

import android.os.Build
import android.os.UserManager

/**
 * Computes the [UserManager] restrictions and hardware/UI locks enforced by Device Owner policy.
 *
 * Crucially separates explicit kiosk tamper guards from baseline device capabilities so core
 * system features (telephony, SMS, Google account sign-in, network configuration, and app
 * installs/updates when unlocked) are never silently auto-disabled unless opted in.
 */
object KioskRestrictions {

    data class Config(
        val disallowSafeBoot: Boolean,
        val disallowFactoryReset: Boolean,
        val disallowAddUser: Boolean,
        val disallowAppsControl: Boolean,
        val dateTimeLocked: Boolean,
        val usbLocked: Boolean,
        val wifiLocked: Boolean = false,
        val bluetoothLocked: Boolean = false,
        val adbLocked: Boolean = false,
        val unknownSourcesLocked: Boolean = false,
        val vpnConfigLocked: Boolean = false,
        val statusBarLocked: Boolean,
        val keyguardDisabled: Boolean,
        val cameraDisabled: Boolean,
        val screenCaptureDisabled: Boolean,
        val blockUnsupportedBrowsers: Boolean,
        val stayAwake: Boolean,
        val temporaryAdminUnlockActive: Boolean,
        val customLockScreenEnabled: Boolean = false
    )

    data class EnforcedState(
        val userRestrictions: Map<String, Boolean>,
        val statusBarDisabled: Boolean,
        val keyguardDisabled: Boolean,
        val cameraDisabled: Boolean,
        val screenCaptureDisabled: Boolean,
        val suspendUnsupportedBrowsers: Boolean,
        val blockPackageUninstalls: Boolean,
        val userControlDisabledForOwnPackage: Boolean,
        val autoTimeRequired: Boolean,
        val stayAwakeSetting: String
    )

    /**
     * Platform restrictions that must remain cleared during normal kiosk operation so
     * telephony, Google Services account flows, mobile connectivity, and standard installs are
     * never stranded by legacy policies or vendor defaults.
     */
    val BASELINE_CLEARED_RESTRICTIONS: List<String> = listOf(
        UserManager.DISALLOW_OUTGOING_CALLS,
        UserManager.DISALLOW_SMS,
        UserManager.DISALLOW_MODIFY_ACCOUNTS,
        UserManager.DISALLOW_INSTALL_APPS,
        UserManager.DISALLOW_UNINSTALL_APPS,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS,
        UserManager.DISALLOW_DATA_ROAMING
    )

    val MANAGED_RESTRICTIONS: List<String> = buildList {
        add(UserManager.DISALLOW_SAFE_BOOT)
        add(UserManager.DISALLOW_FACTORY_RESET)
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_APPS_CONTROL)
        add(UserManager.DISALLOW_CONFIG_DATE_TIME)
        add(UserManager.DISALLOW_USB_FILE_TRANSFER)
        add(UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA)
        add(UserManager.DISALLOW_CONFIG_WIFI)
        add(UserManager.DISALLOW_CONFIG_BLUETOOTH)
        add(UserManager.DISALLOW_DEBUGGING_FEATURES)
        add(UserManager.DISALLOW_CONFIG_VPN)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY)
        }
    }

    fun computeEnforced(config: Config, sdkInt: Int = Build.VERSION.SDK_INT): EnforcedState {
        val unlocked = config.temporaryAdminUnlockActive
        val restrictions = LinkedHashMap<String, Boolean>()

        // Ensure essential system capabilities are explicitly unlocked first.
        BASELINE_CLEARED_RESTRICTIONS.forEach { key ->
            restrictions[key] = false
        }

        restrictions[UserManager.DISALLOW_SAFE_BOOT] = config.disallowSafeBoot
        restrictions[UserManager.DISALLOW_FACTORY_RESET] = config.disallowFactoryReset
        restrictions[UserManager.DISALLOW_ADD_USER] = config.disallowAddUser
        restrictions[UserManager.DISALLOW_APPS_CONTROL] = config.disallowAppsControl && !unlocked
        restrictions[UserManager.DISALLOW_CONFIG_DATE_TIME] = config.dateTimeLocked && !unlocked
        restrictions[UserManager.DISALLOW_USB_FILE_TRANSFER] = config.usbLocked && !unlocked
        restrictions[UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA] = config.usbLocked && !unlocked
        restrictions[UserManager.DISALLOW_CONFIG_WIFI] = config.wifiLocked && !unlocked
        restrictions[UserManager.DISALLOW_CONFIG_BLUETOOTH] = config.bluetoothLocked && !unlocked
        restrictions[UserManager.DISALLOW_DEBUGGING_FEATURES] = config.adbLocked && !unlocked
        restrictions[UserManager.DISALLOW_CONFIG_VPN] = config.vpnConfigLocked && !unlocked
        if (sdkInt >= Build.VERSION_CODES.Q) {
            restrictions[UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY] =
                config.unknownSourcesLocked && !unlocked
        }

        return EnforcedState(
            userRestrictions = restrictions,
            statusBarDisabled = config.statusBarLocked && !unlocked,
            keyguardDisabled = config.keyguardDisabled || (config.customLockScreenEnabled && !unlocked),
            cameraDisabled = config.cameraDisabled,
            screenCaptureDisabled = config.screenCaptureDisabled && !unlocked,
            suspendUnsupportedBrowsers = config.blockUnsupportedBrowsers && !unlocked,
            blockPackageUninstalls = config.disallowAppsControl && !unlocked,
            userControlDisabledForOwnPackage = config.disallowAppsControl && !unlocked,
            autoTimeRequired = config.dateTimeLocked && !unlocked,
            stayAwakeSetting = if (config.stayAwake) "7" else "0"
        )
    }

    fun allClearedRestrictionKeys(): List<String> =
        (BASELINE_CLEARED_RESTRICTIONS + MANAGED_RESTRICTIONS).distinct()
}
