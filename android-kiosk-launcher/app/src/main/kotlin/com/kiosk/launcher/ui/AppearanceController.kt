package com.kiosk.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import com.google.android.material.appbar.MaterialToolbar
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
import java.util.Locale

/**
 * Applies persisted Day/Night theme, multi-language locale selection, global lock-screen
 * [LockTheme] surface tinting and [LockAccent] colors across all screens and dialogs.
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

    fun palette(context: Context, prefs: KioskPreferences): AppThemePalette.ResolvedPalette =
        AppThemePalette.resolve(
            themeId = prefs.lockTheme,
            accentId = prefs.lockAccent,
            isDark = isEffectiveDark(context, prefs)
        )

    /**
     * Applies the active [LockTheme] dark-surface tinting and [LockAccent] accent colors
     * globally across the entire Activity tree, system bars, and custom buttons.
     */
    fun applyGlobalTheme(
        activity: Activity,
        prefs: KioskPreferences,
        rootView: View? = activity.findViewById(android.R.id.content),
        force: Boolean = false
    ) {
        val p = palette(activity, prefs)
        val signature = "${p.theme.id}|${p.accent.id}|${p.isDark}|${prefs.buttonStyle}"
        activity.window?.let { win ->
            val decor = win.decorView
            if (force || decor.getTag(R.id.tag_theme_signature) != signature) {
                win.setBackgroundDrawable(ColorDrawable(p.windowBg))
                win.statusBarColor = p.windowBg
                win.navigationBarColor = if (activity is AdminSettingsActivity) p.navBarBg else p.windowBg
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

    fun applyToDialog(dialog: AlertDialog, prefs: KioskPreferences) {
        val ctx = dialog.context
        val p = palette(ctx, prefs)
        dialog.window?.decorView?.let { decor ->
            applyGlobalRecursively(decor, p)
            applyButtonStyle(decor, prefs.buttonStyle)
        }
        val surfaceBg = GradientDrawable().apply {
            cornerRadius = ctx.dp(22).toFloat()
            setColor(p.cardBg)
            setStroke(ctx.dp(1), p.cardStroke)
        }
        dialog.window?.setBackgroundDrawable(surfaceBg)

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
        val uncheckedThumb = if (forceDarkSurface) 0xFFF1F5F9.toInt() else palette.switchUncheckedThumb
        val uncheckedTrack = if (forceDarkSurface) 0xFF475569.toInt() else palette.switchUncheckedTrack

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
        cornerDp: Int = 18
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = context.dp(cornerDp).toFloat()
        setColor(palette.cardBg)
        setStroke(context.dp(1), palette.cardStroke)
    }

    fun buildThemePillDrawable(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        cornerDp: Int = 12
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = context.dp(cornerDp).toFloat()
        setColor(palette.pillBg)
        setStroke(context.dp(1), palette.pillStroke)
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
        val secondaryTextSingle: ColorStateList,
        val pillBgSingle: ColorStateList,
        val pillStrokeSingle: ColorStateList,
        val primaryButtonBgSingle: ColorStateList,
        val primaryButtonFgSingle: ColorStateList,
        val secondaryButtonBgSingle: ColorStateList,
        val cardStrokeSingle: ColorStateList,
        val checkTint: ColorStateList,
        val segmentedBg: ColorStateList,
        val segmentedFg: ColorStateList,
        val segmentedStroke: ColorStateList
    )

    private var lastColorKey: String? = null
    private var lastColorCache: CachedPaletteColors? = null

    private fun cachedPaletteColors(p: AppThemePalette.ResolvedPalette): CachedPaletteColors {
        val key = "${p.theme.id}|${p.accent.id}|${p.isDark}"
        lastColorCache?.let { if (lastColorKey == key) return it }
        val checkedStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val built = CachedPaletteColors(
            accentSingle = ColorStateList.valueOf(p.uiAccent),
            secondaryTextSingle = ColorStateList.valueOf(p.secondaryText),
            pillBgSingle = ColorStateList.valueOf(p.pillBg),
            pillStrokeSingle = ColorStateList.valueOf(p.pillStroke),
            primaryButtonBgSingle = ColorStateList.valueOf(p.primaryButtonBg),
            primaryButtonFgSingle = ColorStateList.valueOf(p.primaryButtonFg),
            secondaryButtonBgSingle = ColorStateList.valueOf(p.secondaryButtonBg),
            cardStrokeSingle = ColorStateList.valueOf(p.cardStroke),
            checkTint = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.secondaryText)),
            segmentedBg = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.surfaceAlt)),
            segmentedFg = ColorStateList(checkedStates, intArrayOf(p.onAccent, p.primaryText)),
            segmentedStroke = ColorStateList(checkedStates, intArrayOf(p.uiAccent, p.cardStroke))
        )
        lastColorKey = key
        lastColorCache = built
        return built
    }

    private fun applyGlobalRecursively(view: View, p: AppThemePalette.ResolvedPalette) {
        when (view) {
            is MaterialToolbar -> {
                view.setBackgroundColor(p.windowBg)
                view.setTitleTextColor(p.primaryText)
                view.setNavigationIconTint(p.primaryText)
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
                view.buttonTintList = cachedPaletteColors(p).checkTint
            }
            is LinearProgressIndicator -> {
                if (view.id !in DANGER_PROGRESS_IDS) {
                    view.setIndicatorColor(p.uiAccent)
                    view.trackColor = p.divider
                }
            }
            is Chip -> {
                val colors = cachedPaletteColors(p)
                view.chipBackgroundColor = colors.segmentedBg
                view.setTextColor(colors.segmentedFg)
                view.chipStrokeWidth = view.context.dp(1).toFloat()
                view.chipStrokeColor = colors.segmentedStroke
            }
            is TextInputLayout -> {
                view.boxStrokeColor = p.uiAccent
                view.hintTextColor = cachedPaletteColors(p).accentSingle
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
                if (view.parent !is MaterialButtonToggleGroup && view.id !in CUSTOM_STYLED_BUTTON_IDS) {
                    styleStandardButton(view, p)
                }
            }
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyGlobalRecursively(view.getChildAt(i), p)
            }
        }
    }

    private fun styleStandardButton(btn: MaterialButton, p: AppThemePalette.ResolvedPalette) {
        if (btn.id in DANGER_BUTTON_IDS) {
            val danger = ContextCompat.getColor(btn.context, R.color.danger)
            if (btn.id == R.id.panicButton || btn.id == R.id.browserPanicButton) {
                btn.backgroundTintList = ColorStateList.valueOf(danger)
                btn.setTextColor(Color.WHITE)
                btn.iconTint = ColorStateList.valueOf(Color.WHITE)
            } else {
                btn.setTextColor(danger)
                btn.strokeColor = ColorStateList.valueOf(danger)
            }
            return
        }

        val colors = cachedPaletteColors(p)
        when {
            btn.id in COMPACT_PILL_BUTTON_IDS -> {
                btn.backgroundTintList = colors.pillBgSingle
                btn.strokeColor = colors.pillStrokeSingle
                btn.setTextColor(p.primaryText)
                btn.iconTint = colors.accentSingle
            }
            btn.id in TEXT_BUTTON_IDS -> {
                btn.setTextColor(p.uiAccent)
                btn.iconTint = colors.accentSingle
            }
            btn.id in PRIMARY_BUTTON_IDS -> {
                btn.backgroundTintList = colors.primaryButtonBgSingle
                btn.setTextColor(p.primaryButtonFg)
                btn.iconTint = colors.primaryButtonFgSingle
            }
            btn.id in OUTLINED_BUTTON_IDS -> {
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

        root.findViewById<View>(R.id.adminBottomNav)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.adminNavDivider)?.setBackgroundColor(p.divider)
        root.findViewById<View>(R.id.focusBottomNav)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.diagnosticsBottomBar)?.setBackgroundColor(p.navBarBg)
        root.findViewById<View>(R.id.browserHeader)?.setBackgroundColor(p.windowBg)

        root.findViewById<View>(R.id.updateBanner)?.background = buildThemePillDrawable(activity, p, 14)
        root.findViewById<View>(R.id.modeBannerRow)?.background = buildThemePillDrawable(activity, p, 14)
        root.findViewById<View>(R.id.pendingCooldownBanner)?.background = buildThemePillDrawable(activity, p, 14)
        root.findViewById<View>(R.id.ownerPendingCooldownBanner)?.background = buildThemePillDrawable(activity, p, 14)
        root.findViewById<View>(R.id.previewSetupBanner)?.background = buildThemePillDrawable(activity, p, 14)

        root.findViewById<TextView>(R.id.streakValue)?.setTextColor(p.uiAccent)
    }

    /**
     * Styles the fullscreen focus dialog using the active [LockTheme] gradient & [LockAccent].
     */
    fun applyFocusDialogTheme(dialogRoot: View, prefs: KioskPreferences) {
        val theme = LockScreenConfig.LockTheme.fromId(prefs.lockTheme)
        val accent = LockScreenConfig.LockAccent.fromId(prefs.lockAccent)
        dialogRoot.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
        )
        dialogRoot.findViewById<TextView>(R.id.focusDialogIntention)?.setTextColor(accent.colorArgb)
        dialogRoot.findViewById<TextView>(R.id.focusDialogTimer)?.setTextColor(Color.WHITE)

        dialogRoot.findViewById<MaterialButton>(R.id.focusDialogToggle)?.apply {
            backgroundTintList = ColorStateList.valueOf(accent.colorArgb)
            val ink = LockScreenConfig.contrastingInkFor(accent.colorArgb)
            setTextColor(ink)
            iconTint = ColorStateList.valueOf(ink)
        }
        dialogRoot.findViewById<MaterialButton>(R.id.focusDialogComplete)?.apply {
            backgroundTintList = ColorStateList.valueOf(0x20FFFFFF)
            strokeWidth = context.dp(1)
            strokeColor = ColorStateList.valueOf(0x48FFFFFF)
            setTextColor(Color.WHITE)
        }
        dialogRoot.findViewById<MaterialButton>(R.id.focusDialogExit)?.setTextColor(0xFFCBD5E1.toInt())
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

    private val DANGER_PROGRESS_IDS = setOf(
        R.id.holdRemoveProgress,
        R.id.folderHoldRemoveProgress
    )

    private val DANGER_BUTTON_IDS = setOf(
        R.id.panicButton,
        R.id.browserPanicButton,
        R.id.releaseOwnerButton,
        R.id.securityOwnerActionButton,
        R.id.resetAppDataButton,
        R.id.siSlipReflectBtn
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
        R.id.quickControlsButton
    )

    private val TEXT_BUTTON_IDS = setOf(
        R.id.updateButton,
        R.id.modeActionButton,
        R.id.detoxPreviewDismiss,
        R.id.previewSetupDismissButton,
        R.id.mindfulPauseButton,
        R.id.editAppIconButton,
        R.id.updateCustomSourceToggle,
        R.id.privacyTermsButton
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
        R.id.lockCustomizeSheetButton,
        R.id.siStartFocusBtn,
        R.id.siUrgeVictoryBtn,
        R.id.dnsApplyButton,
        R.id.diagnosticsCopy,
        R.id.browserGoButton,
        R.id.updateInstallButton
    )

    private val OUTLINED_BUTTON_IDS = setOf(
        R.id.focusButton,
        R.id.adminButton,
        R.id.reorderHomeButton,
        R.id.openBrowserHomeButton,
        R.id.copyCommandButton,
        R.id.securitySetupOwnerButton,
        R.id.securityUnlockSettingsButton,
        R.id.openSetupChecklistButton,
        R.id.checklistSkipButton,
        R.id.diagnosticsButton,
        R.id.openBrowserButton,
        R.id.openDisplaySettingsButton,
        R.id.lockPreviewButton,
        R.id.lockQuickAppsButton,
        R.id.adminLockPassButton,
        R.id.manageFoldersButton,
        R.id.reorderHomeIconsButton,
        R.id.changePinButton,
        R.id.appPinButton,
        R.id.backupExportButton,
        R.id.backupImportButton,
        R.id.updateCheckButton,
        R.id.openSystemSettingsButton,
        R.id.relockSystemAccessButton,
        R.id.diagnosticsRefresh,
        R.id.diagnosticsExport,
        R.id.browserBackButton,
        R.id.browserForwardButton,
        R.id.browserReloadButton,
        R.id.usagePermissionGrantButton,
        R.id.siMarkCleanBtn,
        R.id.siWhySaveBtn
    )
}
