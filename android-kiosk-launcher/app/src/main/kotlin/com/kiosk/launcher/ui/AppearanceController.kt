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

    private val baseMinHeights = java.util.WeakHashMap<android.widget.Button, Int>()

    fun applyButtonStyle(rootView: android.view.View?, buttonStyle: String = AppearancePolicy.BUTTON_STYLE_2D) {
        if (rootView == null) return
        applyFlatRecursively(rootView)
        equalizeHorizontalButtonRows(rootView)
    }

    private fun applyFlatRecursively(view: android.view.View) {
        if (view is com.google.android.material.button.MaterialButton) {
            applyFlatToButton(view)
        } else if (view is android.widget.Button) {
            applyFlatToButton(view)
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                applyFlatRecursively(view.getChildAt(i))
            }
        }
    }

    private fun applyFlatToButton(view: android.widget.Button) {
        view.stateListAnimator = null
        view.elevation = 0f
        view.translationZ = 0f
        view.translationY = 0f
        view.scaleX = 1.0f
        view.scaleY = 1.0f
    }

    /**
     * Ensures side-by-side buttons in horizontal LinearLayouts grow cleanly to wrap multi-line
     * labels without clipping and always share the tallest sibling's height.
     */
    fun equalizeHorizontalButtonRows(rootView: android.view.View?) {
        if (rootView !is android.view.ViewGroup) return
        if (rootView is android.widget.LinearLayout &&
            rootView.orientation == android.widget.LinearLayout.HORIZONTAL
        ) {
            val buttons = mutableListOf<android.widget.Button>()
            for (i in 0 until rootView.childCount) {
                val child = rootView.getChildAt(i)
                if (child is android.widget.Button) {
                    buttons += child
                }
            }
            if (buttons.size >= 2) {
                buttons.forEach { btn ->
                    if (!baseMinHeights.containsKey(btn)) {
                        baseMinHeights[btn] = maxOf(btn.minHeight, btn.minimumHeight)
                    }
                }
                rootView.post { syncRowButtonHeights(rootView) }
                if (rootView.getTag(TAG_EQUALIZER_ATTACHED) != true) {
                    rootView.setTag(TAG_EQUALIZER_ATTACHED, true)
                    rootView.addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
                        if ((right - left) != (oldRight - oldLeft) && v is android.widget.LinearLayout) {
                            v.post { syncRowButtonHeights(v) }
                        }
                    }
                }
            }
        }
        for (i in 0 until rootView.childCount) {
            equalizeHorizontalButtonRows(rootView.getChildAt(i))
        }
    }

    private fun syncRowButtonHeights(row: android.widget.LinearLayout) {
        val visibleButtons = mutableListOf<android.widget.Button>()
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i)
            if (child is android.widget.Button &&
                child.visibility == android.view.View.VISIBLE &&
                child.width > 0
            ) {
                visibleButtons += child
            }
        }
        if (visibleButtons.size < 2) return

        var targetHeight = 0
        for (btn in visibleButtons) {
            val baseMin = baseMinHeights[btn] ?: maxOf(btn.minHeight, btn.minimumHeight)
            btn.minHeight = baseMin
            btn.minimumHeight = baseMin
            val widthSpec = android.view.View.MeasureSpec.makeMeasureSpec(
                btn.width,
                android.view.View.MeasureSpec.EXACTLY
            )
            val heightSpec = android.view.View.MeasureSpec.makeMeasureSpec(
                0,
                android.view.View.MeasureSpec.UNSPECIFIED
            )
            btn.measure(widthSpec, heightSpec)
            if (btn.measuredHeight > targetHeight) {
                targetHeight = btn.measuredHeight
            }
        }
        if (targetHeight <= 0) return

        var changed = false
        for (btn in visibleButtons) {
            if (btn.minHeight != targetHeight || btn.minimumHeight != targetHeight || btn.height != targetHeight) {
                btn.minHeight = targetHeight
                btn.minimumHeight = targetHeight
                changed = true
            }
        }
        if (changed) {
            row.requestLayout()
        }
    }

    private const val TAG_EQUALIZER_ATTACHED = 0x49434F53
}
