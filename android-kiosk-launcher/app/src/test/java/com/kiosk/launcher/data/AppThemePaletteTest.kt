package com.kiosk.launcher.data

import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemePaletteTest {

    @Test
    fun `crimson theme tints dark surfaces while preserving crisp white light surfaces`() {
        val darkCrimson = AppThemePalette.resolve(LockTheme.CRIMSON, LockAccent.CORAL, isDark = true)
        val darkMidnight = AppThemePalette.resolve(LockTheme.MIDNIGHT, LockAccent.CORAL, isDark = true)
        assertNotEquals(darkMidnight.windowBg, darkCrimson.windowBg)
        assertNotEquals(darkMidnight.cardBg, darkCrimson.cardBg)

        val crimsonRedChannel = (darkCrimson.windowBg ushr 16) and 0xFF
        val crimsonBlueChannel = darkCrimson.windowBg and 0xFF
        assertTrue(crimsonRedChannel > crimsonBlueChannel)

        val lightCrimson = AppThemePalette.resolve(LockTheme.CRIMSON, LockAccent.CORAL, isDark = false)
        assertEquals(0xFFFFFFFF.toInt(), lightCrimson.cardBg)
        assertEquals(0xFFFFFFFF.toInt(), lightCrimson.surfaceBg)
        assertEquals(0xFF0B1220.toInt(), lightCrimson.primaryText)
    }

    @Test
    fun `light mode accents maintain WCAG AA contrast against accent button ink`() {
        LockAccent.entries.forEach { accent ->
            val palette = AppThemePalette.resolve(LockTheme.MIDNIGHT, accent, isDark = false)
            val ratio = LockScreenConfig.contrastRatio(palette.onAccent, palette.uiAccent)
            assertTrue(
                "Expected >= 4.5:1 contrast for light ${accent.id}, got $ratio",
                ratio >= 4.5
            )
            val surfaceRatio = LockScreenConfig.contrastRatio(palette.uiAccent, palette.cardBg)
            assertTrue(
                "Expected >= 3.0:1 contrast against white card for light ${accent.id}, got $surfaceRatio",
                surfaceRatio >= 3.0
            )
        }
    }

    @Test
    fun `minimalist icon tiles use white-black-theme in light mode and black-white-theme in dark mode`() {
        val light = AppThemePalette.resolve(LockTheme.CRIMSON, LockAccent.CORAL, isDark = false)
        assertEquals(0xFFFFFFFF.toInt(), light.iconTileBg)
        assertEquals(0xFF0F172A.toInt(), light.iconTileInk)
        assertEquals(light.uiAccent, light.iconTileAccent)

        val dark = AppThemePalette.resolve(LockTheme.CRIMSON, LockAccent.CORAL, isDark = true)
        assertEquals(0xFF090D14.toInt(), dark.iconTileBg)
        assertEquals(0xFFF8FAFC.toInt(), dark.iconTileInk)
        assertEquals(dark.uiAccent, dark.iconTileAccent)

        // Snow accent in light mode keeps dark slate contrast instead of invisible white-on-white
        val snowLight = AppThemePalette.resolve(LockTheme.MIDNIGHT, LockAccent.SNOW, isDark = false)
        assertTrue(LockScreenConfig.contrastRatio(snowLight.iconTileAccent, snowLight.iconTileBg) >= 4.5)
    }
}
