package com.kiosk.launcher.admin

import kotlin.math.roundToInt

/**
 * Pure decision rules and value conversions for the in-kiosk Quick Controls panel.
 * Kept free of Android framework classes so every lock, permission, and clamping edge case
 * can be unit-tested on the plain JVM.
 */
object QuickControlsPolicy {

    const val ANDROID_Q_API = 29
    const val ANDROID_R_API = 30
    const val ANDROID_S_API = 31
    const val ANDROID_TIRAMISU_API = 33
    const val MAX_BRIGHTNESS = 255
    const val MIN_WINDOW_BRIGHTNESS = 0.05f

    enum class ActionKind {
        TOGGLE_DIRECT,
        OPEN_PANEL,
        REQUEST_PERMISSION,
        BLOCKED_ADMIN_LOCK,
        BLOCKED_LOCK_TASK,
        UNAVAILABLE
    }

    fun isLockActive(adminLocked: Boolean, adminTemporarilyUnlocked: Boolean): Boolean =
        adminLocked && !adminTemporarilyUnlocked

    fun decideWifiAction(
        wifiLocked: Boolean,
        adminTemporarilyUnlocked: Boolean,
        sdkInt: Int,
        inLockTask: Boolean,
        panelAllowedInLockTask: Boolean
    ): ActionKind = when {
        isLockActive(wifiLocked, adminTemporarilyUnlocked) -> ActionKind.BLOCKED_ADMIN_LOCK
        sdkInt < ANDROID_Q_API -> ActionKind.TOGGLE_DIRECT
        inLockTask && !panelAllowedInLockTask -> ActionKind.BLOCKED_LOCK_TASK
        else -> ActionKind.OPEN_PANEL
    }

    fun decideBluetoothAction(
        bluetoothLocked: Boolean,
        adminTemporarilyUnlocked: Boolean,
        sdkInt: Int,
        hasConnectPermission: Boolean,
        inLockTask: Boolean,
        panelAllowedInLockTask: Boolean
    ): ActionKind = when {
        isLockActive(bluetoothLocked, adminTemporarilyUnlocked) -> ActionKind.BLOCKED_ADMIN_LOCK
        sdkInt >= ANDROID_S_API && !hasConnectPermission -> ActionKind.REQUEST_PERMISSION
        sdkInt < ANDROID_TIRAMISU_API -> ActionKind.TOGGLE_DIRECT
        inLockTask && !panelAllowedInLockTask -> ActionKind.BLOCKED_LOCK_TASK
        else -> ActionKind.OPEN_PANEL
    }

    fun decideFlashlightAction(
        hasFlash: Boolean,
        cameraDisabled: Boolean,
        adminTemporarilyUnlocked: Boolean
    ): ActionKind = when {
        !hasFlash -> ActionKind.UNAVAILABLE
        isLockActive(cameraDisabled, adminTemporarilyUnlocked) -> ActionKind.BLOCKED_ADMIN_LOCK
        else -> ActionKind.TOGGLE_DIRECT
    }

    fun decideRotationAction(canWriteSettings: Boolean): ActionKind =
        if (canWriteSettings) ActionKind.TOGGLE_DIRECT else ActionKind.REQUEST_PERMISSION

    fun decideDndAction(hasPolicyAccess: Boolean): ActionKind =
        if (hasPolicyAccess) ActionKind.TOGGLE_DIRECT else ActionKind.REQUEST_PERMISSION

    fun decideLocationAction(
        isDeviceOwner: Boolean,
        sdkInt: Int,
        inLockTask: Boolean,
        panelAllowedInLockTask: Boolean
    ): ActionKind = when {
        isDeviceOwner && sdkInt >= ANDROID_R_API -> ActionKind.TOGGLE_DIRECT
        inLockTask && !panelAllowedInLockTask -> ActionKind.BLOCKED_LOCK_TASK
        else -> ActionKind.OPEN_PANEL
    }

    fun decidePanelAction(
        inLockTask: Boolean,
        panelResolved: Boolean,
        panelAllowedInLockTask: Boolean
    ): ActionKind = when {
        !panelResolved -> ActionKind.UNAVAILABLE
        inLockTask && !panelAllowedInLockTask -> ActionKind.BLOCKED_LOCK_TASK
        else -> ActionKind.OPEN_PANEL
    }

    fun brightnessProgressToWindowFloat(progress: Int): Float {
        val clamped = progress.coerceIn(0, MAX_BRIGHTNESS)
        val fraction = clamped.toFloat() / MAX_BRIGHTNESS.toFloat()
        return (MIN_WINDOW_BRIGHTNESS + (1f - MIN_WINDOW_BRIGHTNESS) * fraction)
            .coerceIn(MIN_WINDOW_BRIGHTNESS, 1f)
    }

    fun windowFloatToBrightnessProgress(windowValue: Float): Int {
        if (!windowValue.isFinite() || windowValue <= 0f) return 0
        return (windowValue.coerceIn(0f, 1f) * MAX_BRIGHTNESS).roundToInt().coerceIn(0, MAX_BRIGHTNESS)
    }

    fun clampVolume(target: Int, maxVolume: Int): Int {
        if (maxVolume <= 0) return 0
        return target.coerceIn(0, maxVolume)
    }

    fun sanitizeSsid(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim().removePrefix("\"").removeSuffix("\"").trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.equals("<unknown ssid>", ignoreCase = true)) return null
        if (trimmed.equals("0x", ignoreCase = true)) return null
        return trimmed
    }
}
