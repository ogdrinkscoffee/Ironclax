package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearancePolicyTest {

    @Test
    fun normalizeThemeModeDefaultsToSystemForUnknownValues() {
        assertEquals(AppearancePolicy.THEME_SYSTEM, AppearancePolicy.normalizeThemeMode(null))
        assertEquals(AppearancePolicy.THEME_SYSTEM, AppearancePolicy.normalizeThemeMode(""))
        assertEquals(AppearancePolicy.THEME_SYSTEM, AppearancePolicy.normalizeThemeMode("oled"))
        assertEquals(AppearancePolicy.THEME_LIGHT, AppearancePolicy.normalizeThemeMode("LIGHT"))
        assertEquals(AppearancePolicy.THEME_DARK, AppearancePolicy.normalizeThemeMode(" dark "))
    }

    @Test
    fun themeToggleFlipsFromSystemDarkToLightAndBackToDark() {
        assertTrue(AppearancePolicy.isEffectiveDark(AppearancePolicy.THEME_SYSTEM, systemIsNight = true))
        assertFalse(AppearancePolicy.isEffectiveDark(AppearancePolicy.THEME_SYSTEM, systemIsNight = false))

        assertEquals(
            AppearancePolicy.THEME_LIGHT,
            AppearancePolicy.nextToggledTheme(AppearancePolicy.THEME_SYSTEM, systemIsNight = true)
        )
        assertEquals(
            AppearancePolicy.THEME_DARK,
            AppearancePolicy.nextToggledTheme(AppearancePolicy.THEME_SYSTEM, systemIsNight = false)
        )
        assertEquals(
            AppearancePolicy.THEME_DARK,
            AppearancePolicy.nextToggledTheme(AppearancePolicy.THEME_LIGHT, systemIsNight = true)
        )
        assertEquals(
            AppearancePolicy.THEME_LIGHT,
            AppearancePolicy.nextToggledTheme(AppearancePolicy.THEME_DARK, systemIsNight = false)
        )
    }

    @Test
    fun normalizeLocaleHandlesAllSupportedLanguages() {
        assertEquals(AppearancePolicy.LOCALE_SYSTEM, AppearancePolicy.normalizeLocale(null))
        assertEquals(AppearancePolicy.LOCALE_AR, AppearancePolicy.normalizeLocale("ar"))
        assertEquals(AppearancePolicy.LOCALE_AR, AppearancePolicy.normalizeLocale("ar-EG"))
        assertEquals(AppearancePolicy.LOCALE_AR, AppearancePolicy.normalizeLocale("ar_EG"))
        assertEquals(AppearancePolicy.LOCALE_EN, AppearancePolicy.normalizeLocale("EN-us"))
        assertEquals(AppearancePolicy.LOCALE_ES, AppearancePolicy.normalizeLocale("es"))
        assertEquals(AppearancePolicy.LOCALE_ES, AppearancePolicy.normalizeLocale("es-MX"))
        assertEquals(AppearancePolicy.LOCALE_DE, AppearancePolicy.normalizeLocale("de"))
        assertEquals(AppearancePolicy.LOCALE_DE, AppearancePolicy.normalizeLocale("de_AT"))
        assertEquals(AppearancePolicy.LOCALE_FR, AppearancePolicy.normalizeLocale("fr"))
        assertEquals(AppearancePolicy.LOCALE_FR, AppearancePolicy.normalizeLocale("fr-CA"))
        assertEquals(AppearancePolicy.LOCALE_IT, AppearancePolicy.normalizeLocale("it"))
        assertEquals(AppearancePolicy.LOCALE_IT, AppearancePolicy.normalizeLocale("it-CH"))
        assertEquals(AppearancePolicy.LOCALE_RU, AppearancePolicy.normalizeLocale("ru"))
        assertEquals(AppearancePolicy.LOCALE_RU, AppearancePolicy.normalizeLocale("ru-RU"))
        assertEquals(AppearancePolicy.LOCALE_SYSTEM, AppearancePolicy.normalizeLocale("pt"))
    }

    @Test
    fun localeHelpersResolveTagsAndEffectiveLocales() {
        assertFalse(AppearancePolicy.isEffectiveArabic(AppearancePolicy.LOCALE_SYSTEM, "en"))
        assertTrue(AppearancePolicy.isEffectiveArabic(AppearancePolicy.LOCALE_SYSTEM, "ar-EG"))
        assertEquals(AppearancePolicy.LOCALE_ES, AppearancePolicy.effectiveLocale(AppearancePolicy.LOCALE_SYSTEM, "es-ES"))
        assertEquals(AppearancePolicy.LOCALE_RU, AppearancePolicy.effectiveLocale(AppearancePolicy.LOCALE_RU, "en"))

        assertEquals(
            AppearancePolicy.LOCALE_AR,
            AppearancePolicy.nextToggledLocale(AppearancePolicy.LOCALE_SYSTEM, "en")
        )
        assertEquals(
            AppearancePolicy.LOCALE_EN,
            AppearancePolicy.nextToggledLocale(AppearancePolicy.LOCALE_SYSTEM, "ar")
        )
        assertEquals(
            AppearancePolicy.LOCALE_EN,
            AppearancePolicy.nextToggledLocale(AppearancePolicy.LOCALE_AR, "en")
        )
        assertEquals(
            AppearancePolicy.LOCALE_AR,
            AppearancePolicy.nextToggledLocale(AppearancePolicy.LOCALE_EN, "ar")
        )
        assertEquals("ar", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_AR))
        assertEquals("en", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_EN))
        assertEquals("es", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_ES))
        assertEquals("de", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_DE))
        assertEquals("fr", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_FR))
        assertEquals("it", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_IT))
        assertEquals("ru", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_RU))
        assertEquals("", AppearancePolicy.toLanguageTag(AppearancePolicy.LOCALE_SYSTEM))
    }

    @Test
    fun normalizeButtonStyleAlwaysEnforces2D() {
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle(null))
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle(""))
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle("tactile"))
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle("2d"))
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle(" 2D "))
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle("3D"))
        assertEquals(AppearancePolicy.BUTTON_STYLE_2D, AppearancePolicy.normalizeButtonStyle("3d"))
    }

    @Test
    fun buttonStyleRemainsFlat2D() {
        assertFalse(AppearancePolicy.is3D(AppearancePolicy.BUTTON_STYLE_3D))
        assertFalse(AppearancePolicy.is3D(AppearancePolicy.BUTTON_STYLE_2D))
        assertFalse(AppearancePolicy.is3D(null))

        assertEquals(
            AppearancePolicy.BUTTON_STYLE_2D,
            AppearancePolicy.nextToggledButtonStyle(AppearancePolicy.BUTTON_STYLE_3D)
        )
        assertEquals(
            AppearancePolicy.BUTTON_STYLE_2D,
            AppearancePolicy.nextToggledButtonStyle(AppearancePolicy.BUTTON_STYLE_2D)
        )
    }
}
