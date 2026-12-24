package com.kiosk.launcher.data

import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import kotlin.math.roundToInt

/**
 * Pure global palette resolver driven by [LockTheme], [LockAccent], and optional Material You
 * wallpaper colors ([MaterialYouPaletteResolver.DynamicTokens]).
 *
 * Uses mathematically neutral base grays (zero phantom blue tint) across light and dark modes,
 * gives [LockTheme.AMOLED_PURE] and [LockTheme.WARM_PAPER] authentic dedicated surface ramps,
 * and propagates the active accent color uniformly across every screen and widget.
 */
object AppThemePalette {

    data class ResolvedPalette(
        val theme: LockTheme,
        val accent: LockAccent,
        val isDark: Boolean,
        val isMaterialYou: Boolean = false,
        val isMaterialYouLive: Boolean = false,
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
        isDark: Boolean,
        materialYouEnabled: Boolean = false,
        dynamicTokens: MaterialYouPaletteResolver.DynamicTokens? = null
    ): ResolvedPalette = resolve(
        theme = LockTheme.fromId(themeId),
        accent = LockAccent.fromId(accentId),
        isDark = isDark,
        materialYouEnabled = materialYouEnabled,
        dynamicTokens = dynamicTokens
    )

    fun resolve(
        theme: LockTheme,
        accent: LockAccent,
        isDark: Boolean,
        materialYouEnabled: Boolean = false,
        dynamicTokens: MaterialYouPaletteResolver.DynamicTokens? = null
    ): ResolvedPalette {
        val useLiveDynamic = materialYouEnabled && dynamicTokens != null
        val rawAccent = if (useLiveDynamic) dynamicTokens!!.accentArgb else accent.colorArgb
        val uiAccent = when {
            useLiveDynamic -> dynamicTokens!!.accentArgb
            isDark -> rawAccent
            else -> lightReadableAccent(accent)
        }
        val onAccent = if (useLiveDynamic) {
            dynamicTokens!!.onAccentArgb
        } else {
            LockScreenConfig.contrastingInkFor(uiAccent)
        }
        val accentSoft = withAlpha(uiAccent, if (isDark) 0x2E else 0x1E)
        val accentStroke = withAlpha(uiAccent, if (isDark) 0x6E else 0x58)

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

        if (useLiveDynamic) {
            val dt = dynamicTokens!!
            windowBg = dt.windowBgArgb
            surfaceBg = dt.surfaceBgArgb
            cardBg = dt.cardBgArgb
            surfaceAlt = dt.surfaceAltArgb
            navBarBg = if (isDark) dt.surfaceBgArgb else dt.cardBgArgb
            cardStroke = blend(dt.strokeArgb, uiAccent, if (isDark) 0.24f else 0.18f)
            divider = blend(dt.dividerArgb, uiAccent, 0.10f)
            primaryText = dt.primaryTextArgb
            secondaryText = dt.secondaryTextArgb
            secondaryBtnBg = blend(if (isDark) cardBg else surfaceAlt, uiAccent, if (isDark) 0.18f else 0.10f)
            secondaryBtnFg = primaryText
        } else if (isDark) {
            when (theme) {
                LockTheme.AMOLED_PURE -> {
                    windowBg = 0xFF000000.toInt()
                    surfaceBg = 0xFF000000.toInt()
                    cardBg = 0xFF0A0A0A.toInt()
                    surfaceAlt = 0xFF141414.toInt()
                    navBarBg = 0xFF000000.toInt()
                    cardStroke = blend(0xFF262626.toInt(), rawAccent, 0.22f)
                    divider = blend(0xFF1F1F1F.toInt(), rawAccent, 0.12f)
                    primaryText = 0xFFF5F5F5.toInt()
                    secondaryText = 0xFFA3A3A3.toInt()
                }
                LockTheme.AMOLED -> {
                    windowBg = 0xFF000000.toInt()
                    surfaceBg = 0xFF070707.toInt()
                    cardBg = 0xFF0E0E0E.toInt()
                    surfaceAlt = 0xFF171717.toInt()
                    navBarBg = 0xFF050505.toInt()
                    cardStroke = blend(0xFF262626.toInt(), rawAccent, 0.22f)
                    divider = blend(0xFF1D1D1D.toInt(), rawAccent, 0.12f)
                    primaryText = 0xFFF4F4F4.toInt()
                    secondaryText = 0xFFA1A1A1.toInt()
                }
                LockTheme.WARM_PAPER -> {
                    windowBg = 0xFF171410.toInt()
                    surfaceBg = 0xFF1E1A14.toInt()
                    cardBg = 0xFF221D17.toInt()
                    surfaceAlt = 0xFF2B251D.toInt()
                    navBarBg = 0xFF1A1612.toInt()
                    cardStroke = blend(0xFF3D3429.toInt(), rawAccent, 0.24f)
                    divider = blend(0xFF332B22.toInt(), rawAccent, 0.14f)
                    primaryText = 0xFFF2ECE2.toInt()
                    secondaryText = 0xFFAEA190.toInt()
                }
                else -> {
                    // Use pure neutral dark anchors so only the active theme's real hue tints surfaces.
                    windowBg = blend(theme.startArgb, 0xFF0A0A0A.toInt(), 0.28f)
                    surfaceBg = blend(theme.centerArgb, 0xFF121212.toInt(), 0.34f)
                    cardBg = blend(blend(theme.centerArgb, theme.endArgb, 0.28f), 0xFF161616.toInt(), 0.32f)
                    surfaceAlt = blend(cardBg, 0xFF262626.toInt(), 0.42f)
                    navBarBg = blend(theme.startArgb, cardBg, 0.45f)
                    cardStroke = blend(0xFF2E2E2E.toInt(), rawAccent, 0.26f)
                    divider = blend(theme.endArgb, 0xFF262626.toInt(), 0.50f)
                    primaryText = 0xFFF4F4F4.toInt()
                    secondaryText = 0xFFA3A3A3.toInt()
                }
            }
            secondaryBtnBg = blend(cardBg, uiAccent, 0.18f)
            secondaryBtnFg = primaryText
        } else {
            when (theme) {
                LockTheme.WARM_PAPER -> {
                    windowBg = 0xFFF7F3EB.toInt()
                    surfaceBg = 0xFFFFFDF8.toInt()
                    cardBg = 0xFFFFFDF8.toInt()
                    surfaceAlt = blend(0xFFEFE9DC.toInt(), uiAccent, 0.04f)
                    navBarBg = 0xFFFCF9F2.toInt()
                    cardStroke = blend(0xFFD8CEBE.toInt(), uiAccent, 0.20f)
                    divider = blend(0xFFE2D9C9.toInt(), uiAccent, 0.12f)
                    primaryText = 0xFF241F1A.toInt()
                    secondaryText = 0xFF6E6356.toInt()
                    secondaryBtnBg = blend(0xFFEBE4D6.toInt(), uiAccent, 0.10f)
                    secondaryBtnFg = 0xFF241F1A.toInt()
                }
                else -> {
                    // Pure neutral light grays with subtle accent tint — zero blue cast.
                    windowBg = blend(0xFFF5F5F5.toInt(), uiAccent, 0.025f)
                    surfaceBg = 0xFFFFFFFF.toInt()
                    cardBg = 0xFFFFFFFF.toInt()
                    surfaceAlt = blend(0xFFEEEEEE.toInt(), uiAccent, 0.055f)
                    navBarBg = 0xFFFFFFFF.toInt()
                    cardStroke = blend(0xFFD4D4D4.toInt(), uiAccent, 0.22f)
                    divider = blend(0xFFE4E4E4.toInt(), uiAccent, 0.14f)
                    primaryText = 0xFF141414.toInt()
                    secondaryText = 0xFF5C5C5C.toInt()
                    secondaryBtnBg = blend(0xFFEBEBEB.toInt(), uiAccent, 0.10f)
                    secondaryBtnFg = 0xFF171717.toInt()
                }
            }
        }

        // Neutral minimalist icon palette — zero blue cast.
        val iconTileBg = when {
            isDark && (theme == LockTheme.AMOLED_PURE || theme == LockTheme.AMOLED) -> 0xFF000000.toInt()
            isDark && theme == LockTheme.WARM_PAPER -> 0xFF1B1712.toInt()
            isDark -> 0xFF0C0C0C.toInt()
            theme == LockTheme.WARM_PAPER -> 0xFFFFFDF8.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        val iconTileInk = primaryText
        val iconTileAccent = if (!useLiveDynamic && accent == LockAccent.SNOW) {
            if (isDark) 0xFFE5E5E5.toInt() else 0xFF333333.toInt()
        } else {
            uiAccent
        }
        val iconTileStroke = blend(cardStroke, iconTileAccent, 0.40f)

        val switchCheckedThumb = onAccent
        val switchCheckedTrack = uiAccent
        val switchUncheckedThumb = when {
            isDark -> 0xFFE0E0E0.toInt()
            theme == LockTheme.WARM_PAPER -> 0xFF7B6E5E.toInt()
            else -> 0xFF6B6B6B.toInt()
        }
        val switchUncheckedTrack = when {
            isDark && theme == LockTheme.WARM_PAPER -> 0xFF3B3328.toInt()
            isDark -> 0xFF333333.toInt()
            theme == LockTheme.WARM_PAPER -> 0xFFDDD3C2.toInt()
            else -> 0xFFD9D9D9.toInt()
        }

        val focusStart = if (useLiveDynamic) dynamicTokens!!.windowBgArgb else theme.startArgb
        val focusCenter = if (useLiveDynamic) dynamicTokens!!.surfaceBgArgb else theme.centerArgb
        val focusEnd = if (useLiveDynamic) dynamicTokens!!.cardBgArgb else theme.endArgb

        return ResolvedPalette(
            theme = theme,
            accent = accent,
            isDark = isDark,
            isMaterialYou = materialYouEnabled,
            isMaterialYouLive = useLiveDynamic,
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
            focusStartArgb = focusStart,
            focusCenterArgb = focusCenter,
            focusEndArgb = focusEnd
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
        LockAccent.SNOW -> 0xFF1F1F1F.toInt()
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
