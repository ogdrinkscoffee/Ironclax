package com.kiosk.launcher.data

import android.content.Context
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Resolves live Android 12+ Material You wallpaper colors (`system_accent1` / `system_neutral1` /
 * `system_neutral2`). Returns `null` on older OS versions or when system tokens cannot be read so
 * [AppThemePalette] seamlessly falls back to the selected global accent over neutral surfaces.
 */
object MaterialYouPaletteResolver {

    data class DynamicTokens(
        val accentArgb: Int,
        val onAccentArgb: Int,
        val windowBgArgb: Int,
        val surfaceBgArgb: Int,
        val cardBgArgb: Int,
        val surfaceAltArgb: Int,
        val dividerArgb: Int,
        val strokeArgb: Int,
        val primaryTextArgb: Int,
        val secondaryTextArgb: Int
    )

    fun isSupportedOnDevice(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun resolve(context: Context, isDark: Boolean): DynamicTokens? {
        if (!isSupportedOnDevice()) return null
        return try {
            if (isDark) {
                val accent = ContextCompat.getColor(context, android.R.color.system_accent1_200)
                DynamicTokens(
                    accentArgb = accent,
                    onAccentArgb = LockScreenConfig.contrastingInkFor(accent),
                    windowBgArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                    surfaceBgArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_800),
                    cardBgArgb = AppThemePalette.blend(
                        ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                        ContextCompat.getColor(context, android.R.color.system_neutral1_800),
                        0.65f
                    ),
                    surfaceAltArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_800),
                    dividerArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_700),
                    strokeArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_600),
                    primaryTextArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_50),
                    secondaryTextArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_200)
                )
            } else {
                val accent = ContextCompat.getColor(context, android.R.color.system_accent1_600)
                DynamicTokens(
                    accentArgb = accent,
                    onAccentArgb = LockScreenConfig.contrastingInkFor(accent),
                    windowBgArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_50),
                    surfaceBgArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_10),
                    cardBgArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_0),
                    surfaceAltArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_100),
                    dividerArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_200),
                    strokeArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_300),
                    primaryTextArgb = ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                    secondaryTextArgb = ContextCompat.getColor(context, android.R.color.system_neutral2_600)
                )
            }
        } catch (e: Exception) {
            android.util.Log.w("MaterialYouPalette", "Dynamic wallpaper palette unavailable: ${e.message}")
            null
        }
    }
}
