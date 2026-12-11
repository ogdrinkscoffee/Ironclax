package com.kiosk.launcher.data

import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import kotlin.math.roundToInt

/**
 * Pure global palette resolver driven by [LockTheme] and [LockAccent].
 *
 * Applies the selected accent color consistently across every screen, tints dark mode
 * surfaces with the active theme's depth/hue, keeps light mode crisp and legible, and
 * supplies the 3-color minimalist icon palette:
 * - Light mode: `(white, black, themeColor)`
 * - Dark mode: `(black, white, themeColor)`
 */
object AppThemePalette {

    data class ResolvedPalette(
        val theme: LockTheme,
        val accent: LockAccent,
        val isDark: Boolean,
        val rawAccent: Int,
        val uiAccent: Int,
        val onAccent: Int,
        val accentSoft: Int,
        val accentStroke: Int,
        val windowBg: Int,
        val surfaceBg: Int,
        val cardBg: Int,
        val cardStroke: Int,
        val surfaceAlt: Int,
        val divider: Int,
        val navBarBg: Int,
        val pillBg: Int,
        val pillStroke: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val primaryButtonBg: Int,
        val primaryButtonFg: Int,
        val secondaryButtonBg: Int,
        val secondaryButtonFg: Int,
        val switchCheckedThumb: Int,
        val switchCheckedTrack: Int,
        val switchUncheckedThumb: Int,
        val switchUncheckedTrack: Int,
        val iconTileBg: Int,
        val iconTileInk: Int,
        val iconTileAccent: Int,
        val iconTileStroke: Int,
        val focusStartArgb: Int,
        val focusCenterArgb: Int,
        val focusEndArgb: Int
    )

    fun resolve(
        themeId: String?,
        accentId: String?,
        isDark: Boolean
    ): ResolvedPalette = resolve(
        theme = LockTheme.fromId(themeId),
        accent = LockAccent.fromId(accentId),
        isDark = isDark
    )

