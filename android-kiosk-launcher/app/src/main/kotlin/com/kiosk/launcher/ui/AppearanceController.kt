package com.kiosk.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputLayout
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppearancePolicy
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import com.kiosk.launcher.data.MaterialYouPaletteResolver
import java.util.Locale

/**
 * Applies persisted Day/Night theme, multi-language locale selection, global lock-screen
 * [LockTheme] surface tinting, and [LockAccent] colors uniformly across every Activity,
 * BottomSheetDialog, AlertDialog, dynamic row, chart, input, badge, and button.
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

    fun effectiveLocale(context: Context, prefs: KioskPreferences): String {
        val sysLang = currentLocale(context).language
        return AppearancePolicy.effectiveLocale(prefs.appLocale, sysLang)
    }

    fun showLanguagePickerDialog(
        activity: Activity,
        prefs: KioskPreferences,
        onSelected: (chosenLocale: String, displayName: String) -> Unit = { _, _ -> }
    ) {
        val optionCodes = listOf(AppearancePolicy.LOCALE_SYSTEM) + AppearancePolicy.SUPPORTED_LOCALES
        val optionLabels = arrayOf(
            activity.getString(R.string.locale_system_default),
            "English",
            "العربية (مصر)",
            "Español",
            "Deutsch",
            "Français",
            "Italiano",
            "Русский",
        )
        val currentNormalized = AppearancePolicy.normalizeLocale(prefs.appLocale)
        val checkedIdx = optionCodes.indexOf(currentNormalized).coerceAtLeast(0)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.locale_picker_title)
            .setSingleChoiceItems(optionLabels, checkedIdx) { dlg, which ->
                val chosenCode = optionCodes[which]
                val chosenLabel = optionLabels[which]
                prefs.appLocale = chosenCode
                prefs.logPolicy(activity.getString(R.string.log_locale_changed_fmt, chosenLabel))
                onSelected(chosenCode, chosenLabel)
                applyLocale(chosenCode)
                dlg.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        applyToDialog(dialog, prefs)
    }

    fun currentLocale(context: Context): Locale =
        ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: Locale.getDefault()

    fun palette(context: Context, prefs: KioskPreferences): AppThemePalette.ResolvedPalette {
        val isDark = isEffectiveDark(context, prefs)
        val useMaterialYou = prefs.materialYouEnabled
        val dynamicTokens = if (useMaterialYou) MaterialYouPaletteResolver.resolve(context, isDark) else null
        return AppThemePalette.resolve(
            themeId = prefs.lockTheme,
            accentId = prefs.lockAccent,
            isDark = isDark,
            amoledEnabled = prefs.amoledEnabled,
            materialYouEnabled = useMaterialYou,
            dynamicTokens = dynamicTokens
        )
    }

    /**
     * Applies the active [LockTheme] surface tinting, optional AMOLED pure-black layer,
     * and [LockAccent] accent colors (or Material You dynamic wallpaper colors) globally
     * across the entire Activity tree.
     */
    fun applyGlobalTheme(
        activity: Activity,
        prefs: KioskPreferences,
        rootView: View? = activity.findViewById(android.R.id.content),
        force: Boolean = false
    ) {
        val p = palette(activity, prefs)
        val signature =
            "${p.theme.id}|${p.accent.id}|${p.isDark}|${p.isAmoled}|${p.isMaterialYou}|${p.isMaterialYouLive}|${p.uiAccent}|${prefs.buttonStyle}"
        activity.window?.let { win ->
            val decor = win.decorView
            if (force || decor.getTag(R.id.tag_theme_signature) != signature) {
                win.setBackgroundDrawable(ColorDrawable(p.windowBg))
                win.statusBarColor = p.windowBg
                val hasBottomDock = activity is AdminSettingsActivity ||
                    activity is SelfImprovementActivity ||
                    activity is DiagnosticsActivity ||
                    activity is KioskLauncherActivity
                win.navigationBarColor = if (hasBottomDock) p.navBarBg else p.windowBg
                WindowInsetsControllerCompat(win, decor).apply {
                    isAppearanceLightStatusBars = !p.isDark
                    isAppearanceLightNavigationBars = !p.isDark
                }
                decor.setTag(R.id.tag_theme_signature, signature)
            }
        }

        val target = rootView ?: return
        if (!force && target.getTag(R.id.tag_theme_signature) == signature) {
            return
        }
        applyGlobalRecursively(target, p)
        applySpecialActivityViews(activity, target, p)
        applyButtonStyle(target, prefs.buttonStyle)
        target.setTag(R.id.tag_theme_signature, signature)
    }

    /**
     * Synchronizes any dynamically inflated container (list cards, habit/task rows,
     * folder tiles, admin toggle rows) directly with the active palette.
     */
    fun applyViewTree(rootView: View, prefs: KioskPreferences) {
        val p = palette(rootView.context, prefs)
        applyGlobalRecursively(rootView, p)
        applyButtonStyle(rootView, prefs.buttonStyle)
    }

    fun applyToDialog(dialog: AlertDialog, prefs: KioskPreferences) {
        val ctx = dialog.context
        val p = palette(ctx, prefs)
        dialog.window?.let { win ->
            win.navigationBarColor = p.cardBg
            val surfaceBg = GradientDrawable().apply {
                cornerRadius = ctx.dp(22).toFloat()
                setColor(p.cardBg)
                setStroke(ctx.dp(1), p.cardStroke)
            }
            win.setBackgroundDrawable(surfaceBg)
            applyGlobalRecursively(win.decorView, p)
            applyButtonStyle(win.decorView, prefs.buttonStyle)
        }

        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.apply {
            setTextColor(p.uiAccent)
        }
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.apply {
            setTextColor(p.secondaryText)
        }
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.apply {
            setTextColor(p.secondaryText)
        }
    }

    fun applyToBottomSheet(dialog: BottomSheetDialog, prefs: KioskPreferences) {
        val ctx = dialog.context
        val p = palette(ctx, prefs)
        val win = dialog.window ?: return
        win.navigationBarColor = p.cardBg
        WindowInsetsControllerCompat(win, win.decorView).isAppearanceLightNavigationBars = !p.isDark

        val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        if (sheet != null) {
            val topRadius = ctx.dp(24).toFloat()
            sheet.background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(
                    topRadius, topRadius,
                    topRadius, topRadius,
                    0f, 0f,
                    0f, 0f
                )
                setColor(p.cardBg)
                setStroke(ctx.dp(1), p.cardStroke)
            }
            applyGlobalRecursively(sheet, p)
            applyButtonStyle(sheet, prefs.buttonStyle)
        } else {
            applyGlobalRecursively(win.decorView, p)
            applyButtonStyle(win.decorView, prefs.buttonStyle)
        }
    }

    fun applySwitchPalette(
        sw: SwitchMaterial,
        palette: AppThemePalette.ResolvedPalette,
        forceDarkSurface: Boolean = false
    ) {
        val checkedThumb = if (forceDarkSurface) palette.rawAccent else palette.switchCheckedThumb
        val checkedTrack = if (forceDarkSurface) {
            AppThemePalette.withAlpha(palette.rawAccent, 0x73)
        } else {
            AppThemePalette.withAlpha(palette.switchCheckedTrack, 0x80)
        }
        val uncheckedThumb = if (forceDarkSurface) 0xFFE5E5E5.toInt() else palette.switchUncheckedThumb
        val uncheckedTrack = if (forceDarkSurface) 0xFF404040.toInt() else palette.switchUncheckedTrack

        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        sw.thumbTintList = ColorStateList(states, intArrayOf(checkedThumb, uncheckedThumb))
        sw.trackTintList = ColorStateList(states, intArrayOf(checkedTrack, uncheckedTrack))
    }

    fun buildThemeCardDrawable(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        cornerDp: Int = 20
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = context.dp(cornerDp).toFloat()
        setColor(palette.cardBg)
        setStroke(context.dp(1), palette.cardStroke)
    }

    fun buildThemeInputDrawable(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        cornerDp: Int = 14
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = context.dp(cornerDp).toFloat()
        setColor(palette.surfaceAlt)
        setStroke(context.dp(1), palette.cardStroke)
    }

    fun buildThemePillDrawable(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        cornerDp: Int = 14
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = context.dp(cornerDp).toFloat()
        setColor(palette.pillBg)
        setStroke(context.dp(1), palette.pillStroke)
    }

    fun buildThemeAccentBannerDrawable(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        cornerDp: Int = 16
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = context.dp(cornerDp).toFloat()
        setColor(palette.accentSoft)
        setStroke(context.dp(1), palette.uiAccent)
    }

    fun styleSegmentedGroup(
        group: MaterialButtonToggleGroup,
        palette: AppThemePalette.ResolvedPalette
    ) {
        val checkedId = group.checkedButtonId
        val colors = cachedPaletteColors(palette)
        for (i in 0 until group.childCount) {
            val btn = group.getChildAt(i) as? MaterialButton ?: continue
            val isChecked = btn.id == checkedId || btn.isChecked
            btn.backgroundTintList = colors.segmentedBg
            btn.setTextColor(colors.segmentedFg)
            btn.iconTint = colors.segmentedFg
            btn.strokeWidth = btn.context.dp(1)
            btn.strokeColor = colors.segmentedStroke
            btn.isChecked = isChecked
        }
    }

    private class CachedPaletteColors(
        val accentSingle: ColorStateList,
        val primaryTextSingle: ColorStateList,
        val secondaryTextSingle: ColorStateList,
        val dividerSingle: ColorStateList,
        val pillBgSingle: ColorStateList,
        val pillStrokeSingle: ColorStateList,
        val primaryButtonBgSingle: ColorStateList,
        val primaryButtonFgSingle: ColorStateList,
        val secondaryButtonBgSingle: ColorStateList,
        val cardStrokeSingle: ColorStateList,
        val checkTint: ColorStateList,
        val navTint: ColorStateList,
        val segmentedBg: ColorStateList,
        val segmentedFg: ColorStateList,
        val segmentedStroke: ColorStateList
    )

    private var lastColorKey: String? = null
    private var lastColorCache: CachedPaletteColors? = null

    private fun cachedPaletteColors(p: AppThemePalette.ResolvedPalette): CachedPaletteColors {
        val key = "${p.theme.id}|${p.accent.id}|${p.isDark}|${p.isAmoled}|${p.isMaterialYou}|${p.isMaterialYouLive}|${p.uiAccent}"
        lastColorCache?.let { if (lastColorKey == key) return it }
        val checkedStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val built = CachedPaletteColors(
            accentSingle = ColorStateList.valueOf(p.uiAccent),
            primaryTextSingle = ColorStateList.valueOf(p.primaryText),
            secondaryTextSingle = ColorStateList.valueOf(p.secondaryText),
            dividerSingle = ColorStateList.valueOf(p.divider),
            pillBgSingle = ColorStateList.valueOf(p.pillBg),
            pillStrokeSingle = ColorStateList.valueOf(p.pillStroke),
            primaryButtonBgSingle = ColorStateList.valueOf(p.primaryButtonBg),
            primaryButtonFgSingle = ColorStateList.valueOf(p.primaryButtonFg),
            secondaryButtonBgSingle = ColorStateList.valueOf(p.secondaryButtonBg),
            cardStrokeSingle = ColorStateList.valueOf(p.cardStroke),
            checkTint = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.secondaryText)),
            navTint = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.secondaryText)),
            segmentedBg = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.surfaceAlt)),
            segmentedFg = ColorStateList(checkedStates, intArrayOf(p.onAccent, p.primaryText)),
            segmentedStroke = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.cardStroke))
        )
        lastColorKey = key
        lastColorCache = built
        return built
    }

    private fun applyGlobalRecursively(view: View, p: AppThemePalette.ResolvedPalette) {
        val colors = cachedPaletteColors(p)
        applySurfaceRoleByTag(view, p, colors)

        when (view) {
            is MaterialToolbar -> {
                view.setBackgroundColor(p.windowBg)
                view.setTitleTextColor(p.primaryText)
                view.setNavigationIconTint(p.primaryText)
            }
            is BottomNavigationView -> {
                view.setBackgroundColor(p.navBarBg)
                view.itemIconTintList = colors.navTint
                view.itemTextColor = colors.navTint
            }
            is MaterialCardView -> {
                if (view.id == R.id.detoxBanner) {
                    view.setCardBackgroundColor(p.accentSoft)
                    view.strokeColor = p.uiAccent
                    view.strokeWidth = view.context.dp(1)
                } else {
                    view.setCardBackgroundColor(p.cardBg)
                    view.strokeColor = p.cardStroke
                    view.strokeWidth = view.context.dp(1)
                }
            }
            is MaterialButtonToggleGroup -> {
                styleSegmentedGroup(view, p)
            }
            is SwitchMaterial -> {
                applySwitchPalette(view, p, forceDarkSurface = false)
            }
            is MaterialCheckBox -> {
                view.buttonTintList = colors.checkTint
                if (view.tag != "text_secondary" && view.tag != "text_danger") {
                    view.setTextColor(p.primaryText)
                }
            }
            is LinearProgressIndicator -> {
                if (view.id !in DANGER_PROGRESS_IDS) {
                    view.setIndicatorColor(p.uiAccent)
                    view.trackColor = p.surfaceAlt
                } else {
                    view.trackColor = p.divider
                }
            }
            is SeekBar -> {
                view.progressTintList = colors.accentSingle
                view.thumbTintList = colors.accentSingle
                view.progressBackgroundTintList = colors.dividerSingle
            }
            is ProgressBar -> {
                view.indeterminateTintList = colors.accentSingle
                view.progressTintList = colors.accentSingle
            }
            is Chip -> {
                view.chipBackgroundColor = colors.segmentedBg
                view.setTextColor(colors.segmentedFg)
                view.chipStrokeWidth = view.context.dp(1).toFloat()
                view.chipStrokeColor = colors.segmentedStroke
            }
            is TextInputLayout -> {
                view.boxStrokeColor = p.uiAccent
                view.hintTextColor = colors.accentSingle
                view.defaultHintTextColor = colors.secondaryTextSingle
                view.editText?.apply {
                    setTextColor(p.primaryText)
                    setHintTextColor(p.secondaryText)
                }
            }
            is FocusTimerRingView -> {
                view.setRingColors(track = p.surfaceAlt, active = p.uiAccent)
            }
            is PeakHoursBarView -> {
                view.applyPalette(
                    uiAccent = p.uiAccent,
                    accentSoft = p.accentSoft,
                    surfaceAlt = p.surfaceAlt,
                    secondaryText = p.secondaryText
                )
            }
            is HabitHeatmapView -> {
                view.applyPalette(
                    uiAccent = p.uiAccent,
                    surfaceAlt = p.surfaceAlt
                )
            }
            is GrowthChartView -> {
                view.setAccentColor(p.uiAccent)
            }
            is UsageAnalyticsChartView -> {
                view.applyPalette(
                    uiAccent = p.uiAccent,
                    grid = p.divider,
                    secondaryText = p.secondaryText,
                    cardBg = p.cardBg,
                    isDark = p.isDark
                )
            }
            is MaterialButton -> {
                if (view.parent !is MaterialButtonToggleGroup &&
                    view.id !in CUSTOM_STYLED_BUTTON_IDS &&
                    view.tag != ROLE_BTN_CUSTOM
                ) {
                    styleStandardButton(view, p, colors)
                }
            }
            is EditText -> {
                view.setTextColor(p.primaryText)
                view.setHintTextColor(p.secondaryText)
                view.highlightColor = AppThemePalette.withAlpha(p.uiAccent, 0x45)
                view.setLinkTextColor(p.uiAccent)
            }
            is TextView -> {
                view.setLinkTextColor(p.uiAccent)
            }
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyGlobalRecursively(view.getChildAt(i), p)
            }
        }
    }

    private fun applySurfaceRoleByTag(
        view: View,
        p: AppThemePalette.ResolvedPalette,
        colors: CachedPaletteColors
    ) {
        when (view.tag as? String) {
            ROLE_TONAL_CARD -> view.background = buildThemeCardDrawable(view.context, p, 20)
            ROLE_INPUT -> view.background = buildThemeInputDrawable(view.context, p, 14)
            ROLE_PILL -> view.background = buildThemePillDrawable(view.context, p, 14)
            ROLE_ACCENT_BANNER -> view.background = buildThemeAccentBannerDrawable(view.context, p, 16)
            ROLE_NAV_BAR -> view.setBackgroundColor(p.navBarBg)
            ROLE_DIVIDER -> view.setBackgroundColor(p.divider)
            ROLE_DRAG_HANDLE -> {
                view.background = GradientDrawable().apply {
                    cornerRadius = view.context.dp(4).toFloat()
                    setColor(p.cardStroke)
                }
            }
            ROLE_TEXT_PRIMARY -> (view as? TextView)?.setTextColor(p.primaryText)
            ROLE_TEXT_SECONDARY -> (view as? TextView)?.setTextColor(p.secondaryText)
            ROLE_TEXT_ACCENT -> (view as? TextView)?.setTextColor(p.uiAccent)
            ROLE_TINT_PRIMARY -> (view as? ImageView)?.imageTintList = colors.primaryTextSingle
            ROLE_TINT_SECONDARY -> (view as? ImageView)?.imageTintList = colors.secondaryTextSingle
            ROLE_TINT_ACCENT -> (view as? ImageView)?.imageTintList = colors.accentSingle
        }
    }

    private fun styleStandardButton(
        btn: MaterialButton,
        p: AppThemePalette.ResolvedPalette,
        colors: CachedPaletteColors
    ) {
        val tag = btn.tag as? String
        if (btn.id in DANGER_BUTTON_IDS || tag == ROLE_BTN_DANGER_SOLID || tag == ROLE_BTN_DANGER_OUTLINED) {
            val danger = ContextCompat.getColor(btn.context, R.color.danger)
            val dangerSoft = AppThemePalette.withAlpha(danger, if (p.isDark) 0x24 else 0x14)
            if (btn.id in SOLID_DANGER_BUTTON_IDS || tag == ROLE_BTN_DANGER_SOLID) {
                btn.backgroundTintList = ColorStateList.valueOf(danger)
                btn.setTextColor(Color.WHITE)
                btn.iconTint = ColorStateList.valueOf(Color.WHITE)
                btn.strokeWidth = 0
            } else {
                btn.backgroundTintList = ColorStateList.valueOf(dangerSoft)
                btn.setTextColor(danger)
                btn.iconTint = ColorStateList.valueOf(danger)
                btn.strokeWidth = btn.context.dp(1)
                btn.strokeColor = ColorStateList.valueOf(AppThemePalette.withAlpha(danger, 0x77))
            }
            return
        }

        val isTransparentTextBtn = tag == ROLE_BTN_TEXT ||
            btn.id in TEXT_BUTTON_IDS ||
            (btn.strokeWidth == 0 && (btn.backgroundTintList?.defaultColor ?: Color.TRANSPARENT) == Color.TRANSPARENT)

        when {
            btn.id in COMPACT_PILL_BUTTON_IDS || tag == ROLE_BTN_COMPACT_PILL -> {
                btn.backgroundTintList = colors.pillBgSingle
                btn.strokeColor = colors.pillStrokeSingle
                btn.strokeWidth = btn.context.dp(1)
                btn.setTextColor(p.primaryText)
                btn.iconTint = colors.accentSingle
            }
            isTransparentTextBtn -> {
                btn.setTextColor(p.uiAccent)
                btn.iconTint = colors.accentSingle
            }
            btn.id in PRIMARY_BUTTON_IDS || tag == ROLE_BTN_PRIMARY -> {
                btn.backgroundTintList = colors.primaryButtonBgSingle
                btn.setTextColor(p.primaryButtonFg)
                btn.iconTint = colors.primaryButtonFgSingle
                btn.strokeWidth = 0
            }
            else -> {
                // Every standard secondary/outlined action stays harmonious with the active theme
                btn.backgroundTintList = colors.secondaryButtonBgSingle
                btn.setTextColor(p.secondaryButtonFg)
                btn.iconTint = colors.accentSingle
                btn.strokeWidth = btn.context.dp(1)
                btn.strokeColor = colors.cardStrokeSingle
            }
        }
    }

    private fun applySpecialActivityViews(
        activity: Activity,
        root: View,
        p: AppThemePalette.ResolvedPalette
    ) {
        root.findViewById<View>(R.id.root)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.adminRoot)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.siRoot)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.diagnosticsRoot)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.checklistRoot)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.browserRoot)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.noteEditorRoot)?.setBackgroundColor(p.windowBg)
        root.findViewById<View>(R.id.browserEmptyState)?.setBackgroundColor(p.windowBg)

        root.findViewById<View>(R.id.adminBottomNav)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.adminNavDivider)?.setBackgroundColor(p.divider)
        root.findViewById<View>(R.id.focusBottomNav)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.focusBottomDivider)?.setBackgroundColor(p.divider)
        root.findViewById<View>(R.id.kioskBottomDock)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.kioskBottomDivider)?.setBackgroundColor(p.divider)
        root.findViewById<View>(R.id.diagnosticsBottomBar)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.diagnosticsBottomDivider)?.setBackgroundColor(p.divider)
        root.findViewById<View>(R.id.browserHeader)?.setBackgroundColor(p.windowBg)

        root.findViewById<View>(R.id.updateBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.modeBannerRow)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.pendingCooldownBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.ownerPendingCooldownBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.releaseFrictionResetBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.previewSetupBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.panicBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.blockedBanner)?.background = buildThemePillDrawable(activity, p, 16)
        root.findViewById<View>(R.id.customLockSummary)?.background = buildThemePillDrawable(activity, p, 14)
        root.findViewById<View>(R.id.homeAppSearchRow)?.background = buildThemeInputDrawable(activity, p, 16)
        root.findViewById<View>(R.id.browserUrlInput)?.background = buildThemeInputDrawable(activity, p, 14)

        root.findViewById<TextView>(R.id.streakValue)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.adminWindowStatus)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.releaseModeStatusText)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.updateCustomSourceToggle)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.siTodayFocusLine)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.siPeakHourBadge)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.siUrgeCountdown)?.setTextColor(p.uiAccent)
        root.findViewById<TextView>(R.id.usageKpiTotalBlocks)?.setTextColor(p.uiAccent)
    }

    /**
     * Styles the fullscreen focus dialog using the active [LockTheme] gradient & [LockAccent].
     */
    fun applyFocusDialogTheme(dialogRoot: View, prefs: KioskPreferences) {
        val p = palette(dialogRoot.context, prefs)
        dialogRoot.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(p.focusStartArgb, p.focusCenterArgb, p.focusEndArgb)
        )
        dialogRoot.findViewById<TextView>(R.id.focusDialogIntention)?.setTextColor(p.uiAccent)
        dialogRoot.findViewById<TextView>(R.id.focusDialogTimer)?.setTextColor(Color.WHITE)

        dialogRoot.findViewById<MaterialButton>(R.id.focusDialogToggle)?.apply {
            backgroundTintList = ColorStateList.valueOf(p.uiAccent)
            val ink = LockScreenConfig.contrastingInkFor(p.uiAccent)
            setTextColor(ink)
            iconTint = ColorStateList.valueOf(ink)
        }
        dialogRoot.findViewById<MaterialButton>(R.id.focusDialogComplete)?.apply {
            backgroundTintList = ColorStateList.valueOf(0x20FFFFFF)
            strokeWidth = context.dp(1)
            strokeColor = ColorStateList.valueOf(0x48FFFFFF)
            setTextColor(Color.WHITE)
        }
        dialogRoot.findViewById<MaterialButton>(R.id.focusDialogExit)?.setTextColor(0xFFD4D4D4.toInt())
        applyButtonStyle(dialogRoot, prefs.buttonStyle)
    }

    private val baseMinHeights = java.util.WeakHashMap<Button, Int>()

    fun applyButtonStyle(rootView: View?, buttonStyle: String = AppearancePolicy.BUTTON_STYLE_2D) {
        if (rootView == null) return
        applyFlatRecursively(rootView)
        equalizeHorizontalButtonRows(rootView)
    }

    private fun applyFlatRecursively(view: View) {
        if (view is Button) {
            applyFlatToButton(view)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyFlatRecursively(view.getChildAt(i))
            }
        }
    }

    private fun applyFlatToButton(view: Button) {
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
    fun equalizeHorizontalButtonRows(rootView: View?) {
        if (rootView !is ViewGroup) return
        if (rootView is LinearLayout &&
            rootView.orientation == LinearLayout.HORIZONTAL
        ) {
            val buttons = mutableListOf<Button>()
            for (i in 0 until rootView.childCount) {
                val child = rootView.getChildAt(i)
                if (child is Button) {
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
                if (rootView.getTag(R.id.tag_equalizer_attached) != true) {
                    rootView.setTag(R.id.tag_equalizer_attached, true)
                    rootView.addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
                        if ((right - left) != (oldRight - oldLeft) && v is LinearLayout) {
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

    private fun syncRowButtonHeights(row: LinearLayout) {
        val visibleButtons = mutableListOf<Button>()
        val rowSig = StringBuilder()
        rowSig.append(row.width).append('|')
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i)
            if (child is Button &&
                child.visibility == View.VISIBLE &&
                child.width > 0
            ) {
                visibleButtons += child
                rowSig.append(child.id).append(':').append(child.width).append(':')
                    .append(child.text?.toString()?.hashCode() ?: 0).append(';')
            }
        }
        if (visibleButtons.size < 2) return
        val sig = rowSig.toString()
        if (row.getTag(R.id.tag_equalizer_signature) == sig) return
        row.setTag(R.id.tag_equalizer_signature, sig)

        var targetHeight = 0
        for (btn in visibleButtons) {
            val baseMin = baseMinHeights[btn] ?: maxOf(btn.minHeight, btn.minimumHeight)
            btn.minHeight = baseMin
            btn.minimumHeight = baseMin
            val widthSpec = View.MeasureSpec.makeMeasureSpec(
                btn.width,
                View.MeasureSpec.EXACTLY
            )
            val heightSpec = View.MeasureSpec.makeMeasureSpec(
                0,
                View.MeasureSpec.UNSPECIFIED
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

    const val ROLE_TONAL_CARD = "surface_tonal_card"
    const val ROLE_INPUT = "surface_input"
    const val ROLE_PILL = "surface_pill"
    const val ROLE_ACCENT_BANNER = "surface_accent_banner"
    const val ROLE_NAV_BAR = "surface_nav_bar"
    const val ROLE_DIVIDER = "surface_divider"
    const val ROLE_DRAG_HANDLE = "drag_handle"
    const val ROLE_TEXT_PRIMARY = "text_primary"
    const val ROLE_TEXT_SECONDARY = "text_secondary"
    const val ROLE_TEXT_ACCENT = "text_accent"
    const val ROLE_TINT_PRIMARY = "tint_primary"
    const val ROLE_TINT_SECONDARY = "tint_secondary"
    const val ROLE_TINT_ACCENT = "tint_accent"
    const val ROLE_BTN_PRIMARY = "btn_primary"
    const val ROLE_BTN_TEXT = "btn_text"
    const val ROLE_BTN_COMPACT_PILL = "compact_pill"
    const val ROLE_BTN_DANGER_SOLID = "btn_danger_solid"
    const val ROLE_BTN_DANGER_OUTLINED = "btn_danger_outlined"
    const val ROLE_BTN_CUSTOM = "btn_custom_styled"

    private val DANGER_PROGRESS_IDS = setOf(
        R.id.holdRemoveProgress,
        R.id.folderHoldRemoveProgress
    )

    private val SOLID_DANGER_BUTTON_IDS = setOf(
        R.id.panicButton,
        R.id.browserPanicButton
    )

    private val DANGER_BUTTON_IDS = setOf(
        R.id.panicButton,
        R.id.browserPanicButton,
        R.id.releaseOwnerButton,
        R.id.securityOwnerActionButton,
        R.id.resetAppDataButton,
        R.id.siSlipReflectBtn,
        R.id.toolbarSosBtn,
        R.id.clearPanicButton
    )

    private val CUSTOM_STYLED_BUTTON_IDS = setOf(
        R.id.detoxPreset1h,
        R.id.detoxPreset6h,
        R.id.detoxPreset1d,
        R.id.detoxPreset7d,
        R.id.detoxPreset30d,
        R.id.detoxPreset90d
    )

    private val COMPACT_PILL_BUTTON_IDS = setOf(
        R.id.themeToggleButton,
        R.id.localeToggleButton,
        R.id.quickControlsButton,
        R.id.notesQuickJournalBtn,
        R.id.notesQuickGoalsBtn,
        R.id.notesQuickReflectionBtn,
        R.id.notesReminderBtn,
        R.id.reorderHomeButton,
        R.id.openBrowserHomeButton,
        R.id.hiddenAppsButton
    )

    private val TEXT_BUTTON_IDS = setOf(
        R.id.updateButton,
        R.id.modeActionButton,
        R.id.detoxPreviewDismiss,
        R.id.previewSetupDismissButton,
        R.id.releaseFrictionResetDismissButton,
        R.id.mindfulPauseButton,
        R.id.editAppIconButton,
        R.id.updateCustomSourceToggle,
        R.id.privacyTermsButton,
        R.id.siUrgeCloseBtn,
        R.id.tasksCompletedToggle
    )

    private val PRIMARY_BUTTON_IDS = setOf(
        R.id.markCleanDay,
        R.id.activateAdminButton,
        R.id.pendingCooldownCancelButton,
        R.id.ownerPendingCooldownCancelButton,
        R.id.previewSetupActionButton,
        R.id.checklistCompleteButton,
        R.id.domainsSave,
        R.id.scheduleSave,
        R.id.siStartFocusBtn,
        R.id.siUrgeVictoryBtn,
        R.id.habitOpenSheetBtn,
        R.id.taskOpenSheetBtn,
        R.id.goalOpenSheetBtn,
        R.id.noteNewBtn,
        R.id.siActiveBannerOpenBtn,
        R.id.diagnosticsExport,
        R.id.browserGoButton,
        R.id.updateInstallButton,
        R.id.lockPreviewButton,
        R.id.openSystemSettingsButton,
        R.id.backupImportButton,
        R.id.editAllowedAppsButton,
        R.id.heSaveBtn,
        R.id.teSaveBtn,
        R.id.geSaveBtn,
        R.id.flStartBtn
    )
}
