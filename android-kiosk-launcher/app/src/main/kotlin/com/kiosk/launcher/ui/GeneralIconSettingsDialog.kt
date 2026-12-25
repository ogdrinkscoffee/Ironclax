package com.kiosk.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppIconPresets.IconShape
import com.kiosk.launcher.data.AppIconPresets.IconStyleMode
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import java.util.Locale

/**
 * Dialog for configuring global / general app & folder icon settings:
 * - Minimalize all app & folder icons at once
 * - Monochrome launcher (desaturate all app icons)
 * - Global icon style (Auto / Mono / Solid / Invert)
 * - Global icon shape (Squircle / Rounded / Circle)
 * - Global icon accent (Theme / custom accent color)
 * - Reset/clear per-app & per-folder custom icon overrides so all icons follow general settings
 */
object GeneralIconSettingsDialog {

    fun summaryText(context: Context, prefs: KioskPreferences): String {
        val base = if (prefs.minimalistIconsEnabled) {
            val styleStr = context.getString(styleLabelRes(prefs.globalIconStyle))
            val shapeStr = context.getString(shapeLabelRes(prefs.globalIconShape))
            context.getString(R.string.general_icon_summary_minimal_fmt, styleStr, shapeStr)
        } else {
            context.getString(R.string.general_icon_summary_default)
        }
        return if (prefs.monochromeLauncher) {
            "$base · ${context.getString(R.string.general_icon_mono_suffix)}"
        } else {
            base
        }
    }

    fun show(
        activity: Activity,
        prefs: KioskPreferences,
        onChanged: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val palette = AppearanceController.palette(activity, prefs)

        var selectedMinimalist = prefs.minimalistIconsEnabled
        var selectedMonochrome = prefs.monochromeLauncher
        var selectedStyle = prefs.globalIconStyle
        var selectedShape = prefs.globalIconShape
        var selectedAccentId: String? = prefs.globalIconAccent

        val scrollView = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padH = activity.dp(18)
            val padV = activity.dp(12)
            setPadding(padH, padV, padH, padV)
        }
        scrollView.addView(root)

