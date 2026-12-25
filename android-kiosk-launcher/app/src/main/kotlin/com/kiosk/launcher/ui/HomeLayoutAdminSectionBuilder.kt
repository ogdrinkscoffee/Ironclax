package com.kiosk.launcher.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.HomeLayoutPolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.MaterialYouPaletteResolver
import java.util.Locale

/**
 * Builds the separate Material You Dynamic Theme button section and the
 * Home Screen Layout, Icon/Row/Column sizing, Hidden Apps, Element Visibility,
 * and Whole-App Scale controls inside [AdminSettingsActivity].
 */
object HomeLayoutAdminSectionBuilder {

    private const val TAG_AMOLED_MODE_ROW = "amoled_mode_toggle_row"
    private const val TAG_MATERIAL_YOU = "material_you_section"
    private const val TAG_HOME_LAYOUT = "home_layout_controls_section"

    fun renderMaterialYouSection(
        activity: Activity,
        prefs: KioskPreferences,
        containerAfter: View,
        onChanged: () -> Unit
    ) {
        val parent = containerAfter.parent as? LinearLayout ?: return
        parent.findViewWithTag<View>(TAG_AMOLED_MODE_ROW)?.let { parent.removeView(it) }
        parent.findViewWithTag<View>(TAG_MATERIAL_YOU)?.let { parent.removeView(it) }

        val p = AppearanceController.palette(activity, prefs)
        val systemIsNight = (activity.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val isDark = AppearanceController.isEffectiveDark(activity, prefs)
        val amoledActive = isDark && prefs.amoledEnabled

        // Side-by-side [ AMOLED ] [ Light/Dark ] row directly under the 3x2 theme grid.
        val toggleRow = LinearLayout(activity).apply {
            tag = TAG_AMOLED_MODE_ROW
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = activity.dp(12)
            }
        }

        val amoledBtn = MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = activity.dp(4)
            }
            minHeight = activity.dp(44)
            minWidth = 0
            text = activity.getString(if (amoledActive) R.string.amoled_btn_on else R.string.amoled_btn_off)
            textSize = 12f
            setIconResource(R.drawable.ic_preset_41_moon)
            iconSize = activity.dp(16)
            cornerRadius = activity.dp(10)
            val bg = if (amoledActive) 0xFF000000.toInt() else p.pillBg
            val fg = if (amoledActive) p.uiAccent else p.primaryText
            backgroundTintList = ColorStateList.valueOf(bg)
            setTextColor(fg)
            iconTint = ColorStateList.valueOf(fg)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(if (amoledActive) p.uiAccent else p.cardStroke)
            setOnClickListener {
                val turningOn = !(isDark && prefs.amoledEnabled)
                prefs.amoledEnabled = turningOn
                if (turningOn && !isDark) {
                    prefs.themeMode = com.kiosk.launcher.admin.AppearancePolicy.THEME_DARK
                    AppearanceController.applyTheme(com.kiosk.launcher.admin.AppearancePolicy.THEME_DARK)
                }
                onChanged()
            }
        }

        val modeBtn = MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = activity.dp(4)
            }
            minHeight = activity.dp(44)
            minWidth = 0
            text = activity.getString(if (isDark) R.string.theme_mode_btn_dark else R.string.theme_mode_btn_light)
            textSize = 12f
            setIconResource(if (isDark) R.drawable.ic_theme_dark else R.drawable.ic_theme_light)
            iconSize = activity.dp(16)
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(p.pillBg)
            setTextColor(p.primaryText)
            iconTint = ColorStateList.valueOf(p.uiAccent)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
            setOnClickListener {
                val nextMode = com.kiosk.launcher.admin.AppearancePolicy.nextToggledTheme(
                    prefs.themeMode,
                    systemIsNight
                )
                prefs.themeMode = nextMode
                if (nextMode == com.kiosk.launcher.admin.AppearancePolicy.THEME_LIGHT) {
                    prefs.amoledEnabled = false
                }
                prefs.logPolicy(
                    activity.getString(
                        if (nextMode == com.kiosk.launcher.admin.AppearancePolicy.THEME_LIGHT) {
                            R.string.log_theme_light
                        } else {
                            R.string.log_theme_dark
                        }
                    )
                )
                AppearanceController.applyTheme(nextMode)
                onChanged()
            }
        }
        toggleRow.addView(amoledBtn)
        toggleRow.addView(modeBtn)

        val active = prefs.materialYouEnabled
        val isLive = active && MaterialYouPaletteResolver.isSupportedOnDevice() &&
            MaterialYouPaletteResolver.resolve(activity, p.isDark) != null

        val card = LinearLayout(activity).apply {
            tag = TAG_MATERIAL_YOU
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = activity.dp(10)
            }
            setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(12).toFloat()
                setColor(if (active) p.accentSoft else p.pillBg)
                setStroke(activity.dp(1), if (active) p.uiAccent else p.cardStroke)
            }
        }

        card.addView(TextView(activity).apply {
            text = activity.getString(R.string.material_you_section_title).uppercase(Locale.getDefault())
            textSize = 10f
            letterSpacing = 0.08f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.secondaryText)
        })

        card.addView(MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = activity.dp(6)
            }
            minHeight = activity.dp(44)
            text = activity.getString(if (active) R.string.material_you_btn_on else R.string.material_you_btn_off)
            setIconResource(R.drawable.ic_preset_70_palette)
            iconSize = activity.dp(18)
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(if (active) p.uiAccent else p.surfaceBg)
            val ink = if (active) p.onAccent else p.primaryText
            setTextColor(ink)
            iconTint = ColorStateList.valueOf(ink)
            strokeWidth = activity.dp(if (active) 0 else 1)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
            setOnClickListener {
                prefs.materialYouEnabled = !prefs.materialYouEnabled
                onChanged()
            }
        })

        card.addView(TextView(activity).apply {
            text = activity.getString(
                if (isLive) R.string.material_you_status_live else R.string.material_you_status_fallback
            )
            textSize = 11f
            setTextColor(p.secondaryText)
            setPadding(0, activity.dp(6), 0, 0)
        })

        val anchorIndex = parent.indexOfChild(containerAfter)
        val insertAt = if (anchorIndex >= 0) anchorIndex + 1 else parent.childCount
        parent.addView(toggleRow, insertAt)
        parent.addView(card, insertAt + 1)
    }

    fun renderHomeLayoutSection(
        activity: Activity,
        prefs: KioskPreferences,
        anchorButtonInCard: View,
        loadedAppsProvider: () -> List<AppEntry>,
        onApplyScale: () -> Unit,
        onReRender: () -> Unit
    ) {
        // Anchor sits inside a horizontal row inside the Home Layout card content LinearLayout.
        val buttonRow = anchorButtonInCard.parent as? View ?: return
        val cardContent = buttonRow.parent as? LinearLayout ?: return
        val existing = cardContent.findViewWithTag<View>(TAG_HOME_LAYOUT)
        if (existing != null) cardContent.removeView(existing)

        val p = AppearanceController.palette(activity, prefs)
        val root = LinearLayout(activity).apply {
            tag = TAG_HOME_LAYOUT
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = activity.dp(14)
            }
        }

        // Divider
        root.addView(View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                activity.dp(1).coerceAtLeast(1)
            ).apply {
                bottomMargin = activity.dp(12)
            }
            setBackgroundColor(p.divider)
        })

        // Heading
        root.addView(sectionHeading(activity, R.string.home_layout_section_title, p))

        // App layout mode: Grid / List
        root.addView(subLabel(activity, R.string.home_layout_mode_label, p, topMarginDp = 10))
        root.addView(
            segmentedChoiceRow(
                activity = activity,
                options = listOf(
                    HomeLayoutPolicy.LAYOUT_GRID to R.string.home_layout_grid,
                    HomeLayoutPolicy.LAYOUT_LIST to R.string.home_layout_list
                ),
                selectedKey = prefs.homeLayoutMode,
                palette = p,
                onSelect = { mode ->
                    prefs.homeLayoutMode = mode
                    onReRender()
                }
            )
        )

        // General App & Folder Icon Settings button + live summary
        root.addView(TextView(activity).apply {
            text = GeneralIconSettingsDialog.summaryText(activity, prefs)
            textSize = 11.5f
            setTextColor(p.secondaryText)
            setPadding(0, activity.dp(12), 0, activity.dp(6))
        })
        root.addView(MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            minHeight = activity.dp(42)
            text = activity.getString(R.string.general_icon_settings_btn)
            setIconResource(R.drawable.ic_preset_70_palette)
            iconSize = activity.dp(16)
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(p.pillBg)
            setTextColor(p.primaryText)
            iconTint = ColorStateList.valueOf(p.uiAccent)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
            setOnClickListener {
                it.hapticTick()
                GeneralIconSettingsDialog.show(activity, prefs) {
                    onReRender()
                }
            }
        })

        // Icon size slider (36–76 dp)
        val iconLabel = valueLabel(
            activity,
            activity.getString(R.string.home_icon_size_fmt, prefs.homeIconSizeDp),
            p
        )
        root.addView(iconLabel)
        root.addView(SeekBar(activity).apply {
            max = HomeLayoutPolicy.MAX_ICON_SIZE_DP - HomeLayoutPolicy.MIN_ICON_SIZE_DP
            progress = prefs.homeIconSizeDp - HomeLayoutPolicy.MIN_ICON_SIZE_DP
            styleSeekBar(this, p)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val dpVal = HomeLayoutPolicy.MIN_ICON_SIZE_DP + value
                    iconLabel.text = activity.getString(R.string.home_icon_size_fmt, dpVal)
                    if (fromUser) prefs.homeIconSizeDp = dpVal
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })

        // Grid columns slider (0 = Auto, 2..6)
        fun colText(cols: Int): String = if (cols <= 0) {
            activity.getString(R.string.home_columns_auto)
        } else {
            activity.getString(R.string.home_columns_fmt, cols)
        }
        val colsLabel = valueLabel(activity, colText(prefs.homeGridColumns), p)
        root.addView(colsLabel)
        root.addView(SeekBar(activity).apply {
            max = HomeLayoutPolicy.MAX_COLUMNS - HomeLayoutPolicy.MIN_COLUMNS + 1
            progress = if (prefs.homeGridColumns <= 0) 0 else prefs.homeGridColumns - HomeLayoutPolicy.MIN_COLUMNS + 1
            styleSeekBar(this, p)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val cols = if (value == 0) 0 else HomeLayoutPolicy.MIN_COLUMNS + value - 1
                    colsLabel.text = colText(cols)
                    if (fromUser) prefs.homeGridColumns = cols
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })

        // Visible rows slider (0 = Auto, 2..8)
        fun rowsText(rows: Int): String = if (rows <= 0) {
            activity.getString(R.string.home_rows_auto)
        } else {
            activity.getString(R.string.home_rows_fmt, rows)
        }
        val rowsLabel = valueLabel(activity, rowsText(prefs.homeGridVisibleRows), p)
        root.addView(rowsLabel)
        root.addView(SeekBar(activity).apply {
            max = HomeLayoutPolicy.MAX_VISIBLE_ROWS - HomeLayoutPolicy.MIN_VISIBLE_ROWS + 1
            progress = if (prefs.homeGridVisibleRows <= 0) 0 else prefs.homeGridVisibleRows - HomeLayoutPolicy.MIN_VISIBLE_ROWS + 1
            styleSeekBar(this, p)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val rows = if (value == 0) 0 else HomeLayoutPolicy.MIN_VISIBLE_ROWS + value - 1
                    rowsLabel.text = rowsText(rows)
                    if (fromUser) prefs.homeGridVisibleRows = rows
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        })

        // Row spacing density
        root.addView(subLabel(activity, R.string.home_density_label, p, topMarginDp = 10))
        root.addView(
            segmentedChoiceRow(
                activity = activity,
                options = listOf(
                    HomeLayoutPolicy.DENSITY_COMPACT to R.string.home_density_compact,
                    HomeLayoutPolicy.DENSITY_BALANCED to R.string.home_density_balanced,
                    HomeLayoutPolicy.DENSITY_SPACIOUS to R.string.home_density_spacious
                ),
                selectedKey = prefs.homeRowDensity,
                palette = p,
                onSelect = { density ->
                    prefs.homeRowDensity = density
                    onReRender()
                }
            )
        )

        // Whole-app scale slider (85%..130% in 5% steps) + Apply Scale button
        val scalePercent = HomeLayoutPolicy.scalePercent(prefs.appScaleFactor)
        val scaleLabel = valueLabel(
            activity,
            activity.getString(R.string.app_scale_fmt, scalePercent),
            p
        )
        root.addView(scaleLabel)
        val scaleSeek = SeekBar(activity).apply {
            max = 9 // 85, 90, 95, 100, 105, 110, 115, 120, 125, 130
            progress = ((scalePercent - 85) / 5).coerceIn(0, 9)
            styleSeekBar(this, p)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    val pct = 85 + value * 5
                    scaleLabel.text = activity.getString(R.string.app_scale_fmt, pct)
                    if (fromUser) prefs.appScaleFactor = pct / 100f
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        root.addView(scaleSeek)
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.app_scale_apply_hint)
            textSize = 11f
            setTextColor(p.secondaryText)
            setPadding(0, activity.dp(2), 0, activity.dp(6))
        })
        root.addView(MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            minHeight = activity.dp(42)
            text = activity.getString(R.string.app_scale_apply_btn)
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(p.uiAccent)
            setTextColor(p.onAccent)
            setOnClickListener { onApplyScale() }
        })

        // Hidden apps section
        root.addView(sectionHeading(activity, R.string.home_hidden_apps_heading, p, topMarginDp = 16))
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.hidden_apps_picker_hint)
            textSize = 11f
            setTextColor(p.secondaryText)
            setPadding(0, activity.dp(4), 0, activity.dp(8))
        })
        root.addView(MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            minHeight = activity.dp(42)
            text = activity.getString(R.string.home_hidden_apps_manage_btn)
            setIconResource(R.drawable.ic_preset_82_eye)
            iconSize = activity.dp(16)
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(p.pillBg)
            setTextColor(p.primaryText)
            iconTint = ColorStateList.valueOf(p.uiAccent)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
            setOnClickListener {
                val loaded = loadedAppsProvider()
                HiddenAppsSheet.showAdminHiddenAppsPicker(activity, prefs, loaded) {
                    onReRender()
                }
            }
        })
        root.addView(
            toggleRow(activity, R.string.home_hidden_apps_pin_toggle, prefs.hiddenAppsRequirePin, p) { checked ->
                prefs.hiddenAppsRequirePin = checked
            }
        )
        root.addView(
            toggleRow(activity, R.string.home_hidden_apps_btn_toggle, prefs.alwaysShowHiddenAppsButton, p) { checked ->
                prefs.alwaysShowHiddenAppsButton = checked
            }
        )

        // Show / Hide home elements (3-column whole-button grid)
        root.addView(sectionHeading(activity, R.string.home_visibility_heading, p, topMarginDp = 16))
        val toggles: List<Triple<Int, Boolean, (Boolean) -> Unit>> = listOf(
            Triple(R.string.home_vis_streak, prefs.showHomeRecoveryStreak) { prefs.showHomeRecoveryStreak = it },
            Triple(R.string.home_vis_search, prefs.showHomeAppSearch) { prefs.showHomeAppSearch = it },
            Triple(R.string.home_vis_count, prefs.showHomeAppCount) { prefs.showHomeAppCount = it },
            Triple(R.string.home_vis_reorder, prefs.showHomeReorderButton) { prefs.showHomeReorderButton = it },
            Triple(R.string.home_vis_browser, prefs.showBrowserOnHome) { prefs.showBrowserOnHome = it },
            Triple(R.string.home_vis_clock, prefs.showHomeClock) { prefs.showHomeClock = it },
            Triple(R.string.home_vis_battery, prefs.showHomeBattery) { prefs.showHomeBattery = it },
            Triple(R.string.home_vis_ram, prefs.showHomeRamCleaner) { prefs.showHomeRamCleaner = it },
            Triple(R.string.home_vis_date, prefs.showHomeDate) { prefs.showHomeDate = it },
            Triple(R.string.home_vis_theme_toggle, prefs.showHomeThemeToggle) { prefs.showHomeThemeToggle = it },
            Triple(R.string.home_vis_locale_toggle, prefs.showHomeLocaleToggle) { prefs.showHomeLocaleToggle = it },
            Triple(R.string.home_vis_quick_controls, prefs.showHomeQuickControls) { prefs.showHomeQuickControls = it },
            Triple(R.string.home_vis_focus_btn, prefs.showHomeFocusButton) { prefs.showHomeFocusButton = it },
            Triple(R.string.home_vis_admin_btn, prefs.showHomeAdminButton) { checked ->
                prefs.showHomeAdminButton = checked
                if (!checked) {
                    Toast.makeText(activity, R.string.home_admin_hidden_tip, Toast.LENGTH_LONG).show()
                }
            },
            Triple(R.string.home_vis_panic_btn, prefs.showHomePanicButton) { prefs.showHomePanicButton = it }
        )
        toggles.chunked(3).forEachIndexed { rowIdx, rowItems ->
            val gridRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = activity.dp(if (rowIdx == 0) 8 else 6)
                }
            }
            for (colIdx in 0 until 3) {
                val item = rowItems.getOrNull(colIdx)
                if (item == null) {
                    gridRow.addView(View(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                            if (colIdx < 2) marginEnd = activity.dp(6)
                        }
                    })
                    continue
                }
                val (labelRes, initial, onToggle) = item
                gridRow.addView(
                    toggleGridButton(
                        activity = activity,
                        labelRes = labelRes,
                        initial = initial,
                        p = p,
                        hasEndMargin = colIdx < 2,
                        onToggle = onToggle
                    )
                )
            }
            root.addView(gridRow)
        }

        // Reset layout & scale
        root.addView(MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = activity.dp(12)
            }
            minHeight = activity.dp(42)
            text = activity.getString(R.string.home_layout_reset_btn)
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(p.pillBg)
            setTextColor(p.secondaryText)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
            setOnClickListener {
                prefs.resetHomeLayoutAndScale()
                onApplyScale()
            }
        })

        cardContent.addView(root)
        CollapsiblePanelHelper.syncCollapsedState(cardContent, prefs)
    }

    private fun sectionHeading(
        activity: Activity,
        textRes: Int,
        p: AppThemePalette.ResolvedPalette,
        topMarginDp: Int = 0
    ): TextView = TextView(activity).apply {
        text = activity.getString(textRes).uppercase(Locale.getDefault())
        textSize = 10.5f
        letterSpacing = 0.08f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(p.secondaryText)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = activity.dp(topMarginDp)
        }
    }

    private fun subLabel(
        activity: Activity,
        textRes: Int,
        p: AppThemePalette.ResolvedPalette,
        topMarginDp: Int = 8
    ): TextView = TextView(activity).apply {
        text = activity.getString(textRes)
        textSize = 12.5f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(p.primaryText)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = activity.dp(topMarginDp)
            bottomMargin = activity.dp(6)
        }
    }

    private fun valueLabel(
        activity: Activity,
        labelText: String,
        p: AppThemePalette.ResolvedPalette
    ): TextView = TextView(activity).apply {
        text = labelText
        textSize = 12.5f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(p.primaryText)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = activity.dp(10)
            bottomMargin = activity.dp(2)
        }
    }

    private fun styleSeekBar(sb: SeekBar, p: AppThemePalette.ResolvedPalette) {
        sb.progressTintList = ColorStateList.valueOf(p.uiAccent)
        sb.thumbTintList = ColorStateList.valueOf(p.uiAccent)
        sb.progressBackgroundTintList = ColorStateList.valueOf(p.divider)
    }

    private fun segmentedChoiceRow(
        activity: Activity,
        options: List<Pair<String, Int>>,
        selectedKey: String,
        palette: AppThemePalette.ResolvedPalette,
        onSelect: (String) -> Unit
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        options.forEachIndexed { idx, (key, labelRes) ->
            val selected = key == selectedKey
            addView(MaterialButton(activity).apply {
                tag = AppearanceController.ROLE_BTN_CUSTOM
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = activity.dp(6)
                }
                minHeight = activity.dp(40)
                minWidth = 0
                text = activity.getString(labelRes)
                textSize = 12f
                cornerRadius = activity.dp(10)
                backgroundTintList = ColorStateList.valueOf(if (selected) palette.uiAccent else palette.pillBg)
                setTextColor(if (selected) palette.onAccent else palette.primaryText)
                strokeWidth = activity.dp(if (selected) 0 else 1)
                strokeColor = ColorStateList.valueOf(palette.cardStroke)
                setOnClickListener { onSelect(key) }
            })
        }
    }

    private fun toggleRow(
        activity: Activity,
        labelRes: Int,
        initial: Boolean,
        p: AppThemePalette.ResolvedPalette,
        onToggle: (Boolean) -> Unit
    ): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        setPadding(0, activity.dp(4), 0, activity.dp(4))
        val label = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = activity.dp(8)
            }
            text = activity.getString(labelRes)
            textSize = 12.5f
            setTextColor(p.primaryText)
        }
        val sw = SwitchMaterial(activity).apply {
            isChecked = initial
            AppearanceController.applySwitchPalette(this, p)
            setOnCheckedChangeListener { _, checked -> onToggle(checked) }
        }
        setOnClickListener { sw.toggle() }
        addView(label)
        addView(sw)
    }

    private fun toggleGridButton(
        activity: Activity,
        labelRes: Int,
        initial: Boolean,
        p: AppThemePalette.ResolvedPalette,
        hasEndMargin: Boolean,
        onToggle: (Boolean) -> Unit
    ): MaterialButton {
        var active = initial
        val labelText = activity.getString(labelRes)
        return MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f
            ).apply {
                if (hasEndMargin) marginEnd = activity.dp(6)
            }
            minHeight = activity.dp(54)
            minWidth = 0
            minimumWidth = 0
            insetTop = 0
            insetBottom = 0
            setPadding(activity.dp(6), activity.dp(8), activity.dp(6), activity.dp(8))
            isSingleLine = false
            maxLines = 5
            ellipsize = null
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            text = labelText
            textSize = 11f
            setLineSpacing(0f, 1.08f)
            cornerRadius = activity.dp(10)

            fun syncStyle() {
                backgroundTintList = ColorStateList.valueOf(if (active) p.uiAccent else p.pillBg)
                setTextColor(if (active) p.onAccent else p.secondaryText)
                strokeWidth = activity.dp(if (active) 0 else 1)
                strokeColor = ColorStateList.valueOf(p.cardStroke)
                setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
                val stateLabel = activity.getString(
                    if (active) R.string.allowed_apps_popup_shown_home else R.string.allowed_apps_popup_hide_home
                )
                contentDescription = "$labelText: $stateLabel"
            }

            syncStyle()
            setOnClickListener {
                it.hapticTick()
                active = !active
                syncStyle()
                onToggle(active)
            }
        }
    }
}
