package com.kiosk.launcher.admin

import java.util.Locale

/**
 * Pure policy rules for Light/Dark theme mode and multi-language locale selection
 * (English, Egyptian Arabic, Spanish, German, French, Italian, and Russian).
 */
object AppearancePolicy {

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"
    const val DEFAULT_THEME_MODE = THEME_SYSTEM

    const val LOCALE_SYSTEM = "system"
    const val LOCALE_EN = "en"
    const val LOCALE_AR = "ar"
    const val LOCALE_ES = "es"
    const val LOCALE_DE = "de"
    const val LOCALE_FR = "fr"
    const val LOCALE_IT = "it"
    const val LOCALE_RU = "ru"
    const val DEFAULT_LOCALE = LOCALE_SYSTEM

    val SUPPORTED_LOCALES: List<String> = listOf(
        LOCALE_EN,
        LOCALE_AR,
        LOCALE_ES,
        LOCALE_DE,
        LOCALE_FR,
        LOCALE_IT,
        LOCALE_RU,
    )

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
            cleaned == LOCALE_ES || cleaned.startsWith("es-") -> LOCALE_ES
            cleaned == LOCALE_DE || cleaned.startsWith("de-") -> LOCALE_DE
            cleaned == LOCALE_FR || cleaned.startsWith("fr-") -> LOCALE_FR
            cleaned == LOCALE_IT || cleaned.startsWith("it-") -> LOCALE_IT
            cleaned == LOCALE_RU || cleaned.startsWith("ru-") -> LOCALE_RU
            cleaned == LOCALE_EN || cleaned.startsWith("en-") -> LOCALE_EN
            else -> LOCALE_SYSTEM
        }
    }

    fun effectiveLocale(appLocale: String?, systemLanguage: String?): String {
        val normalized = normalizeLocale(appLocale)
        if (normalized != LOCALE_SYSTEM) return normalized
        val sysNorm = normalizeLocale(systemLanguage)
        return if (sysNorm == LOCALE_SYSTEM) LOCALE_EN else sysNorm
    }

    fun isEffectiveArabic(appLocale: String?, systemLanguage: String?): Boolean =
        effectiveLocale(appLocale, systemLanguage) == LOCALE_AR

    fun nextToggledLocale(appLocale: String?, systemLanguage: String?): String =
        if (isEffectiveArabic(appLocale, systemLanguage)) LOCALE_EN else LOCALE_AR

    fun toLanguageTag(appLocale: String?): String = when (val norm = normalizeLocale(appLocale)) {
        LOCALE_SYSTEM -> ""
        else -> norm
    }

    fun shortCode(locale: String): String = when (normalizeLocale(locale)) {
        LOCALE_AR -> "AR"
        LOCALE_ES -> "ES"
        LOCALE_DE -> "DE"
        LOCALE_FR -> "FR"
        LOCALE_IT -> "IT"
        LOCALE_RU -> "RU"
        else -> "EN"
    }

    fun nativeDisplayName(locale: String): String = when (normalizeLocale(locale)) {
        LOCALE_AR -> "العربية (مصر)"
        LOCALE_ES -> "Español"
        LOCALE_DE -> "Deutsch"
        LOCALE_FR -> "Français"
        LOCALE_IT -> "Italiano"
        LOCALE_RU -> "Русский"
        LOCALE_EN -> "English"
        else -> "English"
    }

    const val BUTTON_STYLE_3D = "3d"
    const val BUTTON_STYLE_2D = "2d"
    const val DEFAULT_BUTTON_STYLE = BUTTON_STYLE_2D

    fun normalizeButtonStyle(raw: String?): String = BUTTON_STYLE_2D

    fun is3D(buttonStyle: String?): Boolean = false

    fun nextToggledButtonStyle(buttonStyle: String?): String = BUTTON_STYLE_2D
}
