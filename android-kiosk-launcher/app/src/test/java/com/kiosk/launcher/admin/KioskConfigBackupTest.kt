package com.kiosk.launcher.admin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KioskConfigBackupTest {

    @Test
    fun exportAndImportRoundTripsNonSecretSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = KioskPreferences(context)
        assertEquals(KioskNetworkPolicy.DNS_MODE_CLEANBROWSING, source.privateDnsMode)
        source.setPin("9988")
        source.wifiLocked = true
        source.bluetoothLocked = true
        source.adbLocked = true
        source.privateDnsMode = KioskNetworkPolicy.DNS_MODE_CUSTOM
        source.privateDnsHost = "dns.quad9.net"
        source.screenTimeoutMs = 300_000L
        source.lockClockStyle = LockScreenConfig.LockClockStyle.RETRO.id
        assertTrue(source.holdToRemoveApps)
        source.holdToRemoveApps = false
        assertFalse(source.blockAllInAppBrowsers)
        assertFalse(source.blockPasswordClipboard)
        source.blockAllInAppBrowsers = true
        source.blockPasswordClipboard = true
        source.setInAppBrowserWhitelist(listOf("com.Slack", "org.wikipedia"))
        source.themeMode = AppearancePolicy.THEME_LIGHT
        source.appLocale = AppearancePolicy.LOCALE_AR
        source.buttonStyle = AppearancePolicy.BUTTON_STYLE_2D
        source.globalIconStyle = com.kiosk.launcher.data.AppIconPresets.IconStyleMode.MONOCHROME
        source.globalIconShape = com.kiosk.launcher.data.AppIconPresets.IconShape.ROUNDED
        source.globalIconAccent = LockScreenConfig.LockAccent.TEAL.id
        source.setAppAllowed("org.wikipedia", true)

        val json = KioskConfigBackup.exportJson(source)
        assertFalse(json.contains("9988"))
        assertFalse(json.contains("pin_hash"))

        // Reset into modified state and restore
        source.wifiLocked = false
        source.bluetoothLocked = false
        source.adbLocked = false
        source.privateDnsMode = KioskNetworkPolicy.DNS_MODE_AUTO
        source.lockClockStyle = LockScreenConfig.LockClockStyle.EDITORIAL.id
        source.holdToRemoveApps = true
        source.blockAllInAppBrowsers = false
        source.blockPasswordClipboard = false
        source.setInAppBrowserWhitelist(emptySet())
        source.themeMode = AppearancePolicy.THEME_DARK
        source.appLocale = AppearancePolicy.LOCALE_EN
        source.buttonStyle = AppearancePolicy.BUTTON_STYLE_3D
        source.globalIconStyle = com.kiosk.launcher.data.AppIconPresets.IconStyleMode.THEME_AUTO
        source.globalIconShape = com.kiosk.launcher.data.AppIconPresets.IconShape.SQUIRCLE
        source.globalIconAccent = null
        source.setAppAllowed("org.wikipedia", false)

        val result = KioskConfigBackup.importJson(json, source)
        assertTrue(result is KioskConfigBackup.ImportResult.Success)
        assertTrue(source.wifiLocked)
        assertTrue(source.bluetoothLocked)
        assertTrue(source.adbLocked)
        assertEquals(KioskNetworkPolicy.DNS_MODE_CUSTOM, source.privateDnsMode)
        assertEquals("dns.quad9.net", source.privateDnsHost)
        assertEquals(300_000L, source.screenTimeoutMs)
        assertEquals(LockScreenConfig.LockClockStyle.RETRO.id, source.lockClockStyle)
        assertFalse(source.holdToRemoveApps)
        assertTrue(source.blockAllInAppBrowsers)
        assertTrue(source.blockPasswordClipboard)
        assertEquals(setOf("com.Slack", "org.wikipedia"), source.inAppBrowserWhitelist())
        assertEquals(AppearancePolicy.THEME_LIGHT, source.themeMode)
        assertEquals(AppearancePolicy.LOCALE_AR, source.appLocale)
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, source.buttonStyle)
        assertEquals(com.kiosk.launcher.data.AppIconPresets.IconStyleMode.MONOCHROME, source.globalIconStyle)
        assertEquals(com.kiosk.launcher.data.AppIconPresets.IconShape.ROUNDED, source.globalIconShape)
        assertEquals(LockScreenConfig.LockAccent.TEAL.id, source.globalIconAccent)
        assertTrue("org.wikipedia" in source.allowedPackages())
    }

    @Test
    fun importRejectsMalformedOrWrongFormat() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        assertTrue(KioskConfigBackup.importJson("not json", prefs) is KioskConfigBackup.ImportResult.Invalid)
        assertTrue(KioskConfigBackup.importJson("{\"format\":\"other\"}", prefs) is KioskConfigBackup.ImportResult.Invalid)
    }
}
