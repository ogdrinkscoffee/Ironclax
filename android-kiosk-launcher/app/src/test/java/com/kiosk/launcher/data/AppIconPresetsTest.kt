package com.kiosk.launcher.data

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.admin.HomeLayoutPolicy
import com.kiosk.launcher.admin.KioskConfigBackup
import com.kiosk.launcher.data.AppIconPresets.AppIconOverride
import com.kiosk.launcher.data.AppIconPresets.IconShape
import com.kiosk.launcher.data.AppIconPresets.IconStyleMode
import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import com.kiosk.launcher.ui.AppIconRenderer
import com.kiosk.launcher.ui.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppIconPresetsTest {

    @Test
    fun `catalog contains 100 unique numbered presets across all categories`() {
        assertEquals(100, AppIconPresets.PRESETS.size)
        assertEquals((1..100).toList(), AppIconPresets.PRESETS.map { it.id })
        assertEquals(100, AppIconPresets.PRESETS.map { it.key }.toSet().size)
        AppIconPresets.PresetCategory.entries.forEach { category ->
            assertTrue(AppIconPresets.PRESETS.any { it.category == category })
        }
    }

    @Test
    fun `overrides encode and decode cleanly while ignoring invalid entries`() {
        val original = mapOf(
            "com.example.chat" to AppIconOverride(
                presetId = 4,
                styleMode = IconStyleMode.ACCENT_SOLID,
                shape = IconShape.CIRCLE,
                customAccentId = LockAccent.CORAL.id
            ),
            "com.example.focus" to AppIconOverride(
                presetId = 37,
                styleMode = IconStyleMode.INVERTED,
                shape = IconShape.ROUNDED,
                customAccentId = null
            )
        )
        val json = AppIconPresets.encodeOverrides(original)
        val decoded = AppIconPresets.decodeOverrides(json)
        assertEquals(2, decoded.size)
        assertEquals(original["com.example.chat"], decoded["com.example.chat"])
        assertEquals(original["com.example.focus"], decoded["com.example.focus"])

        val filtered = AppIconPresets.decodeOverrides("""{"bad":{"presetId":999},"":{"presetId":1}}""")
        assertTrue(filtered.isEmpty())
    }

    @Test
    fun `minimalist auto adjuster toggle stays completely separate from custom presets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        val override = AppIconOverride(
            presetId = 50,
            styleMode = IconStyleMode.MONOCHROME,
            shape = IconShape.SQUIRCLE,
            customAccentId = LockAccent.CORAL.id
        )

        prefs.setAppIconOverride("com.example.work", override)
        prefs.minimalistIconsEnabled = true
        assertEquals(override, prefs.appIconOverride("com.example.work"))

        // Toggling automatic minimalist mode off leaves custom preset untouched
        prefs.minimalistIconsEnabled = false
        assertFalse(prefs.minimalistIconsEnabled)
        assertEquals(override, prefs.appIconOverride("com.example.work"))

        // Clearing one app override leaves auto toggle untouched
        prefs.minimalistIconsEnabled = true
        prefs.setAppIconOverride("com.example.work", null)
        assertTrue(prefs.minimalistIconsEnabled)
        assertNull(prefs.appIconOverride("com.example.work"))
    }

    @Test
    fun `config backup round-trips lock theme crimson-coral minimalist toggle and custom presets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        prefs.lockTheme = LockTheme.CRIMSON.id
        prefs.lockAccent = LockAccent.CORAL.id
        prefs.minimalistIconsEnabled = true
        val custom = AppIconOverride(
            presetId = 18,
            styleMode = IconStyleMode.ACCENT_SOLID,
            shape = IconShape.CIRCLE,
            customAccentId = LockAccent.TEAL.id
        )
        prefs.setAppIconOverride("com.example.music", custom)

        val backup = KioskConfigBackup.exportJson(prefs)

        prefs.lockTheme = LockTheme.MIDNIGHT.id
        prefs.lockAccent = LockAccent.TEAL.id
        prefs.minimalistIconsEnabled = false
        prefs.clearAllAppIconOverrides()

        val result = KioskConfigBackup.importJson(backup, prefs)
        assertTrue(result is KioskConfigBackup.ImportResult.Success)
        assertEquals(LockTheme.CRIMSON.id, prefs.lockTheme)
        assertEquals(LockAccent.CORAL.id, prefs.lockAccent)
        assertTrue(prefs.minimalistIconsEnabled)
        val restored = prefs.appIconOverride("com.example.music")
        assertNotNull(restored)
        assertEquals(custom, restored)
    }

    @Test
    fun `folder icon overrides persist independently, clean up on delete, and round-trip in backups`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        val folder = KioskFolder(
            id = "folder_work",
            name = "Work",
            packageNames = listOf("com.example.docs")
        )
        prefs.saveHomeFolders(listOf(folder))

        val folderOverride = AppIconOverride(
            presetId = 95,
            styleMode = IconStyleMode.INVERTED,
            shape = IconShape.ROUNDED,
            customAccentId = LockAccent.TEAL.id
        )
        prefs.setFolderIconOverride(folder.id, folderOverride)
        assertEquals(folderOverride, prefs.folderIconOverride(folder.id))

        val backupWithFolders = KioskConfigBackup.exportJson(prefs)
        prefs.clearAllFolderIconOverrides()
        assertNull(prefs.folderIconOverride(folder.id))

        val importResult = KioskConfigBackup.importJson(backupWithFolders, prefs)
        assertTrue(importResult is KioskConfigBackup.ImportResult.Success)
        assertEquals(folderOverride, prefs.folderIconOverride(folder.id))

        // Older backup missing folderIconOverrides still imports cleanly without crashing
        val legacyBackup = """{"format":"ironclax_kiosk_config","version":1,"minimalistIconsEnabled":true}"""
        val legacyResult = KioskConfigBackup.importJson(legacyBackup, prefs)
        assertTrue(legacyResult is KioskConfigBackup.ImportResult.Success)
        assertEquals(folderOverride, prefs.folderIconOverride(folder.id))

        // Deleting folder removes its custom icon override
        prefs.deleteFolder(folder.id)
        assertNull(prefs.folderIconOverride(folder.id))
    }

    @Test
    fun `autoMinimal override encodes and decodes cleanly including missing presetId`() {
        val original = mapOf(
            "com.example.auto" to AppIconOverride(
                presetId = 1,
                styleMode = IconStyleMode.MONOCHROME,
                shape = IconShape.CIRCLE,
                customAccentId = LockAccent.TEAL.id,
                autoMinimal = true
            )
        )
        val encoded = AppIconPresets.encodeOverrides(original)
        val decoded = AppIconPresets.decodeOverrides(encoded)
        assertEquals(original["com.example.auto"], decoded["com.example.auto"])

        val withoutPreset = AppIconPresets.decodeOverrides(
            """{"com.example.minimal":{"autoMinimal":true,"styleMode":"inverted","shape":"rounded"}}"""
        )
        val entry = withoutPreset["com.example.minimal"]
        assertNotNull(entry)
        assertTrue(entry!!.autoMinimal)
        assertEquals(IconStyleMode.INVERTED, entry.styleMode)
        assertEquals(IconShape.ROUNDED, entry.shape)
    }

    @Test
    fun `global icon settings persist, round-trip in backup, and clearAllCustomIcons clears both apps and folders`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        prefs.globalIconStyle = IconStyleMode.ACCENT_SOLID
        prefs.globalIconShape = IconShape.CIRCLE
        prefs.globalIconAccent = LockAccent.CRIMSON.id
        prefs.minimalistIconsEnabled = true

        prefs.setAppIconOverride(
            "com.example.one",
            AppIconOverride(10, IconStyleMode.MONOCHROME, IconShape.ROUNDED, LockAccent.TEAL.id)
        )
        prefs.setFolderIconOverride(
            "folder_1",
            AppIconOverride(15, IconStyleMode.INVERTED, IconShape.CIRCLE, null)
        )
        assertEquals(1, prefs.appIconOverrides().size)
        assertEquals(1, prefs.folderIconOverrides().size)

        val backup = KioskConfigBackup.exportJson(prefs)

        prefs.clearAllCustomIcons()
        assertTrue(prefs.appIconOverrides().isEmpty())
        assertTrue(prefs.folderIconOverrides().isEmpty())

        prefs.globalIconStyle = IconStyleMode.THEME_AUTO
        prefs.globalIconShape = IconShape.SQUIRCLE
        prefs.globalIconAccent = null

        val result = KioskConfigBackup.importJson(backup, prefs)
        assertTrue(result is KioskConfigBackup.ImportResult.Success)
        assertEquals(IconStyleMode.ACCENT_SOLID, prefs.globalIconStyle)
        assertEquals(IconShape.CIRCLE, prefs.globalIconShape)
        assertEquals(LockAccent.CRIMSON.id, prefs.globalIconAccent)
        assertTrue(prefs.minimalistIconsEnabled)
    }

    @Test
    fun `general icon settings render minimalist bitmap at default home size and update appearanceSignature`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)
        AppIconRenderer.clearCache()

        val rawIcon = ColorDrawable(Color.BLUE)
        val entry = AppEntry("com.example.homeapp", "Home App", rawIcon)
        val defaultSizePx = context.dp(HomeLayoutPolicy.DEFAULT_ICON_SIZE_DP)

        val defaultSig = AppIconRenderer.appearanceSignature(context, prefs)
        val defaultDrawable = AppIconRenderer.renderAppIconFastOrPlaceholder(context, prefs, entry, defaultSizePx)
        assertEquals(rawIcon, defaultDrawable)

        prefs.minimalistIconsEnabled = true
        prefs.globalIconStyle = IconStyleMode.ACCENT_SOLID
        prefs.globalIconShape = IconShape.CIRCLE
        prefs.globalIconAccent = LockAccent.CORAL.id

        val styledSig = AppIconRenderer.appearanceSignature(context, prefs)
        assertFalse(defaultSig == styledSig)

        val rendered = AppIconRenderer.renderAppIcon(context, prefs, entry, defaultSizePx)
        assertTrue(rendered is BitmapDrawable)

        val fastHit = AppIconRenderer.renderAppIconFastOrPlaceholder(context, prefs, entry, defaultSizePx)
        assertTrue(fastHit is BitmapDrawable)
    }
}
