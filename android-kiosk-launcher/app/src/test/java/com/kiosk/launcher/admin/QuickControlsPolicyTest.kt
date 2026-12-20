package com.kiosk.launcher.admin

import com.kiosk.launcher.admin.QuickControlsPolicy.ActionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickControlsPolicyTest {

    @Test
    fun adminLockRespectsTemporaryUnlockWindow() {
        assertTrue(QuickControlsPolicy.isLockActive(adminLocked = true, adminTemporarilyUnlocked = false))
        assertFalse(QuickControlsPolicy.isLockActive(adminLocked = true, adminTemporarilyUnlocked = true))
        assertFalse(QuickControlsPolicy.isLockActive(adminLocked = false, adminTemporarilyUnlocked = false))
    }

    @Test
    fun wifiActionEnforcesLockApiLevelAndLockTask() {
        assertEquals(
            ActionKind.BLOCKED_ADMIN_LOCK,
            QuickControlsPolicy.decideWifiAction(
                wifiLocked = true,
                adminTemporarilyUnlocked = false,
                sdkInt = 34,
                inLockTask = false,
                panelAllowedInLockTask = true
            )
        )
        assertEquals(
            ActionKind.TOGGLE_DIRECT,
            QuickControlsPolicy.decideWifiAction(
                wifiLocked = true,
                adminTemporarilyUnlocked = true,
                sdkInt = 28,
                inLockTask = false,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.BLOCKED_LOCK_TASK,
            QuickControlsPolicy.decideWifiAction(
                wifiLocked = false,
                adminTemporarilyUnlocked = false,
                sdkInt = 34,
                inLockTask = true,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.OPEN_PANEL,
            QuickControlsPolicy.decideWifiAction(
                wifiLocked = false,
                adminTemporarilyUnlocked = false,
                sdkInt = 34,
                inLockTask = true,
                panelAllowedInLockTask = true
            )
        )
    }

    @Test
    fun bluetoothActionChecksLockPermissionAndApi() {
        assertEquals(
            ActionKind.BLOCKED_ADMIN_LOCK,
            QuickControlsPolicy.decideBluetoothAction(
                bluetoothLocked = true,
                adminTemporarilyUnlocked = false,
                sdkInt = 34,
                hasConnectPermission = true,
                inLockTask = false,
                panelAllowedInLockTask = true
            )
        )
        assertEquals(
            ActionKind.REQUEST_PERMISSION,
            QuickControlsPolicy.decideBluetoothAction(
                bluetoothLocked = false,
                adminTemporarilyUnlocked = false,
                sdkInt = 31,
                hasConnectPermission = false,
                inLockTask = false,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.TOGGLE_DIRECT,
            QuickControlsPolicy.decideBluetoothAction(
                bluetoothLocked = false,
                adminTemporarilyUnlocked = false,
                sdkInt = 32,
                hasConnectPermission = true,
                inLockTask = false,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.OPEN_PANEL,
            QuickControlsPolicy.decideBluetoothAction(
                bluetoothLocked = false,
                adminTemporarilyUnlocked = false,
                sdkInt = 33,
                hasConnectPermission = true,
                inLockTask = false,
                panelAllowedInLockTask = false
            )
        )
    }

    @Test
    fun flashlightActionGuardsMissingHardwareAndCameraPolicy() {
        assertEquals(
            ActionKind.UNAVAILABLE,
            QuickControlsPolicy.decideFlashlightAction(
                hasFlash = false,
                cameraDisabled = false,
                adminTemporarilyUnlocked = false
            )
        )
        assertEquals(
            ActionKind.BLOCKED_ADMIN_LOCK,
            QuickControlsPolicy.decideFlashlightAction(
                hasFlash = true,
                cameraDisabled = true,
                adminTemporarilyUnlocked = false
            )
        )
        assertEquals(
            ActionKind.TOGGLE_DIRECT,
            QuickControlsPolicy.decideFlashlightAction(
                hasFlash = true,
                cameraDisabled = true,
                adminTemporarilyUnlocked = true
            )
        )
    }

    @Test
    fun locationAndPanelActionsRespectDeviceOwnerAndLockTask() {
        assertEquals(
            ActionKind.TOGGLE_DIRECT,
            QuickControlsPolicy.decideLocationAction(
                isDeviceOwner = true,
                sdkInt = 30,
                inLockTask = true,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.BLOCKED_LOCK_TASK,
            QuickControlsPolicy.decideLocationAction(
                isDeviceOwner = false,
                sdkInt = 34,
                inLockTask = true,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.UNAVAILABLE,
            QuickControlsPolicy.decidePanelAction(
                inLockTask = false,
                panelResolved = false,
                panelAllowedInLockTask = true
            )
        )
        assertEquals(
            ActionKind.BLOCKED_LOCK_TASK,
            QuickControlsPolicy.decidePanelAction(
                inLockTask = true,
                panelResolved = true,
                panelAllowedInLockTask = false
            )
        )
        assertEquals(
            ActionKind.OPEN_PANEL,
            QuickControlsPolicy.decidePanelAction(
                inLockTask = false,
                panelResolved = true,
                panelAllowedInLockTask = false
            )
        )
    }

    @Test
    fun rotationAndDndRequirePermissionBeforeDirectToggle() {
        assertEquals(ActionKind.TOGGLE_DIRECT, QuickControlsPolicy.decideRotationAction(canWriteSettings = true))
        assertEquals(ActionKind.REQUEST_PERMISSION, QuickControlsPolicy.decideRotationAction(canWriteSettings = false))
        assertEquals(ActionKind.TOGGLE_DIRECT, QuickControlsPolicy.decideDndAction(hasPolicyAccess = true))
        assertEquals(ActionKind.REQUEST_PERMISSION, QuickControlsPolicy.decideDndAction(hasPolicyAccess = false))
    }

    @Test
    fun brightnessVolumeAndSsidConversionsStayClampedAndClean() {
        assertEquals(QuickControlsPolicy.MIN_WINDOW_BRIGHTNESS, QuickControlsPolicy.brightnessProgressToWindowFloat(-10), 0.0001f)
        assertEquals(1f, QuickControlsPolicy.brightnessProgressToWindowFloat(999), 0.0001f)
        assertEquals(0, QuickControlsPolicy.windowFloatToBrightnessProgress(Float.NaN))
        assertEquals(0, QuickControlsPolicy.windowFloatToBrightnessProgress(-1f))
        assertEquals(255, QuickControlsPolicy.windowFloatToBrightnessProgress(1.5f))

        assertEquals(0, QuickControlsPolicy.clampVolume(-3, 15))
        assertEquals(15, QuickControlsPolicy.clampVolume(40, 15))
        assertEquals(0, QuickControlsPolicy.clampVolume(5, 0))

        assertNull(QuickControlsPolicy.sanitizeSsid(null))
        assertNull(QuickControlsPolicy.sanitizeSsid("\"<unknown ssid>\""))
        assertNull(QuickControlsPolicy.sanitizeSsid("0x"))
        assertEquals("HomeWifi", QuickControlsPolicy.sanitizeSsid(" \"HomeWifi\" "))
    }
}