        // Live Preview Card (Sample App + Folder)
        val previewCard = LinearLayout(activity).apply {
            tag = AppearanceController.ROLE_PILL
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12))
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(14).toFloat()
                setColor(palette.pillBg)
                setStroke(activity.dp(1), palette.cardStroke)
            }
        }

        val appPreviewCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val previewAppIcon = ImageView(activity).apply {
            val size = activity.dp(52)
            layoutParams = LinearLayout.LayoutParams(size, size)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val previewAppLabel = TextView(activity).apply {
            text = activity.getString(R.string.general_icon_preview_app)
            textSize = 11.5f
            setTextColor(palette.primaryText)
            setPadding(0, activity.dp(6), 0, 0)
            gravity = Gravity.CENTER
        }
        appPreviewCol.addView(previewAppIcon)
        appPreviewCol.addView(previewAppLabel)

        val folderPreviewCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val previewFolderIcon = ImageView(activity).apply {
            val size = activity.dp(52)
            layoutParams = LinearLayout.LayoutParams(size, size)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val previewFolderLabel = TextView(activity).apply {
            text = activity.getString(R.string.general_icon_preview_folder)
            textSize = 11.5f
            setTextColor(palette.primaryText)
            setPadding(0, activity.dp(6), 0, 0)
            gravity = Gravity.CENTER
        }
        folderPreviewCol.addView(previewFolderIcon)
        folderPreviewCol.addView(previewFolderLabel)

        previewCard.addView(appPreviewCol)
        previewCard.addView(folderPreviewCol)
        root.addView(previewCard)

        fun updatePreview() {
            val sizePx = activity.dp(52)
            previewAppIcon.setImageDrawable(
                AppIconRenderer.renderGlobalPreviewApp(
                    context = activity,
                    prefs = prefs,
                    styleMode = selectedStyle,
                    shape = selectedShape,
                    customAccentId = selectedAccentId,
                    minimalist = selectedMinimalist,
                    monochrome = selectedMonochrome,
                    sizePx = sizePx
                )
            )
            previewFolderIcon.setImageDrawable(
                AppIconRenderer.renderGlobalPreviewFolder(
                    context = activity,
                    prefs = prefs,
                    styleMode = selectedStyle,
                    shape = selectedShape,
                    customAccentId = selectedAccentId,
                    minimalist = selectedMinimalist,
                    monochrome = selectedMonochrome,
                    sizePx = sizePx
                )
            )
        }

        // Toggle: Minimalize all app & folder icons
        val (minimalizeRow, minimalizeSwitch) = switchRowWithControl(
            activity = activity,
            titleRes = R.string.general_icon_minimalize_all_title,
            descRes = R.string.general_icon_minimalize_all_desc,
            initial = selectedMinimalist,
            palette = palette
        ) { checked ->
            selectedMinimalist = checked
            updatePreview()
        }
        root.addView(minimalizeRow)

        fun ensureMinimalistEnabledOnCustomization() {
            if (!selectedMinimalist) {
                selectedMinimalist = true
                minimalizeSwitch.isChecked = true
            }
        }

        // Toggle: Monochrome launcher
        root.addView(
            switchRow(
                activity = activity,
                titleRes = R.string.monochrome_launcher_title,
                descRes = R.string.monochrome_launcher_desc,
                initial = selectedMonochrome,
                palette = palette
            ) { checked ->
                selectedMonochrome = checked
                updatePreview()
            }
        )

        // Hint text
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.general_icon_style_hint)
            textSize = 11.5f
            setTextColor(palette.secondaryText)
            setPadding(0, activity.dp(8), 0, activity.dp(4))
        })

        // Global Icon Style row
        root.addView(sectionLabel(activity, R.string.general_icon_style_label, palette))
        val styleButtons = mutableListOf<Pair<IconStyleMode, MaterialButton>>()
        val styleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        fun syncStyleButtons() {
            styleButtons.forEach { (mode, btn) ->
                styleChoiceButton(btn, mode == selectedStyle, palette, activity)
            }
        }
        IconStyleMode.entries.forEachIndexed { idx, mode ->
            val btn = MaterialButton(activity).apply {
                tag = AppearanceController.ROLE_BTN_CUSTOM
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = activity.dp(4)
                }
                minHeight = activity.dp(40)
                minWidth = 0
                insetTop = 0
                insetBottom = 0
                setPadding(activity.dp(4), activity.dp(6), activity.dp(4), activity.dp(6))
                maxLines = 1
                text = activity.getString(styleLabelRes(mode))
                textSize = 11.5f
                cornerRadius = activity.dp(10)
                setOnClickListener {
                    it.hapticTick()
                    ensureMinimalistEnabledOnCustomization()
                    selectedStyle = mode
                    syncStyleButtons()
                    updatePreview()
                }
            }
            styleButtons.add(mode to btn)
            styleRow.addView(btn)
        }
        syncStyleButtons()
        root.addView(styleRow)

        // Global Icon Shape row
        root.addView(sectionLabel(activity, R.string.general_icon_shape_label, palette))
        val shapeButtons = mutableListOf<Pair<IconShape, MaterialButton>>()
        val shapeRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        fun syncShapeButtons() {
            shapeButtons.forEach { (shape, btn) ->
                styleChoiceButton(btn, shape == selectedShape, palette, activity)
            }
        }
        IconShape.entries.forEachIndexed { idx, shape ->
            val btn = MaterialButton(activity).apply {
                tag = AppearanceController.ROLE_BTN_CUSTOM
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = activity.dp(6)
                }
                minHeight = activity.dp(40)
                minWidth = 0
                insetTop = 0
                insetBottom = 0
                setPadding(activity.dp(6), activity.dp(6), activity.dp(6), activity.dp(6))
                maxLines = 1
                text = activity.getString(shapeLabelRes(shape))
                textSize = 11.5f
                cornerRadius = activity.dp(10)
                setOnClickListener {
                    it.hapticTick()
                    ensureMinimalistEnabledOnCustomization()
                    selectedShape = shape
                    syncShapeButtons()
                    updatePreview()
                }
            }
            shapeButtons.add(shape to btn)
            shapeRow.addView(btn)
        }
        syncShapeButtons()
        root.addView(shapeRow)

        // Global Icon Accent picker row
        root.addView(sectionLabel(activity, R.string.general_icon_accent_label, palette))
        val accentScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val accentContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        accentScroll.addView(accentContainer)
        root.addView(accentScroll)

        fun renderAccentOptions() {
            accentContainer.removeAllViews()
            fun addAccentChip(accent: LockAccent?, labelText: String) {
                val selected = selectedAccentId == accent?.id
                val chipLayout = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(activity.dp(6), activity.dp(4), activity.dp(6), activity.dp(4))
                    isClickable = true
                    isFocusable = true
                    minimumWidth = activity.dp(48)
                    minimumHeight = activity.dp(48)
                }
                val dotColor = if (accent == null) {
                    palette.uiAccent
                } else if (palette.isDark) {
                    accent.colorArgb
                } else {
                    AppThemePalette.lightReadableAccent(accent)
                }
                val dot = View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(activity.dp(28), activity.dp(28))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(dotColor)
                        setStroke(
                            activity.dp(if (selected) 3 else 1),
                            if (selected) palette.primaryText else palette.cardStroke
                        )
                    }
                }
                val label = TextView(activity).apply {
                    text = labelText
                    textSize = 10f
                    setTextColor(if (selected) palette.uiAccent else palette.secondaryText)
                    setPadding(0, activity.dp(2), 0, 0)
                }
                chipLayout.addView(dot)
                chipLayout.addView(label)
                chipLayout.setOnClickListener {
                    it.hapticTick()
                    ensureMinimalistEnabledOnCustomization()
                    selectedAccentId = accent?.id
                    renderAccentOptions()
                    updatePreview()
                }
                accentContainer.addView(chipLayout)
            }

            addAccentChip(null, activity.getString(R.string.icon_picker_accent_global))
            LockAccent.entries.forEach { accent ->
                addAccentChip(
                    accent,
                    activity.getString(LockScreenCustomizerSheet.accentLabelRes(accent))
                )
            }
        }
        renderAccentOptions()

        // Divider + Custom Overrides reset section
        root.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                activity.dp(1).coerceAtLeast(1)
            ).apply {
                topMargin = activity.dp(14)
                bottomMargin = activity.dp(10)
            }
            setBackgroundColor(palette.divider)
        })

        val customCountText = TextView(activity).apply {
            textSize = 12f
            setTextColor(palette.secondaryText)
            setPadding(0, 0, 0, activity.dp(8))
        }
        val resetCustomButton = MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            minHeight = activity.dp(42)
            cornerRadius = activity.dp(10)
        }
        fun refreshCustomOverridesStatus() {
            val customCount = prefs.appIconOverrides().size + prefs.folderIconOverrides().size
            if (customCount > 0) {
                customCountText.text = activity.getString(R.string.general_icon_custom_count_fmt, customCount)
                resetCustomButton.visibility = View.VISIBLE
                resetCustomButton.text = activity.getString(R.string.general_icon_reset_custom_btn, customCount)
                resetCustomButton.backgroundTintList = ColorStateList.valueOf(palette.pillBg)
                resetCustomButton.setTextColor(palette.uiAccent)
                resetCustomButton.strokeWidth = activity.dp(1)
                resetCustomButton.strokeColor = ColorStateList.valueOf(palette.uiAccent)
            } else {
                customCountText.text = activity.getString(R.string.general_icon_custom_none)
                resetCustomButton.visibility = View.GONE
            }
        }
        resetCustomButton.setOnClickListener {
            it.hapticTick()
            prefs.clearAllCustomIcons()
            AppIconRenderer.clearCache()
            refreshCustomOverridesStatus()
            Toast.makeText(activity, R.string.general_icon_reset_custom_done, Toast.LENGTH_SHORT).show()
            onChanged()
        }
        refreshCustomOverridesStatus()
        root.addView(customCountText)
        root.addView(resetCustomButton)

        updatePreview()

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.general_icon_settings_title)
            .setView(scrollView)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.minimalistIconsEnabled = selectedMinimalist
                prefs.monochromeLauncher = selectedMonochrome
                prefs.globalIconStyle = selectedStyle
                prefs.globalIconShape = selectedShape
                prefs.globalIconAccent = selectedAccentId
                AppIconRenderer.clearCache()
                prefs.logPolicy(activity.getString(R.string.log_general_icons_updated))
                Toast.makeText(activity, R.string.general_icon_settings_saved, Toast.LENGTH_SHORT).show()
                onChanged()
            }
            .create()

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
            syncStyleButtons()
            syncShapeButtons()
            refreshCustomOverridesStatus()
        }
        dialog.show()
    }

    private fun styleLabelRes(mode: IconStyleMode): Int = when (mode) {
        IconStyleMode.THEME_AUTO -> R.string.icon_style_auto
        IconStyleMode.MONOCHROME -> R.string.icon_style_mono
        IconStyleMode.ACCENT_SOLID -> R.string.icon_style_solid
        IconStyleMode.INVERTED -> R.string.icon_style_inverted
    }

    private fun shapeLabelRes(shape: IconShape): Int = when (shape) {
        IconShape.SQUIRCLE -> R.string.icon_shape_squircle
        IconShape.ROUNDED -> R.string.icon_shape_rounded
        IconShape.CIRCLE -> R.string.icon_shape_circle
    }

    private fun sectionLabel(
        activity: Activity,
        textRes: Int,
        palette: AppThemePalette.ResolvedPalette
    ): TextView = TextView(activity).apply {
        text = activity.getString(textRes).uppercase(Locale.getDefault())
        textSize = 10.5f
        letterSpacing = 0.08f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(palette.secondaryText)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = activity.dp(12)
            bottomMargin = activity.dp(6)
        }
    }

    private fun styleChoiceButton(
        button: MaterialButton,
        selected: Boolean,
        palette: AppThemePalette.ResolvedPalette,
        context: Context
    ) {
        button.backgroundTintList = ColorStateList.valueOf(
            if (selected) palette.uiAccent else palette.pillBg
        )
        button.setTextColor(if (selected) palette.onAccent else palette.primaryText)
        button.strokeWidth = context.dp(if (selected) 0 else 1)
        button.strokeColor = ColorStateList.valueOf(palette.cardStroke)
        button.setTypeface(button.typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun switchRow(
        activity: Activity,
        titleRes: Int,
        descRes: Int,
        initial: Boolean,
        palette: AppThemePalette.ResolvedPalette,
        onToggle: (Boolean) -> Unit
    ): LinearLayout = switchRowWithControl(activity, titleRes, descRes, initial, palette, onToggle).first

    private fun switchRowWithControl(
        activity: Activity,
        titleRes: Int,
        descRes: Int,
        initial: Boolean,
        palette: AppThemePalette.ResolvedPalette,
        onToggle: (Boolean) -> Unit
    ): Pair<LinearLayout, SwitchMaterial> {
        lateinit var sw: SwitchMaterial
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = activity.dp(10)
            }
            setPadding(0, activity.dp(4), 0, activity.dp(4))
            val textCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = activity.dp(10)
                }
            }
            textCol.addView(TextView(activity).apply {
                text = activity.getString(titleRes)
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(palette.primaryText)
            })
            textCol.addView(TextView(activity).apply {
                text = activity.getString(descRes)
                textSize = 11f
                setTextColor(palette.secondaryText)
                setPadding(0, activity.dp(2), 0, 0)
            })
            sw = SwitchMaterial(activity).apply {
                isChecked = initial
                AppearanceController.applySwitchPalette(this, palette)
                setOnCheckedChangeListener { _, checked -> onToggle(checked) }
            }
            setOnClickListener { sw.toggle() }
            addView(textCol)
            addView(sw)
        }
        return row to sw
    }
}
