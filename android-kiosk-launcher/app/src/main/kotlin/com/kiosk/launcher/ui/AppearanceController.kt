package com.kiosk.launcher.ui

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import com.kiosk.launcher.admin.AppearancePolicy
import com.kiosk.launcher.data.KioskPreferences
import java.util.Locale

/**
 * Applies persisted Day/Night theme and English / Egyptian Arabic locale choices via
 * AppCompatDelegate so configuration changes survive cold starts and app updates.
 */
object AppearanceController {

    fun applyOnAppStart(prefs: KioskPreferences) {
        applyTheme(prefs.themeMode)
        if (prefs.appLocale != AppearancePolicy.LOCALE_SYSTEM) {
            applyLocale(prefs.appLocale)
        }
    }

    fun applyAll(prefs: KioskPreferences) {
        applyTheme(prefs.themeMode)
        applyLocale(prefs.appLocale)
    }

    fun applyTheme(themeMode: String) {
        val target = when (AppearancePolicy.normalizeThemeMode(themeMode)) {
            AppearancePolicy.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            AppearancePolicy.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != target) {
            AppCompatDelegate.setDefaultNightMode(target)
        }
    }

    fun applyLocale(appLocale: String) {
        val tag = AppearancePolicy.toLanguageTag(appLocale)
        val target = if (tag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != target.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(target)
        }
    }

    fun isEffectiveDark(context: Context, prefs: KioskPreferences): Boolean {
        val uiNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return AppearancePolicy.isEffectiveDark(prefs.themeMode, uiNight)
    }

    fun isEffectiveArabic(context: Context, prefs: KioskPreferences): Boolean {
        val sysLang = currentLocale(context).language
        return AppearancePolicy.isEffectiveArabic(prefs.appLocale, sysLang)
    }

    fun currentLocale(context: Context): Locale =
        ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: Locale.getDefault()
}