    fun resolve(
        theme: LockTheme,
        accent: LockAccent,
        isDark: Boolean
    ): ResolvedPalette {
        val rawAccent = accent.colorArgb
        val uiAccent = if (isDark) {
            rawAccent
        } else {
            lightReadableAccent(accent)
        }
        val onAccent = LockScreenConfig.contrastingInkFor(uiAccent)
        val accentSoft = withAlpha(uiAccent, if (isDark) 0x2E else 0x1D)
        val accentStroke = withAlpha(uiAccent, if (isDark) 0x66 else 0x52)

        val windowBg: Int
        val surfaceBg: Int
        val cardBg: Int
        val surfaceAlt: Int
        val navBarBg: Int
        val cardStroke: Int
        val divider: Int
        val primaryText: Int
        val secondaryText: Int
        val secondaryBtnBg: Int
        val secondaryBtnFg: Int

        if (isDark) {
            if (theme == LockTheme.AMOLED) {
                windowBg = 0xFF000000.toInt()
                surfaceBg = 0xFF070A0F.toInt()
                cardBg = 0xFF0C1018.toInt()
                surfaceAlt = 0xFF131924.toInt()
                navBarBg = 0xFF06090E.toInt()
                cardStroke = blend(0xFF1E293B.toInt(), rawAccent, 0.24f)
                divider = blend(0xFF161E2B.toInt(), rawAccent, 0.14f)
            } else {
                windowBg = blend(theme.startArgb, 0xFF05080F.toInt(), 0.22f)
                surfaceBg = blend(theme.centerArgb, 0xFF0B111C.toInt(), 0.30f)
                cardBg = blend(blend(theme.centerArgb, theme.endArgb, 0.28f), 0xFF131B29.toInt(), 0.22f)
                surfaceAlt = blend(cardBg, 0xFF1E293B.toInt(), 0.36f)
                navBarBg = blend(theme.startArgb, cardBg, 0.45f)
                cardStroke = blend(0xFF2B3B52.toInt(), rawAccent, 0.28f)
                divider = blend(theme.endArgb, 0xFF1E293B.toInt(), 0.45f)
            }
            primaryText = 0xFFF1F5F9.toInt()
            secondaryText = 0xFF94A3B8.toInt()
            secondaryBtnBg = blend(cardBg, uiAccent, 0.18f)
            secondaryBtnFg = 0xFFF8FAFC.toInt()
        } else {
            windowBg = blend(0xFFF6F7FA.toInt(), uiAccent, 0.03f)
            surfaceBg = 0xFFFFFFFF.toInt()
            cardBg = 0xFFFFFFFF.toInt()
            surfaceAlt = blend(0xFFF0F3F8.toInt(), uiAccent, 0.06f)
            navBarBg = 0xFFFFFFFF.toInt()
            cardStroke = blend(0xFFCBD5E1.toInt(), uiAccent, 0.22f)
            divider = blend(0xFFDCE3EC.toInt(), uiAccent, 0.14f)
            primaryText = 0xFF0B1220.toInt()
            secondaryText = 0xFF5B6577.toInt()
            secondaryBtnBg = blend(0xFFE9EFF6.toInt(), uiAccent, 0.10f)
            secondaryBtnFg = 0xFF0F172A.toInt()
        }

        // Exact 3-color minimalist icon palette:
        // Light mode: (white, black, themeColor)
        // Dark mode: (black, white, themeColor)
        val iconTileBg = if (isDark) 0xFF090D14.toInt() else 0xFFFFFFFF.toInt()
        val iconTileInk = if (isDark) 0xFFF8FAFC.toInt() else 0xFF0F172A.toInt()
        val iconTileAccent = if (accent == LockAccent.SNOW) {
            if (isDark) 0xFFE2E8F0.toInt() else 0xFF334155.toInt()
        } else {
            uiAccent
        }
        val iconTileStroke = if (isDark) {
            blend(0xFF334155.toInt(), iconTileAccent, 0.42f)
        } else {
            blend(0xFFCBD5E1.toInt(), iconTileAccent, 0.38f)
        }

        val switchCheckedThumb = onAccent
        val switchCheckedTrack = uiAccent
        val switchUncheckedThumb = if (isDark) 0xFFE2E8F0.toInt() else 0xFF64748B.toInt()
        val switchUncheckedTrack = if (isDark) 0xFF334155.toInt() else 0xFFD8E0EA.toInt()

        return ResolvedPalette(
            theme = theme,
            accent = accent,
            isDark = isDark,
            rawAccent = rawAccent,
            uiAccent = uiAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            accentStroke = accentStroke,
            windowBg = windowBg,
            surfaceBg = surfaceBg,
            cardBg = cardBg,
            cardStroke = cardStroke,
            surfaceAlt = surfaceAlt,
            divider = divider,
            navBarBg = navBarBg,
            pillBg = surfaceAlt,
            pillStroke = cardStroke,
            primaryText = primaryText,
            secondaryText = secondaryText,
            primaryButtonBg = uiAccent,
            primaryButtonFg = onAccent,
            secondaryButtonBg = secondaryBtnBg,
            secondaryButtonFg = secondaryBtnFg,
            switchCheckedThumb = switchCheckedThumb,
            switchCheckedTrack = switchCheckedTrack,
            switchUncheckedThumb = switchUncheckedThumb,
            switchUncheckedTrack = switchUncheckedTrack,
            iconTileBg = iconTileBg,
            iconTileInk = iconTileInk,
            iconTileAccent = iconTileAccent,
            iconTileStroke = iconTileStroke,
            focusStartArgb = theme.startArgb,
            focusCenterArgb = theme.centerArgb,
            focusEndArgb = theme.endArgb
        )
    }

    /**
     * Maps bright pastel lock-screen accents to WCAG-readable light-mode counterparts
     * while preserving each hue's distinct character.
     */
    fun lightReadableAccent(accent: LockAccent): Int = when (accent) {
        LockAccent.TEAL -> 0xFF0D9488.toInt()
        LockAccent.SKY -> 0xFF0284C7.toInt()
        LockAccent.INDIGO -> 0xFF4F46E5.toInt()
        LockAccent.EMERALD -> 0xFF059669.toInt()
        LockAccent.AMBER -> 0xFFB45309.toInt()
        LockAccent.ROSE -> 0xFFE11D48.toInt()
        LockAccent.CORAL -> 0xFFD93840.toInt()
        LockAccent.SNOW -> 0xFF0F172A.toInt()
    }

    fun blend(c1: Int, c2: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val a1 = (c1 ushr 24) and 0xFF
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF

        val a2 = (c2 ushr 24) and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF

        val a = (a1 + (a2 - a1) * t).roundToInt().coerceIn(0, 255)
        val r = (r1 + (r2 - r1) * t).roundToInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t).roundToInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun withAlpha(color: Int, alphaByte: Int): Int =
        (color and 0x00FFFFFF) or ((alphaByte and 0xFF) shl 24)
}
