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

    fun applyButtonStyle(rootView: android.view.View?, buttonStyle: String) {
        if (rootView == null) return
        val is3D = AppearancePolicy.is3D(buttonStyle)
        applyRecursively(rootView, is3D)
    }

    private fun applyRecursively(view: android.view.View, is3D: Boolean) {
        if (view is com.google.android.material.button.MaterialButton) {
            applyToMaterialButton(view, is3D)
        } else if (view is android.widget.Button) {
            applyToStandardButton(view, is3D)
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                applyRecursively(view.getChildAt(i), is3D)
            }
        }
    }

    private fun applyToMaterialButton(view: com.google.android.material.button.MaterialButton, is3D: Boolean) {
        if (is3D) {
            runCatching {
                view.stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(view.context, com.kiosk.launcher.R.animator.press_3d)
            }
            view.elevation = view.resources.displayMetrics.density * 2.5f
        } else {
            view.stateListAnimator = null
            view.elevation = 0f
            view.translationZ = 0f
            view.translationY = 0f
            view.scaleX = 1.0f
            view.scaleY = 1.0f
        }
    }

    private fun applyToStandardButton(view: android.widget.Button, is3D: Boolean) {
        if (is3D) {
            runCatching {
                view.stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(view.context, com.kiosk.launcher.R.animator.press_3d)
            }
            view.elevation = view.resources.displayMetrics.density * 2.0f
        } else {
            view.stateListAnimator = null
            view.elevation = 0f
            view.translationZ = 0f
            view.translationY = 0f
            view.scaleX = 1.0f
            view.scaleY = 1.0f
        }
    }

    fun updateToolbarButtonStyleMenu(toolbar: com.google.android.material.appbar.MaterialToolbar?, buttonStyle: String) {
        if (toolbar == null) return
        val item = toolbar.menu.findItem(com.kiosk.launcher.R.id.actionToggleButtonStyle) ?: return
        val is3D = AppearancePolicy.is3D(buttonStyle)
        if (is3D) {
            item.setIcon(com.kiosk.launcher.R.drawable.ic_button_style_3d)
            item.setTitle(com.kiosk.launcher.R.string.button_style_3d)
            androidx.core.view.MenuItemCompat.setContentDescription(
                item,
                toolbar.context.getString(com.kiosk.launcher.R.string.button_style_switch_to_2d)
            )
        } else {
            item.setIcon(com.kiosk.launcher.R.drawable.ic_button_style_2d)
            item.setTitle(com.kiosk.launcher.R.string.button_style_2d)
            androidx.core.view.MenuItemCompat.setContentDescription(
                item,
                toolbar.context.getString(com.kiosk.launcher.R.string.button_style_switch_to_3d)
            )
        }
    }
}
