package com.kiosk.launcher.ui

import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.LockCooldownPolicy
import com.kiosk.launcher.admin.LockScreenIdlePolicy
import com.kiosk.launcher.admin.LockUnlockPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import com.kiosk.launcher.data.MaterialYouPaletteResolver
import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockCardStyle
import com.kiosk.launcher.data.LockScreenConfig.LockClockStyle
import com.kiosk.launcher.data.LockScreenConfig.LockCornerStyle
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Interactive 3D dark-glass bottom sheet for customizing lock screen themes, accents,
 * 8 clock fonts with live preview, card surfaces, uniform or per-widget sizes, and widget order.
 *
 * Works both live inside [KioskLockScreenActivity] and from [AdminSettingsActivity].
 */
class LockScreenCustomizerSheet(
    private val context: Context,
    private val prefs: KioskPreferences,
    private val onChanged: () -> Unit,
    private val onPickExternalWidget: ((slotIndex: Int, provider: ComponentName) -> Unit)? = null
) {

    private var syncing = false
    private var widgetsRefresher: (() -> Unit)? = null

    fun refreshWidgets() {
        widgetsRefresher?.invoke()
    }

    fun show() {
        val dialog = BottomSheetDialog(context)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_lock_screen_customizer, null)
        dialog.setContentView(root)

        val scrollContent = root.findViewById<View>(R.id.custScrollContent)
        val baseScrollBottom = scrollContent.paddingBottom

        dialog.setOnShowListener {
            dialog.window?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                WindowInsetsControllerCompat(win, win.decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT)
                val maxSheetWidth = context.resources.getDimensionPixelSize(R.dimen.launcher_max_content_width)
                val screenWidth = context.resources.displayMetrics.widthPixels
                val lp = sheet.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null) {
                    val targetWidth = if (screenWidth > maxSheetWidth) maxSheetWidth else ViewGroup.LayoutParams.MATCH_PARENT
                    if (lp.width != targetWidth) {
                        lp.width = targetWidth
                    }
                    sheet.layoutParams = lp
                }

                ViewCompat.setOnApplyWindowInsetsListener(sheet) { v, insets ->
                    val statusCutout = insets.getInsetsIgnoringVisibility(
                        WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
                    )
                    val bottomBars = insets.getInsets(
                        WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
                    )
                    val mlp = v.layoutParams as? ViewGroup.MarginLayoutParams
                    val desiredTop = statusCutout.top + context.dp(8)
                    if (mlp != null && mlp.topMargin != desiredTop) {
                        mlp.topMargin = desiredTop
                        v.layoutParams = mlp
                    }
                    scrollContent.setPaddingRelative(
                        scrollContent.paddingStart,
                        scrollContent.paddingTop,
                        scrollContent.paddingEnd,
                        baseScrollBottom + bottomBars.bottom
                    )
                    insets
                }
                ViewCompat.requestApplyInsets(sheet)

                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }

        val previewSurface = root.findViewById<LinearLayout>(R.id.custPreviewSurface)
        val previewBadge = root.findViewById<TextView>(R.id.custPreviewStyleBadge)
        val previewClock = root.findViewById<TextView>(R.id.custPreviewClock)
        val previewClockStacked = root.findViewById<View>(R.id.custPreviewClockStacked)
        val previewClockHours = root.findViewById<TextView>(R.id.custPreviewClockHours)
        val previewClockMinutes = root.findViewById<TextView>(R.id.custPreviewClockMinutes)
        val previewDate = root.findViewById<TextView>(R.id.custPreviewDate)
        val previewCardDemo = root.findViewById<LinearLayout>(R.id.custPreviewCardDemo)
        val previewCardValue = root.findViewById<TextView>(R.id.custPreviewCardValue)

        val themeContainer = root.findViewById<LinearLayout>(R.id.custThemeContainer)
        val accentContainer = root.findViewById<LinearLayout>(R.id.custAccentContainer)

        val clockButtons: Map<LockClockStyle, MaterialButton> = linkedMapOf(
            LockClockStyle.EDITORIAL to root.findViewById(R.id.custClockEditorial),
            LockClockStyle.GEOMETRIC to root.findViewById(R.id.custClockGeometric),
            LockClockStyle.BOLD to root.findViewById(R.id.custClockBold),
            LockClockStyle.STACKED to root.findViewById(R.id.custClockStacked),
            LockClockStyle.RETRO to root.findViewById(R.id.custClockRetro),
            LockClockStyle.SERIF to root.findViewById(R.id.custClockSerif),
            LockClockStyle.TECH_MONO to root.findViewById(R.id.custClockTechMono),
            LockClockStyle.COMPACT to root.findViewById(R.id.custClockCompact)
        )

        val clock24hSwitch = root.findViewById<SwitchMaterial>(R.id.custClock24hSwitch)
        val clockSecondsSwitch = root.findViewById<SwitchMaterial>(R.id.custClockSecondsSwitch)
        val cardStyleGroup = root.findViewById<MaterialButtonToggleGroup>(R.id.custCardStyleGroup)
        val cornerGroup = root.findViewById<MaterialButtonToggleGroup>(R.id.custCornerGroup)
        val globalSizeMode = root.findViewById<TextView>(R.id.custGlobalSizeMode)
        val globalSizeGroup = root.findViewById<MaterialButtonToggleGroup>(R.id.custGlobalSizeGroup)
        val widgetsContainer = root.findViewById<LinearLayout>(R.id.custWidgetsContainer)
        val unlockModeGroup = root.findViewById<MaterialButtonToggleGroup>(R.id.custUnlockModeGroup)
        val setUnlockPassButton = root.findViewById<MaterialButton>(R.id.custSetUnlockPassButton)
        val idleTimeoutRow = root.findViewById<View>(R.id.custIdleTimeoutRow)
        val idleTimeoutValue = root.findViewById<TextView>(R.id.custIdleTimeoutValue)
        val cooldownRow = root.findViewById<View>(R.id.custCooldownRow)
        val cooldownValue = root.findViewById<TextView>(R.id.custCooldownValue)
        val showCustomizeSwitch = root.findViewById<SwitchMaterial>(R.id.custShowCustomizeSwitch)
        val doneButton = root.findViewById<MaterialButton>(R.id.custDoneButton)

        fun accentColor(): Int = LockAccent.fromId(prefs.lockAccent).colorArgb

        fun applyDarkSheetSwitchTints() {
            val palette = AppearanceController.palette(context, prefs)
            AppearanceController.applySwitchPalette(clock24hSwitch, palette, forceDarkSurface = true)
            AppearanceController.applySwitchPalette(clockSecondsSwitch, palette, forceDarkSurface = true)
            AppearanceController.applySwitchPalette(showCustomizeSwitch, palette, forceDarkSurface = true)
            doneButton.setTextColor(palette.rawAccent)
        }

        fun renderLivePreview() {
            val theme = LockTheme.fromId(prefs.lockTheme)
            val accent = LockAccent.fromId(prefs.lockAccent)
            val clockStyle = LockClockStyle.fromId(prefs.lockClockStyle)
            val cardStyle = LockCardStyle.fromId(prefs.lockCardStyle)
            val cornerStyle = LockCornerStyle.fromId(prefs.lockCornerStyle)
            val use24 = prefs.lockClock24Hour
            val showSec = prefs.lockShowSeconds
            val now = Date()

            val amoledLayer = prefs.amoledEnabled && AppearanceController.isEffectiveDark(context, prefs)
            val outerBg = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (amoledLayer) {
                    intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF050505.toInt())
                } else {
                    intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
                }
            ).apply {
                cornerRadius = context.dp(18).toFloat()
                setStroke(context.dp(1), withAlpha(accent.colorArgb, 0x66))
            }
            previewSurface.background = outerBg

            previewBadge.text = context.getString(clockStyleLabelRes(clockStyle))
            previewBadge.setTextColor(accent.colorArgb)
            previewBadge.background = GradientDrawable().apply {
                cornerRadius = context.dp(999).toFloat()
                setColor(withAlpha(accent.colorArgb, 0x28))
                setStroke(context.dp(1), withAlpha(accent.colorArgb, 0x66))
            }

            val timePattern = when {
                use24 && showSec -> "HH:mm:ss"
                use24 -> "HH:mm"
                showSec -> "hh:mm:ss"
                else -> "hh:mm"
            }
            val formattedTime = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)

            if (clockStyle == LockClockStyle.STACKED) {
                previewClock.visibility = View.GONE
                previewClockStacked.visibility = View.VISIBLE
                previewClockHours.text = SimpleDateFormat(if (use24) "HH" else "hh", Locale.getDefault()).format(now)
                previewClockMinutes.text = SimpleDateFormat(if (showSec) "mm:ss" else "mm", Locale.getDefault()).format(now)
                UiTypography.applyClockStyle(previewClockHours, LockClockStyle.STACKED)
                UiTypography.applyClockStyle(previewClockMinutes, LockClockStyle.STACKED)
                previewClockMinutes.setTextColor(accent.colorArgb)
                previewSurface.gravity = Gravity.CENTER_HORIZONTAL
            } else {
                previewClockStacked.visibility = View.GONE
                previewClock.visibility = View.VISIBLE
                UiTypography.applyClockStyle(previewClock, clockStyle)
                previewClock.text = if (clockStyle == LockClockStyle.TECH_MONO) "[$formattedTime]" else formattedTime
                previewClock.textSize = when (clockStyle) {
                    LockClockStyle.COMPACT -> if (showSec) 28f else 34f
                    LockClockStyle.BOLD -> if (showSec) 34f else 46f
                    LockClockStyle.RETRO -> if (showSec) 30f else 40f
                    else -> if (showSec) 32f else 44f
                }
                previewClock.setTextColor(if (clockStyle == LockClockStyle.RETRO) accent.colorArgb else Color.WHITE)
                previewSurface.gravity =
                    if (clockStyle == LockClockStyle.COMPACT) Gravity.START else Gravity.CENTER_HORIZONTAL
            }

            previewDate.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
            previewCardValue.setTextColor(accent.colorArgb)

            val fillColor = when (cardStyle) {
                LockCardStyle.TINTED -> withAlpha(accent.colorArgb, 0x24)
                LockCardStyle.SOLID -> 0xCC121212.toInt()
                LockCardStyle.OUTLINE -> 0x0AFFFFFF
                LockCardStyle.FROSTED -> 0x20FFFFFF
            }
            val strokeColor = when (cardStyle) {
                LockCardStyle.TINTED -> withAlpha(accent.colorArgb, 0x66)
                LockCardStyle.SOLID -> 0x2EFFFFFF
                LockCardStyle.OUTLINE -> 0x58FFFFFF
                LockCardStyle.FROSTED -> 0x38FFFFFF
            }
            val radius = context.dp(cornerStyle.radiusDp).toFloat()
            val bevel = GradientDrawable().apply {
                cornerRadius = radius
                setColor(0x38000000)
            }
            val face = GradientDrawable().apply {
                cornerRadius = radius
                setColor(fillColor)
                setStroke(context.dp(1), strokeColor)
            }
            previewCardDemo.background = LayerDrawable(arrayOf(bevel, face)).apply {
                setLayerInset(1, 0, 0, 0, context.dp(2))
            }
        }

        fun renderClockStyleButtons() {
            val activeStyle = LockClockStyle.fromId(prefs.lockClockStyle)
            val accent = accentColor()
            val activeBg = withAlpha(accent, 0x52)
            val activeInk = LockScreenConfig.contrastingInkFor(
                LockScreenConfig.compositeOver(activeBg, 0xFF141414.toInt())
            )
            clockButtons.forEach { (style, btn) ->
                val active = style == activeStyle
                UiTypography.applyClockStyleForChip(btn, style)
                btn.backgroundTintList = ColorStateList.valueOf(
                    if (active) activeBg else 0x16FFFFFF
                )
                btn.strokeWidth = context.dp(if (active) 2 else 1)
                btn.strokeColor = ColorStateList.valueOf(
                    if (active) accent else 0x38FFFFFF
                )
                btn.setTextColor(if (active) activeInk else 0xFFD4D4D4.toInt())
            }
        }

        fun syncGlobalSizeBar() {
            val prevSyncing = syncing
            syncing = true
            val slots = prefs.lockWidgetSlots()
            val uniform = LockScreenConfig.uniformSizeOrNull(slots)
            when (uniform) {
                LockWidgetSize.SMALL -> {
                    globalSizeGroup.check(R.id.custAllSmall)
                    globalSizeMode.setText(R.string.lock_size_mode_small)
                }
                LockWidgetSize.MEDIUM -> {
                    globalSizeGroup.check(R.id.custAllMedium)
                    globalSizeMode.setText(R.string.lock_size_mode_medium)
                }
                LockWidgetSize.LARGE -> {
                    globalSizeGroup.check(R.id.custAllLarge)
                    globalSizeMode.setText(R.string.lock_size_mode_large)
                }
                null -> {
                    globalSizeGroup.clearChecked()
                    globalSizeMode.setText(R.string.lock_size_mode_mixed)
                }
            }
            globalSizeMode.setTextColor(accentColor())
            styleGroup(globalSizeGroup, accentColor())
            syncing = prevSyncing
        }

        fun renderWidgetsList() {
            widgetsContainer.removeAllViews()
            val slots = prefs.lockWidgetSlots()
            val accent = accentColor()
            slots.forEachIndexed { index, slot ->
                val row = LayoutInflater.from(context)
                    .inflate(R.layout.item_lock_customizer_widget, widgetsContainer, false)
                val icon = row.findViewById<ImageView>(R.id.custWidgetIcon)
                val title = row.findViewById<TextView>(R.id.custWidgetTitle)
                val desc = row.findViewById<TextView>(R.id.custWidgetDesc)
                val toggle = row.findViewById<SwitchMaterial>(R.id.custWidgetSwitch)
                val controlsRow = row.findViewById<View>(R.id.custWidgetControlsRow)
                val sizeGroup = row.findViewById<MaterialButtonToggleGroup>(R.id.custWidgetSizeGroup)
                val upBtn = row.findViewById<ImageButton>(R.id.custWidgetMoveUp)
                val downBtn = row.findViewById<ImageButton>(R.id.custWidgetMoveDown)

                icon.setImageResource(widgetIconRes(slot.type))
                icon.imageTintList = ColorStateList.valueOf(accent)
                title.setText(widgetTitleRes(slot.type))
                desc.setText(widgetDescRes(slot.type))

                toggle.isChecked = slot.enabled
                AppearanceController.applySwitchPalette(
                    toggle,
                    AppearanceController.palette(context, prefs),
                    forceDarkSurface = true
                )
                controlsRow.alpha = if (slot.enabled) 1f else 0.45f

                toggle.setOnCheckedChangeListener { _, checked ->
                    val next = LockScreenConfig.setSlotEnabled(prefs.lockWidgetSlots(), slot.type, checked)
                    prefs.setLockWidgetSlots(next)
                    controlsRow.alpha = if (checked) 1f else 0.45f
                    syncGlobalSizeBar()
                    onChanged()
                }

                sizeGroup.check(
                    when (slot.size) {
                        LockWidgetSize.SMALL -> R.id.custSizeSmall
                        LockWidgetSize.MEDIUM -> R.id.custSizeMedium
                        LockWidgetSize.LARGE -> R.id.custSizeLarge
                    }
                )
                styleGroup(sizeGroup, accent)
                sizeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
                    if (!isChecked) return@addOnButtonCheckedListener
                    val nextSize = when (checkedId) {
                        R.id.custSizeMedium -> LockWidgetSize.MEDIUM
                        R.id.custSizeLarge -> LockWidgetSize.LARGE
                        else -> LockWidgetSize.SMALL
                    }
                    val next = LockScreenConfig.setSlotSize(prefs.lockWidgetSlots(), slot.type, nextSize)
                    prefs.setLockWidgetSlots(next)
                    styleGroup(sizeGroup, accentColor())
                    syncGlobalSizeBar()
                    onChanged()
                }

                upBtn.isEnabled = index > 0
                upBtn.alpha = if (index > 0) 1f else 0.3f
                upBtn.setOnClickListener {
                    val next = LockScreenConfig.moveSlot(prefs.lockWidgetSlots(), slot.type, -1)
                    prefs.setLockWidgetSlots(next)
                    renderWidgetsList()
                    onChanged()
                }

                downBtn.isEnabled = index < slots.lastIndex
                downBtn.alpha = if (index < slots.lastIndex) 1f else 0.3f
                downBtn.setOnClickListener {
                    val next = LockScreenConfig.moveSlot(prefs.lockWidgetSlots(), slot.type, 1)
                    prefs.setLockWidgetSlots(next)
                    renderWidgetsList()
                    onChanged()
                }

                val externalSlotIndex = when (slot.type) {
                    LockWidgetType.THIRD_PARTY_1 -> 0
                    LockWidgetType.THIRD_PARTY_2 -> 1
                    else -> -1
                }
                val externalSection = row.findViewById<View>(R.id.custExternalWidgetSection)
                if (externalSlotIndex >= 0) {
                    externalSection.visibility = View.VISIBLE
                    val extName = row.findViewById<TextView>(R.id.custExternalWidgetName)
                    val pickBtn = row.findViewById<MaterialButton>(R.id.custExternalWidgetPickBtn)
                    val removeBtn = row.findViewById<MaterialButton>(R.id.custExternalWidgetRemoveBtn)
                    val reqUnlockSwitch = row.findViewById<SwitchMaterial>(R.id.custExternalRequireUnlockSwitch)
                    val reqUnlockRow = row.findViewById<View>(R.id.custExternalRequireUnlockRow)

                    val widgetId = prefs.externalWidgetId(externalSlotIndex)
                    val providerRaw = prefs.externalWidgetProvider(externalSlotIndex)
                    val hasWidget = widgetId >= 0 && providerRaw.isNotBlank()
                    extName.text = if (hasWidget) {
                        val info = runCatching {
                            ExternalWidgetHostController.manager(context).getAppWidgetInfo(widgetId)
                        }.getOrNull()
                        if (info != null) {
                            "${ExternalWidgetHostController.providerLabel(context, info)} (${ExternalWidgetHostController.appLabel(context, info)})"
                        } else {
                            providerRaw.substringAfterLast('/')
                        }
                    } else {
                        context.getString(R.string.lock_ext_widget_none_selected)
                    }
                    pickBtn.setText(if (hasWidget) R.string.lock_ext_widget_change else R.string.lock_ext_widget_pick)
                    removeBtn.visibility = if (hasWidget) View.VISIBLE else View.GONE

                    AppearanceController.applySwitchPalette(
                        reqUnlockSwitch,
                        AppearanceController.palette(context, prefs),
                        forceDarkSurface = true
                    )
                    reqUnlockSwitch.isChecked = prefs.externalWidgetRequireUnlock(externalSlotIndex)
                    reqUnlockRow.setOnClickListener { reqUnlockSwitch.toggle() }
                    reqUnlockSwitch.setOnCheckedChangeListener { _, checked ->
                        prefs.setExternalWidgetRequireUnlock(externalSlotIndex, checked)
                        onChanged()
                    }

                    pickBtn.setOnClickListener {
                        val callback = onPickExternalWidget
                        if (callback == null) {
                            Toast.makeText(context, R.string.lock_ext_widget_open_from_lock, Toast.LENGTH_LONG).show()
                        } else {
                            showExternalWidgetPickerDialog(externalSlotIndex, callback)
                        }
                    }
                    removeBtn.setOnClickListener {
                        ExternalWidgetHostController.deleteWidgetId(context, widgetId)
                        prefs.clearExternalWidget(externalSlotIndex)
                        val updated = LockScreenConfig.setSlotEnabled(prefs.lockWidgetSlots(), slot.type, false)
                        prefs.setLockWidgetSlots(updated)
                        renderWidgetsList()
                        syncGlobalSizeBar()
                        onChanged()
                    }
                } else {
                    externalSection.visibility = View.GONE
                }

                widgetsContainer.addView(row)
            }
        }
        widgetsRefresher = {
            renderWidgetsList()
            syncGlobalSizeBar()
        }

        fun renderThemeSwatches() {
            themeContainer.removeAllViews()
            val selectedId = prefs.lockTheme
            val accent = accentColor()
            // Wrap themes cleanly across 3-column rows with spacers for partial rows.
            LockTheme.entries.chunked(3).forEachIndexed { rowIdx, rowThemes ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (rowIdx > 0) topMargin = context.dp(8)
                    }
                }
                for (colIdx in 0 until 3) {
                    val theme = rowThemes.getOrNull(colIdx)
                    if (theme == null) {
                        row.addView(View(context).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                                if (colIdx < 2) marginEnd = context.dp(8)
                            }
                        })
                        continue
                    }
                    val wrapper = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f
                        ).apply {
                            if (colIdx < 2) marginEnd = context.dp(8)
                        }
                        isClickable = true
                        isFocusable = true
                    }
                    val isSelected = theme.id == selectedId
                    val swatch = View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            context.dp(42)
                        )
                        background = GradientDrawable(
                            GradientDrawable.Orientation.TL_BR,
                            intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
                        ).apply {
                            cornerRadius = context.dp(12).toFloat()
                            setStroke(
                                context.dp(if (isSelected) 2 else 1),
                                if (isSelected) accent else 0x40FFFFFF
                            )
                        }
                    }
                    val label = TextView(context).apply {
                        text = context.getString(themeLabelRes(theme))
                        textSize = 10f
                        setTextColor(if (isSelected) accent else 0xFFD4D4D4.toInt())
                        setPadding(0, context.dp(4), 0, 0)
                    }
                    wrapper.addView(swatch)
                    wrapper.addView(label)
                    wrapper.enable3DPressPhysics(0.96f, 2f)
                    wrapper.setOnClickListener {
                        prefs.lockTheme = theme.id
                        renderThemeSwatches()
                        renderLivePreview()
                        onChanged()
                    }
                    row.addView(wrapper)
                }
                themeContainer.addView(row)
            }

            // Side-by-side [ AMOLED ] [ Light/Dark ] buttons directly below themes & above Material You
            val systemIsNight = (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            val isDark = AppearanceController.isEffectiveDark(context, prefs)
            val amoledActive = isDark && prefs.amoledEnabled
            val amoledModeRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = context.dp(12)
                }
            }
            amoledModeRow.addView(MaterialButton(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = context.dp(4)
                }
                minHeight = context.dp(42)
                minWidth = 0
                text = context.getString(if (amoledActive) R.string.amoled_btn_on else R.string.amoled_btn_off)
                textSize = 11.5f
                setIconResource(R.drawable.ic_preset_41_moon)
                iconSize = context.dp(16)
                cornerRadius = context.dp(10)
                backgroundTintList = ColorStateList.valueOf(if (amoledActive) 0xFF000000.toInt() else 0x1FFFFFFF)
                val fg = if (amoledActive) accent else 0xFFF4F4F4.toInt()
                setTextColor(fg)
                iconTint = ColorStateList.valueOf(fg)
                strokeWidth = context.dp(1)
                strokeColor = ColorStateList.valueOf(if (amoledActive) accent else 0x33FFFFFF)
                setOnClickListener {
                    val turningOn = !(isDark && prefs.amoledEnabled)
                    prefs.amoledEnabled = turningOn
                    if (turningOn && !isDark) {
                        prefs.themeMode = com.kiosk.launcher.admin.AppearancePolicy.THEME_DARK
                        AppearanceController.applyTheme(com.kiosk.launcher.admin.AppearancePolicy.THEME_DARK)
                    }
                    renderThemeSwatches()
                    renderLivePreview()
                    onChanged()
                }
            })
            amoledModeRow.addView(MaterialButton(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = context.dp(4)
                }
                minHeight = context.dp(42)
                minWidth = 0
                text = context.getString(if (isDark) R.string.theme_mode_btn_dark else R.string.theme_mode_btn_light)
                textSize = 11.5f
                setIconResource(if (isDark) R.drawable.ic_theme_dark else R.drawable.ic_theme_light)
                iconSize = context.dp(16)
                cornerRadius = context.dp(10)
                backgroundTintList = ColorStateList.valueOf(0x1FFFFFFF)
                setTextColor(0xFFF4F4F4.toInt())
                iconTint = ColorStateList.valueOf(accent)
                strokeWidth = context.dp(1)
                strokeColor = ColorStateList.valueOf(0x33FFFFFF)
                setOnClickListener {
                    val nextMode = com.kiosk.launcher.admin.AppearancePolicy.nextToggledTheme(
                        prefs.themeMode,
                        systemIsNight
                    )
                    prefs.themeMode = nextMode
                    if (nextMode == com.kiosk.launcher.admin.AppearancePolicy.THEME_LIGHT) {
                        prefs.amoledEnabled = false
                    }
                    AppearanceController.applyTheme(nextMode)
                    renderThemeSwatches()
                    renderLivePreview()
                    onChanged()
                }
            })
            themeContainer.addView(amoledModeRow)

            // Separate Material You Dynamic Theme section button
            val myActive = prefs.materialYouEnabled
            val myLive = myActive && MaterialYouPaletteResolver.isSupportedOnDevice() &&
                MaterialYouPaletteResolver.resolve(context, true) != null
            val mySection = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = context.dp(10)
                }
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = context.dp(12).toFloat()
                    setColor(if (myActive) withAlpha(accent, 0x24) else 0x12FFFFFF)
                    setStroke(context.dp(1), if (myActive) accent else 0x33FFFFFF)
                }
            }
            mySection.addView(TextView(context).apply {
                text = context.getString(R.string.material_you_section_title).uppercase(Locale.getDefault())
                textSize = 10f
                letterSpacing = 0.08f
                setTextColor(0xFFA3A3A3.toInt())
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            mySection.addView(MaterialButton(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = context.dp(6)
                }
                minHeight = context.dp(42)
                text = context.getString(if (myActive) R.string.material_you_btn_on else R.string.material_you_btn_off)
                setIconResource(R.drawable.ic_preset_70_palette)
                iconSize = context.dp(18)
                cornerRadius = context.dp(10)
                backgroundTintList = ColorStateList.valueOf(if (myActive) accent else 0x1FFFFFFF)
                val ink = if (myActive) LockScreenConfig.contrastingInkFor(accent) else 0xFFF4F4F4.toInt()
                setTextColor(ink)
                iconTint = ColorStateList.valueOf(ink)
                setOnClickListener {
                    prefs.materialYouEnabled = !prefs.materialYouEnabled
                    renderThemeSwatches()
                    renderLivePreview()
                    onChanged()
                }
            })
            mySection.addView(TextView(context).apply {
                text = context.getString(
                    if (myLive) R.string.material_you_status_live else R.string.material_you_status_fallback
                )
                textSize = 10.5f
                setTextColor(0xFFA3A3A3.toInt())
                setPadding(0, context.dp(6), 0, 0)
            })
            themeContainer.addView(mySection)
        }

        fun renderAccentDots() {
            accentContainer.removeAllViews()
            val selectedId = prefs.lockAccent
            // Wrap 7 accents cleanly across 4-column rows (no horizontal slider).
            LockAccent.entries.chunked(4).forEachIndexed { rowIdx, rowAccents ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (rowIdx > 0) topMargin = context.dp(8)
                    }
                }
                for (colIdx in 0 until 4) {
                    val accent = rowAccents.getOrNull(colIdx)
                    if (accent == null) {
                        row.addView(View(context).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                        })
                        continue
                    }
                    val isSelected = accent.id == selectedId
                    val wrapper = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f
                        )
                        isClickable = true
                        isFocusable = true
                    }
                    val dot = View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(context.dp(34), context.dp(34))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(accent.colorArgb)
                            setStroke(
                                context.dp(if (isSelected) 3 else 1),
                                if (isSelected) Color.WHITE else 0x4DFFFFFF
                            )
                        }
                    }
                    val label = TextView(context).apply {
                        text = context.getString(accentLabelRes(accent))
                        textSize = 10f
                        setTextColor(if (isSelected) Color.WHITE else 0xFFA3A3A3.toInt())
                        setPadding(0, context.dp(4), 0, 0)
                    }
                    wrapper.addView(dot)
                    wrapper.addView(label)
                    wrapper.enable3DPressPhysics(0.95f, 1f)
                    wrapper.setOnClickListener {
                        prefs.lockAccent = accent.id
                        renderThemeSwatches()
                        renderAccentDots()
                        renderClockStyleButtons()
                        applyDarkSheetSwitchTints()
                        renderWidgetsList()
                        refreshAllSegmentedStyles(
                            cardStyleGroup, cornerGroup, globalSizeGroup, unlockModeGroup, accent.colorArgb
                        )
                        globalSizeMode.setTextColor(accent.colorArgb)
                        renderLivePreview()
                        onChanged()
                    }
                    row.addView(wrapper)
                }
                accentContainer.addView(row)
            }
        }

        fun syncAllControls() {
            syncing = true
            renderThemeSwatches()
            renderAccentDots()
            renderClockStyleButtons()
            clock24hSwitch.isChecked = prefs.lockClock24Hour
            clockSecondsSwitch.isChecked = prefs.lockShowSeconds
            cardStyleGroup.check(
                when (LockCardStyle.fromId(prefs.lockCardStyle)) {
                    LockCardStyle.TINTED -> R.id.custCardTinted
                    LockCardStyle.SOLID -> R.id.custCardSolid
                    LockCardStyle.OUTLINE -> R.id.custCardOutline
                    else -> R.id.custCardFrosted
                }
            )
            cornerGroup.check(
                when (LockCornerStyle.fromId(prefs.lockCornerStyle)) {
                    LockCornerStyle.SHARP -> R.id.custCornerSharp
                    LockCornerStyle.PILL -> R.id.custCornerPill
                    else -> R.id.custCornerRounded
                }
            )
            val unlockMode = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode)
            unlockModeGroup.check(
                when (unlockMode) {
                    LockUnlockPolicy.MODE_PIN -> R.id.custUnlockPin
                    LockUnlockPolicy.MODE_PASSWORD -> R.id.custUnlockPassword
                    else -> R.id.custUnlockSwipe
                }
            )
            setUnlockPassButton.visibility =
                if (LockUnlockPolicy.requiresCredential(unlockMode)) View.VISIBLE else View.GONE
            idleTimeoutValue.text = formatIdleTimeout(prefs.lockIdleTimeoutSeconds)
            idleTimeoutValue.setTextColor(accentColor())
            cooldownValue.text = formatCooldown(prefs.lockCooldownSeconds)
            cooldownValue.setTextColor(accentColor())
            showCustomizeSwitch.isChecked = prefs.lockShowCustomizeButton
            applyDarkSheetSwitchTints()
            refreshAllSegmentedStyles(
                cardStyleGroup, cornerGroup, globalSizeGroup, unlockModeGroup, accentColor()
            )
            syncGlobalSizeBar()
            renderWidgetsList()
            renderLivePreview()
            syncing = false
        }

        fun promptLockSecret(mode: String) {
            val isPin = LockUnlockPolicy.normalizeMode(mode) == LockUnlockPolicy.MODE_PIN
            PinGate.promptSetSecret(
                context = context,
                title = context.getString(
                    if (isPin) R.string.lock_security_dialog_pin_title else R.string.lock_security_dialog_password_title
                ),
                fieldLabel = context.getString(
                    if (isPin) R.string.lock_security_pin else R.string.lock_security_password
                ),
                hint = context.getString(
                    if (isPin) R.string.lock_security_pin_hint else R.string.lock_security_password_hint
                ),
                helperText = context.getString(
                    if (isPin) R.string.lock_security_pin_helper else R.string.lock_security_password_helper
                ),
                numericOnly = isPin,
                validationError = context.getString(
                    if (isPin) R.string.lock_security_pin_error else R.string.lock_security_password_error
                ),
                resetLabel = if (prefs.hasLockPasscode()) {
                    context.getString(R.string.lock_security_reset_default)
                } else {
                    null
                },
                onReset = {
                    prefs.clearLockPasscode()
                    Toast.makeText(context, R.string.lock_security_reset_done, Toast.LENGTH_SHORT).show()
                    onChanged()
                },
                onSave = { secret ->
                    prefs.setLockPasscode(secret)
                    prefs.logPolicy(context.getString(R.string.log_lock_security_changed))
                    Toast.makeText(context, R.string.lock_security_saved, Toast.LENGTH_SHORT).show()
                    onChanged()
                }
            )
        }

        syncAllControls()

        clockButtons.forEach { (style, btn) ->
            btn.setOnClickListener {
                if (syncing) return@setOnClickListener
                prefs.lockClockStyle = style.id
                renderClockStyleButtons()
                renderLivePreview()
                onChanged()
            }
        }

        root.findViewById<View>(R.id.custClock24hRow).setOnClickListener {
            clock24hSwitch.toggle()
        }
        clock24hSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncing) return@setOnCheckedChangeListener
            prefs.lockClock24Hour = checked
            renderLivePreview()
            onChanged()
        }

        root.findViewById<View>(R.id.custClockSecondsRow).setOnClickListener {
            clockSecondsSwitch.toggle()
        }
        clockSecondsSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncing) return@setOnCheckedChangeListener
            prefs.lockShowSeconds = checked
            renderLivePreview()
            onChanged()
        }

        cardStyleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncing || !isChecked) return@addOnButtonCheckedListener
            prefs.lockCardStyle = when (checkedId) {
                R.id.custCardTinted -> LockCardStyle.TINTED.id
                R.id.custCardSolid -> LockCardStyle.SOLID.id
                R.id.custCardOutline -> LockCardStyle.OUTLINE.id
                else -> LockCardStyle.FROSTED.id
            }
            styleGroup(cardStyleGroup, accentColor())
            renderLivePreview()
            onChanged()
        }

        cornerGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncing || !isChecked) return@addOnButtonCheckedListener
            prefs.lockCornerStyle = when (checkedId) {
                R.id.custCornerSharp -> LockCornerStyle.SHARP.id
                R.id.custCornerPill -> LockCornerStyle.PILL.id
                else -> LockCornerStyle.ROUNDED.id
            }
            styleGroup(cornerGroup, accentColor())
            renderLivePreview()
            onChanged()
        }

        globalSizeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncing || !isChecked) return@addOnButtonCheckedListener
            val targetSize = when (checkedId) {
                R.id.custAllMedium -> LockWidgetSize.MEDIUM
                R.id.custAllLarge -> LockWidgetSize.LARGE
                else -> LockWidgetSize.SMALL
            }
            val updated = LockScreenConfig.applyGlobalSize(prefs.lockWidgetSlots(), targetSize)
            prefs.setLockWidgetSlots(updated)
            syncGlobalSizeBar()
            renderWidgetsList()
            onChanged()
        }

        unlockModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncing || !isChecked) return@addOnButtonCheckedListener
            val nextMode = when (checkedId) {
                R.id.custUnlockPin -> LockUnlockPolicy.MODE_PIN
                R.id.custUnlockPassword -> LockUnlockPolicy.MODE_PASSWORD
                else -> LockUnlockPolicy.MODE_SWIPE
            }
            prefs.lockUnlockMode = nextMode
            prefs.logPolicy(context.getString(R.string.log_lock_security_changed))
            styleGroup(unlockModeGroup, accentColor())
            setUnlockPassButton.visibility =
                if (LockUnlockPolicy.requiresCredential(nextMode)) View.VISIBLE else View.GONE
            onChanged()
            if (LockUnlockPolicy.requiresCredential(nextMode) && !prefs.hasLockPasscode()) {
                promptLockSecret(nextMode)
            }
        }

        setUnlockPassButton.setOnClickListener {
            val mode = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode)
            if (LockUnlockPolicy.requiresCredential(mode)) {
                promptLockSecret(mode)
            }
        }

        idleTimeoutRow.setOnClickListener {
            val next = LockScreenIdlePolicy.nextPresetSeconds(prefs.lockIdleTimeoutSeconds)
            prefs.lockIdleTimeoutSeconds = next
            idleTimeoutValue.text = formatIdleTimeout(next)
            onChanged()
        }

        cooldownRow.setOnClickListener {
            val next = LockCooldownPolicy.nextPresetSeconds(prefs.lockCooldownSeconds)
            prefs.lockCooldownSeconds = next
            cooldownValue.text = formatCooldown(next)
            onChanged()
        }

        root.findViewById<View>(R.id.custShowCustomizeRow).setOnClickListener {
            showCustomizeSwitch.toggle()
        }
        showCustomizeSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncing) return@setOnCheckedChangeListener
            prefs.lockShowCustomizeButton = checked
            onChanged()
        }

        root.findViewById<View>(R.id.custResetButton).setOnClickListener {
            prefs.lockTheme = LockTheme.MIDNIGHT.id
            prefs.lockAccent = LockAccent.TEAL.id
            prefs.lockClockStyle = LockClockStyle.EDITORIAL.id
            prefs.lockCardStyle = LockCardStyle.FROSTED.id
            prefs.lockCornerStyle = LockCornerStyle.ROUNDED.id
            prefs.lockClock24Hour = true
            prefs.lockShowSeconds = false
            prefs.lockShowCustomizeButton = true
            prefs.lockIdleTimeoutSeconds = LockScreenIdlePolicy.TIMEOUT_OFF
            prefs.lockCooldownSeconds = LockCooldownPolicy.DEFAULT_COOLDOWN_SECONDS
            prefs.setLockWidgetSlots(LockScreenConfig.defaultSlots())
            syncAllControls()
            onChanged()
        }

        root.findViewById<View>(R.id.custDoneButton).setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            widgetsRefresher = null
        }

        AppearanceController.applyButtonStyle(root, prefs.buttonStyle)
        dialog.show()
    }

    private fun formatIdleTimeout(seconds: Int): String = when (seconds) {
        0 -> context.getString(R.string.lock_timeout_off)
        30 -> context.getString(R.string.lock_timeout_30s)
        60 -> context.getString(R.string.lock_timeout_1m)
        120 -> context.getString(R.string.lock_timeout_2m)
        300 -> context.getString(R.string.lock_timeout_5m)
        900 -> context.getString(R.string.lock_timeout_15m)
        else -> "${seconds}s"
    }

    private fun formatCooldown(seconds: Int): String = when (seconds) {
        LockCooldownPolicy.COOLDOWN_OFF -> context.getString(R.string.lock_cooldown_off)
        LockCooldownPolicy.COOLDOWN_ESCALATING -> context.getString(R.string.lock_cooldown_escalating)
        else -> "${seconds}s"
    }

    private fun showExternalWidgetPickerDialog(
        slotIndex: Int,
        onSelected: (slotIndex: Int, provider: ComponentName) -> Unit
    ) {
        val providers = ExternalWidgetHostController.installedProviders(context)
        if (providers.isEmpty()) {
            Toast.makeText(context, R.string.lock_ext_widget_none_installed, Toast.LENGTH_SHORT).show()
            return
        }
        val items = providers.map { info ->
            val label = ExternalWidgetHostController.providerLabel(context, info)
            val app = ExternalWidgetHostController.appLabel(context, info)
            Triple(info, label, app)
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
        }
        val search = EditText(context).apply {
            hint = context.getString(R.string.lock_ext_widget_search_hint)
            maxLines = 1
            isSingleLine = true
        }
        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = android.widget.ScrollView(context).apply {
            addView(listContainer)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                context.dp(320)
            ).apply { topMargin = context.dp(8) }
        }
        container.addView(search)
        container.addView(scroll)

        val pickerDialog = AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.lock_ext_widget_picker_title_fmt, slotIndex + 1))
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .create()

        fun populate(filter: String) {
            listContainer.removeAllViews()
            val q = filter.trim().lowercase(Locale.ROOT)
            val filtered = if (q.isEmpty()) items else items.filter { (_, label, app) ->
                label.lowercase(Locale.ROOT).contains(q) || app.lowercase(Locale.ROOT).contains(q)
            }
            if (filtered.isEmpty()) {
                listContainer.addView(TextView(context).apply {
                    setText(R.string.lock_ext_widget_no_matches)
                    setPadding(context.dp(8), context.dp(16), context.dp(8), context.dp(16))
                })
                return
            }
            filtered.forEach { (info, label, app) ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
                    isClickable = true
                    isFocusable = true
                    val typed = android.util.TypedValue()
                    context.theme.resolveAttribute(android.R.attr.selectableItemBackground, typed, true)
                    setBackgroundResource(typed.resourceId)
                }
                row.addView(TextView(context).apply {
                    text = label
                    textSize = 14f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
                row.addView(TextView(context).apply {
                    text = app
                    textSize = 12f
                    alpha = 0.72f
                })
                row.setOnClickListener {
                    pickerDialog.dismiss()
                    info.provider?.let { component -> onSelected(slotIndex, component) }
                }
                listContainer.addView(row)
            }
        }

        populate("")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                populate(s?.toString().orEmpty())
            }
        })
        pickerDialog.show()
    }

    private fun refreshAllSegmentedStyles(
        card: MaterialButtonToggleGroup,
        corner: MaterialButtonToggleGroup,
        globalSize: MaterialButtonToggleGroup,
        unlockMode: MaterialButtonToggleGroup,
        accentColor: Int
    ) {
        styleGroup(card, accentColor)
        styleGroup(corner, accentColor)
        styleGroup(globalSize, accentColor)
        styleGroup(unlockMode, accentColor)
    }

    private fun styleGroup(group: MaterialButtonToggleGroup, accentColor: Int) {
        val checkedId = group.checkedButtonId
        val activeBg = withAlpha(accentColor, 0x52)
        val activeInk = LockScreenConfig.contrastingInkFor(
            LockScreenConfig.compositeOver(activeBg, 0xFF141414.toInt())
        )
        for (i in 0 until group.childCount) {
            val btn = group.getChildAt(i) as? MaterialButton ?: continue
            val active = btn.id == checkedId
            btn.backgroundTintList = ColorStateList.valueOf(
                if (active) activeBg else 0x16FFFFFF
            )
            btn.strokeWidth = btn.context.dp(if (active) 2 else 1)
            btn.strokeColor = ColorStateList.valueOf(
                if (active) accentColor else 0x38FFFFFF
            )
            btn.setTextColor(if (active) activeInk else 0xFFD4D4D4.toInt())
        }
    }

    companion object {
        fun withAlpha(color: Int, alphaByte: Int): Int =
            (color and 0x00FFFFFF) or ((alphaByte and 0xFF) shl 24)

        fun clockStyleLabelRes(style: LockClockStyle): Int = when (style) {
            LockClockStyle.EDITORIAL -> R.string.lock_clock_editorial
            LockClockStyle.GEOMETRIC -> R.string.lock_clock_geometric
            LockClockStyle.BOLD -> R.string.lock_clock_bold
            LockClockStyle.STACKED -> R.string.lock_clock_stacked
            LockClockStyle.RETRO -> R.string.lock_clock_retro
            LockClockStyle.SERIF -> R.string.lock_clock_serif
            LockClockStyle.TECH_MONO -> R.string.lock_clock_tech_mono
            LockClockStyle.COMPACT -> R.string.lock_clock_compact
        }

        fun widgetIconRes(type: LockWidgetType): Int = when (type) {
            LockWidgetType.BATTERY -> R.drawable.ic_widget_battery
            LockWidgetType.STREAK -> R.drawable.ic_widget_streak
            LockWidgetType.HABITS -> R.drawable.ic_widget_habits
            LockWidgetType.TASKS -> R.drawable.ic_widget_tasks
            LockWidgetType.FOCUS -> R.drawable.ic_widget_focus
            LockWidgetType.GOALS -> R.drawable.ic_widget_goals
            LockWidgetType.SCHEDULE -> R.drawable.ic_widget_schedule
            LockWidgetType.SHIELD -> R.drawable.ic_widget_shield
            LockWidgetType.NOTE -> R.drawable.ic_widget_note
            LockWidgetType.DETOX -> R.drawable.ic_widget_detox
            LockWidgetType.ALARM_SCHEDULE -> R.drawable.ic_widget_alarm
            LockWidgetType.MEDIA -> R.drawable.ic_widget_media
            LockWidgetType.THIRD_PARTY_1, LockWidgetType.THIRD_PARTY_2 -> R.drawable.ic_widget_external
        }

        fun widgetTitleRes(type: LockWidgetType): Int = when (type) {
            LockWidgetType.BATTERY -> R.string.lock_widget_battery_title
            LockWidgetType.STREAK -> R.string.lock_widget_streak_title
            LockWidgetType.HABITS -> R.string.lock_widget_habits_title
            LockWidgetType.TASKS -> R.string.lock_widget_tasks_title
            LockWidgetType.FOCUS -> R.string.lock_widget_focus_title
            LockWidgetType.GOALS -> R.string.lock_widget_goals_title
            LockWidgetType.SCHEDULE -> R.string.lock_widget_schedule_title
            LockWidgetType.SHIELD -> R.string.lock_widget_shield_title
            LockWidgetType.NOTE -> R.string.lock_widget_note_title
            LockWidgetType.DETOX -> R.string.lock_widget_detox_title
            LockWidgetType.ALARM_SCHEDULE -> R.string.lock_widget_alarm_schedule_title
            LockWidgetType.MEDIA -> R.string.lock_widget_media_title
            LockWidgetType.THIRD_PARTY_1 -> R.string.lock_widget_ext_1_title
            LockWidgetType.THIRD_PARTY_2 -> R.string.lock_widget_ext_2_title
        }

        fun widgetDescRes(type: LockWidgetType): Int = when (type) {
            LockWidgetType.BATTERY -> R.string.lock_widget_battery_desc
            LockWidgetType.STREAK -> R.string.lock_widget_stats_desc
            LockWidgetType.HABITS -> R.string.lock_widget_habits_desc
            LockWidgetType.TASKS -> R.string.lock_widget_tasks_desc
            LockWidgetType.FOCUS -> R.string.lock_widget_focus_desc
            LockWidgetType.GOALS -> R.string.lock_widget_goals_desc
            LockWidgetType.SCHEDULE -> R.string.lock_widget_schedule_desc
            LockWidgetType.SHIELD -> R.string.lock_widget_shield_desc
            LockWidgetType.NOTE -> R.string.lock_widget_note_desc
            LockWidgetType.DETOX -> R.string.lock_widget_detox_desc
            LockWidgetType.ALARM_SCHEDULE -> R.string.lock_widget_alarm_schedule_desc
            LockWidgetType.MEDIA -> R.string.lock_widget_media_desc
            LockWidgetType.THIRD_PARTY_1, LockWidgetType.THIRD_PARTY_2 -> R.string.lock_widget_ext_desc
        }

        fun themeLabelRes(theme: LockTheme): Int = when (theme) {
            LockTheme.MIDNIGHT -> R.string.lock_theme_midnight
            LockTheme.AURORA -> R.string.lock_theme_aurora
            LockTheme.OBSIDIAN -> R.string.lock_theme_obsidian
            LockTheme.AMETHYST -> R.string.lock_theme_amethyst
            LockTheme.CRIMSON -> R.string.lock_theme_crimson
            LockTheme.SOLAR -> R.string.lock_theme_solar
        }

        fun accentLabelRes(accent: LockAccent): Int = when (accent) {
            LockAccent.TEAL -> R.string.lock_accent_teal
            LockAccent.SKY -> R.string.lock_accent_sky
            LockAccent.INDIGO -> R.string.lock_accent_indigo
            LockAccent.EMERALD -> R.string.lock_accent_emerald
            LockAccent.AMBER -> R.string.lock_accent_amber
            LockAccent.ROSE -> R.string.lock_accent_rose
            LockAccent.CORAL -> R.string.lock_accent_coral
            LockAccent.SNOW -> R.string.lock_accent_snow
        }
    }
}
