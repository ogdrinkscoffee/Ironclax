package com.kiosk.launcher.data

import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemePaletteTest {

    @Test
    fun `six themes are registered and removed theme ids fall back to midnight`() {
        assertEquals(6, LockTheme.entries.size)
        assertEquals(LockTheme.MIDNIGHT, LockTheme.fromId("amoled"))
        assertEquals(LockTheme.MIDNIGHT, LockTheme.fromId("amoled_pure"))
        assertEquals(LockTheme.MIDNIGHT, LockTheme.fromId("warm_paper"))
    }

    @Test
    fun `amoled layer applies pure black over any dark theme and stays neutral in light mode`() {
        val crimsonAmoled = AppThemePalette.resolve(
            LockTheme.CRIMSON,
            LockAccent.CORAL,
            isDark = true,
            amoledEnabled = true
        )
        assertTrue(crimsonAmoled.isAmoled)
        assertEquals(0xFF000000.toInt(), crimsonAmoled.windowBg)
        assertEquals(0xFF000000.toInt(), crimsonAmoled.surfaceBg)
        assertEquals(0xFF000000.toInt(), crimsonAmoled.navBarBg)
        assertEquals(0xFF000000.toInt(), crimsonAmoled.iconTileBg)
        assertEquals(LockAccent.CORAL.colorArgb, crimsonAmoled.uiAccent)
        assertNeutral(crimsonAmoled.cardBg)
        assertNeutral(crimsonAmoled.primaryText)
        assertNeutral(crimsonAmoled.secondaryText)

        // When light mode is active, amoledEnabled must never turn surfaces black.
        val lightWithAmoledFlag = AppThemePalette.resolve(
            LockTheme.MIDNIGHT,
            LockAccent.SNOW,
            isDark = false,
            amoledEnabled = true
        )
        assertFalse(lightWithAmoledFlag.isAmoled)
        assertNeutral(lightWithAmoledFlag.windowBg)
        assertNeutral(lightWithAmoledFlag.cardBg)
        assertNeutral(lightWithAmoledFlag.surfaceAlt)
        assertNeutral(lightWithAmoledFlag.primaryText)
        assertNeutral(lightWithAmoledFlag.secondaryText)
    }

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
        assertEquals(0xFF141414.toInt(), lightCrimson.primaryText)
    }

    @Test
    fun `material you uses live dynamic tokens and layers pure black when amoled is enabled`() {
        val fakeTokens = MaterialYouPaletteResolver.DynamicTokens(
            accentArgb = 0xFF8B5CF6.toInt(),
            onAccentArgb = 0xFFFFFFFF.toInt(),
            windowBgArgb = 0xFF18141E.toInt(),
            surfaceBgArgb = 0xFF211C29.toInt(),
            cardBgArgb = 0xFF251F2E.toInt(),
            surfaceAltArgb = 0xFF2F283A.toInt(),
            dividerArgb = 0xFF3E354C.toInt(),
            strokeArgb = 0xFF524763.toInt(),
            primaryTextArgb = 0xFFF5F2FA.toInt(),
            secondaryTextArgb = 0xFFC5BBD4.toInt()
        )
        val live = AppThemePalette.resolve(
            theme = LockTheme.MIDNIGHT,
            accent = LockAccent.TEAL,
            isDark = true,
            amoledEnabled = false,
            materialYouEnabled = true,
            dynamicTokens = fakeTokens
        )
        assertTrue(live.isMaterialYou)
        assertTrue(live.isMaterialYouLive)
        assertEquals(0xFF8B5CF6.toInt(), live.uiAccent)
        assertEquals(0xFF18141E.toInt(), live.windowBg)

        val liveAmoled = AppThemePalette.resolve(
            theme = LockTheme.MIDNIGHT,
            accent = LockAccent.TEAL,
            isDark = true,
            amoledEnabled = true,
            materialYouEnabled = true,
            dynamicTokens = fakeTokens
        )
        assertTrue(liveAmoled.isAmoled)
        assertTrue(liveAmoled.isMaterialYouLive)
        assertEquals(0xFF8B5CF6.toInt(), liveAmoled.uiAccent)
        assertEquals(0xFF000000.toInt(), liveAmoled.windowBg)

        val fallback = AppThemePalette.resolve(
            theme = LockTheme.MIDNIGHT,
            accent = LockAccent.CORAL,
            isDark = true,
            amoledEnabled = true,
            materialYouEnabled = true,
            dynamicTokens = null
        )
        assertTrue(fallback.isMaterialYou)
        assertFalse(fallback.isMaterialYouLive)
        assertTrue(fallback.isAmoled)
        assertEquals(LockAccent.CORAL.colorArgb, fallback.uiAccent)
        assertEquals(0xFF000000.toInt(), fallback.windowBg)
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
    fun `minimalist icon tiles stay neutral in light and dark modes`() {
        val light = AppThemePalette.resolve(LockTheme.CRIMSON, LockAccent.CORAL, isDark = false)
        assertEquals(0xFFFFFFFF.toInt(), light.iconTileBg)
        assertEquals(0xFF141414.toInt(), light.iconTileInk)
        assertEquals(light.uiAccent, light.iconTileAccent)

        val dark = AppThemePalette.resolve(LockTheme.CRIMSON, LockAccent.CORAL, isDark = true)
        assertEquals(0xFF0C0C0C.toInt(), dark.iconTileBg)
        assertEquals(0xFFF4F4F4.toInt(), dark.iconTileInk)
        assertEquals(dark.uiAccent, dark.iconTileAccent)

        val snowLight = AppThemePalette.resolve(LockTheme.MIDNIGHT, LockAccent.SNOW, isDark = false)
        assertTrue(LockScreenConfig.contrastRatio(snowLight.iconTileAccent, snowLight.iconTileBg) >= 4.5)
    }

    private fun assertNeutral(argb: Int) {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        assertEquals("Expected red == green for neutral gray, got #$r/$g/$b", r, g)
        assertEquals("Expected green == blue for neutral gray, got #$r/$g/$b", g, b)
    }
}
