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
    fun `nine themes are registered including AMOLED Pure Black and Warm Paper`() {
        assertEquals(9, LockTheme.entries.size)
        assertEquals(LockTheme.AMOLED_PURE, LockTheme.fromId("amoled_pure"))
        assertEquals(LockTheme.WARM_PAPER, LockTheme.fromId("warm_paper"))
    }

    @Test
    fun `amoled pure and neutral light bases have zero blue cast`() {
        val pureDark = AppThemePalette.resolve(LockTheme.AMOLED_PURE, LockAccent.SNOW, isDark = true)
        assertEquals(0xFF000000.toInt(), pureDark.windowBg)
        assertEquals(0xFF000000.toInt(), pureDark.surfaceBg)
        assertNeutral(pureDark.cardBg)
        assertNeutral(pureDark.primaryText)
        assertNeutral(pureDark.secondaryText)

        val amoled = AppThemePalette.resolve(LockTheme.AMOLED, LockAccent.SNOW, isDark = true)
        assertEquals(0xFF000000.toInt(), amoled.windowBg)
        assertNeutral(amoled.cardBg)
        assertNeutral(amoled.surfaceAlt)
        assertNeutral(amoled.navBarBg)

        val lightNeutral = AppThemePalette.resolve(LockTheme.MIDNIGHT, LockAccent.SNOW, isDark = false)
        assertNeutral(lightNeutral.windowBg)
        assertNeutral(lightNeutral.cardBg)
        assertNeutral(lightNeutral.surfaceAlt)
        assertNeutral(lightNeutral.primaryText)
        assertNeutral(lightNeutral.secondaryText)
    }

    @Test
    fun `warm paper theme uses warm parchment light and espresso dark ramps`() {
        val warmLight = AppThemePalette.resolve(LockTheme.WARM_PAPER, LockAccent.AMBER, isDark = false)
        val wlRed = (warmLight.windowBg ushr 16) and 0xFF
        val wlBlue = warmLight.windowBg and 0xFF
        assertTrue("Warm paper light window should be warmer than blue", wlRed > wlBlue)

        val warmDark = AppThemePalette.resolve(LockTheme.WARM_PAPER, LockAccent.AMBER, isDark = true)
        val wdRed = (warmDark.windowBg ushr 16) and 0xFF
        val wdBlue = warmDark.windowBg and 0xFF
        assertTrue("Warm paper dark window should be warmer than blue", wdRed > wdBlue)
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
    fun `material you uses live dynamic tokens when provided and falls back cleanly otherwise`() {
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
            materialYouEnabled = true,
            dynamicTokens = fakeTokens
        )
        assertTrue(live.isMaterialYou)
        assertTrue(live.isMaterialYouLive)
        assertEquals(0xFF8B5CF6.toInt(), live.uiAccent)
        assertEquals(0xFF18141E.toInt(), live.windowBg)

        val fallback = AppThemePalette.resolve(
            theme = LockTheme.AMOLED_PURE,
            accent = LockAccent.CORAL,
            isDark = true,
            materialYouEnabled = true,
            dynamicTokens = null
        )
        assertTrue(fallback.isMaterialYou)
        assertFalse(fallback.isMaterialYouLive)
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
