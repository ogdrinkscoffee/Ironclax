package com.kiosk.launcher.admin

import java.util.Locale

/**
 * Pure policy rules for Light/Dark theme mode and English / Egyptian Arabic locale selection.
 */
object AppearancePolicy {

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"
    const val DEFAULT_THEME_MODE = THEME_SYSTEM

    const val LOCALE_SYSTEM = "system"
    const val LOCALE_EN = "en"
    const val LOCALE_AR = "ar"
    const val DEFAULT_LOCALE = LOCALE_SYSTEM

    fun normalizeThemeMode(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        THEME_LIGHT -> THEME_LIGHT
        THEME_DARK -> THEME_DARK
        else -> THEME_SYSTEM
    }

    fun isEffectiveDark(themeMode: String?, systemIsNight: Boolean): Boolean =
        when (normalizeThemeMode(themeMode)) {
            THEME_LIGHT -> false
            THEME_DARK -> true
            else -> systemIsNight
        }

    fun nextToggledTheme(themeMode: String?, systemIsNight: Boolean): String =
        if (isEffectiveDark(themeMode, systemIsNight)) THEME_LIGHT else THEME_DARK

    fun normalizeLocale(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.US)?.replace('_', '-') ?: return LOCALE_SYSTEM
        return when {
            cleaned == LOCALE_AR || cleaned.startsWith("ar-") -> LOCALE_AR
            cleaned == LOCALE_EN || cleaned.startsWith("en-") -> LOCALE_EN
            else -> LOCALE_SYSTEM
        }
    }

    fun isEffectiveArabic(appLocale: String?, systemLanguage: String?): Boolean =
        when (normalizeLocale(appLocale)) {
            LOCALE_AR -> true
            LOCALE_EN -> false
            else -> systemLanguage?.trim()?.lowercase(Locale.US)?.startsWith("ar") == true
        }

    fun nextToggledLocale(appLocale: String?, systemLanguage: String?): String =
        if (isEffectiveArabic(appLocale, systemLanguage)) LOCALE_EN else LOCALE_AR

    fun toLanguageTag(appLocale: String?): String = when (normalizeLocale(appLocale)) {
        LOCALE_AR -> LOCALE_AR
        LOCALE_EN -> LOCALE_EN
        else -> ""
    }

    const val BUTTON_STYLE_3D = "3d"
    const val BUTTON_STYLE_2D = "2d"
    const val DEFAULT_BUTTON_STYLE = BUTTON_STYLE_3D

    fun normalizeButtonStyle(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        BUTTON_STYLE_2D -> BUTTON_STYLE_2D
        else -> BUTTON_STYLE_3D
    }

    fun is3D(buttonStyle: String?): Boolean = normalizeButtonStyle(buttonStyle) == BUTTON_STYLE_3D

    fun nextToggledButtonStyle(buttonStyle: String?): String =
        if (is3D(buttonStyle)) BUTTON_STYLE_2D else BUTTON_STYLE_3D
}
