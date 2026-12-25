package com.kiosk.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.AppIconPresets
import com.kiosk.launcher.data.AppIconPresets.AppIconOverride
import com.kiosk.launcher.data.AppIconPresets.AppIconPreset
import com.kiosk.launcher.data.AppIconPresets.IconShape
import com.kiosk.launcher.data.AppIconPresets.IconStyleMode
import com.kiosk.launcher.data.AppIconPresets.PresetCategory
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskFolder
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import java.util.Locale

/**
 * Interactive editor for auto-minimalizing an app/folder's own icon or assigning any of the
 * 100 minimalist icon presets, tile style, shape, and optional per-item accent.
 */
object AppIconPickerDialog {

    fun show(
        context: Context,
        prefs: KioskPreferences,
        entry: AppEntry,
        onUpdated: () -> Unit
    ) {
        showInternal(
            context = context,
            prefs = prefs,
            displayName = entry.label,
            sourceDrawable = entry.icon,
            isFolder = false,
            existing = prefs.appIconOverride(entry.packageName),
            savedToastRes = R.string.icon_picker_saved_toast,
            resetToastRes = R.string.icon_picker_reset_toast,
            onPersist = { override -> prefs.setAppIconOverride(entry.packageName, override) },
            onUpdated = onUpdated
        )
    }

    fun showForFolder(
        context: Context,
        prefs: KioskPreferences,
        folder: KioskFolder,
        onUpdated: () -> Unit
    ) {
        showInternal(
            context = context,
            prefs = prefs,
            displayName = folder.name,
            sourceDrawable = null,
            isFolder = true,
            existing = prefs.folderIconOverride(folder.id),
            savedToastRes = R.string.icon_picker_folder_saved_toast,
            resetToastRes = R.string.icon_picker_folder_reset_toast,
            onPersist = { override -> prefs.setFolderIconOverride(folder.id, override) },
            onUpdated = onUpdated
        )
    }

    private fun showInternal(
        context: Context,
        prefs: KioskPreferences,
        displayName: String,
        sourceDrawable: Drawable?,
        isFolder: Boolean,
        existing: AppIconOverride?,
        savedToastRes: Int,
        resetToastRes: Int,
        onPersist: (AppIconOverride?) -> Unit,
        onUpdated: () -> Unit
    ) {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_app_icon_picker, null)
        val previewIcon = view.findViewById<ImageView>(R.id.pickerPreviewIcon)
        val previewAppName = view.findViewById<TextView>(R.id.pickerPreviewAppName)
        val previewPresetName = view.findViewById<TextView>(R.id.pickerPreviewPresetName)
        val minimalizeButton = view.findViewById<MaterialButton>(R.id.pickerMinimalizeButton)
        val styleGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.pickerStyleGroup)
        val shapeGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.pickerShapeGroup)
        val accentContainer = view.findViewById<LinearLayout>(R.id.pickerAccentContainer)
        val searchInput = view.findViewById<TextInputEditText>(R.id.pickerSearchInput)
        val categoryChips = view.findViewById<ChipGroup>(R.id.pickerCategoryChips)
        val grid = view.findViewById<RecyclerView>(R.id.pickerPresetGrid)

        var selectedPresetId = existing?.presetId ?: 1
        var selectedStyle = existing?.styleMode ?: prefs.globalIconStyle
        var selectedShape = existing?.shape ?: prefs.globalIconShape
        var selectedAccentId: String? =
            if (existing != null) existing.customAccentId else prefs.globalIconAccent
        var useAutoMinimal = existing?.autoMinimal ?: false
        var activeCategory: PresetCategory? = null
        var searchQuery = ""

        val palette = AppearanceController.palette(context, prefs)
        previewAppName.text = displayName

        lateinit var gridAdapter: PresetGridAdapter

        fun updateMinimalizeButtonStyle() {
            if (useAutoMinimal) {
                minimalizeButton.backgroundTintList = ColorStateList.valueOf(palette.accentSoft)
                minimalizeButton.strokeColor = ColorStateList.valueOf(palette.uiAccent)
                minimalizeButton.strokeWidth = context.dp(2)
                minimalizeButton.setTextColor(palette.uiAccent)
                minimalizeButton.setText(R.string.icon_picker_minimalized_btn)
            } else {
                minimalizeButton.backgroundTintList = ColorStateList.valueOf(palette.secondaryButtonBg)
                minimalizeButton.strokeColor = ColorStateList.valueOf(palette.cardStroke)
                minimalizeButton.strokeWidth = context.dp(1)
                minimalizeButton.setTextColor(palette.secondaryButtonFg)
                minimalizeButton.setText(R.string.icon_picker_minimalize_btn)
            }
        }

        fun updatePreview() {
            val override = AppIconOverride(
                presetId = selectedPresetId,
                styleMode = selectedStyle,
                shape = selectedShape,
                customAccentId = selectedAccentId,
                autoMinimal = useAutoMinimal
            )
            if (useAutoMinimal) {
                previewIcon.setImageDrawable(
                    AppIconRenderer.renderAutoMinimalPreview(
                        context = context,
                        prefs = prefs,
                        sourceDrawable = sourceDrawable,
                        override = override,
                        isFolder = isFolder,
                        sizePx = context.dp(56)
                    )
                )
                previewPresetName.setText(R.string.icon_picker_minimalized_label)
            } else {
                previewIcon.setImageDrawable(AppIconRenderer.renderOverride(context, prefs, override, context.dp(56)))
                val preset = AppIconPresets.byId(selectedPresetId)
                previewPresetName.text = "${preset.id}/${AppIconPresets.PRESETS.size} · ${preset.title}"
            }
            updateMinimalizeButtonStyle()
        }

        minimalizeButton.setOnClickListener {
            useAutoMinimal = !useAutoMinimal
            updatePreview()
            gridAdapter.notifyDataSetChanged()
        }

        fun filterPresets(): List<AppIconPreset> {
            val q = searchQuery.lowercase(Locale.getDefault())
            return AppIconPresets.PRESETS.filter { preset ->
                val catOk = activeCategory == null || preset.category == activeCategory
                val queryOk = q.isEmpty() ||
                    preset.title.lowercase(Locale.getDefault()).contains(q) ||
                    preset.key.lowercase(Locale.getDefault()).contains(q) ||
                    preset.id.toString() == q
                catOk && queryOk
            }
        }

        fun renderAccentOptions() {
            accentContainer.removeAllViews()
            fun addAccentChip(accent: LockAccent?, labelText: String) {
                val selected = selectedAccentId == accent?.id
                val chipLayout = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
                    isClickable = true
                    isFocusable = true
                    minimumWidth = context.dp(48)
                    minimumHeight = context.dp(48)
                }
                val dotColor = if (accent == null) {
                    palette.uiAccent
                } else if (palette.isDark) {
                    accent.colorArgb
                } else {
                    AppThemePalette.lightReadableAccent(accent)
                }
                val dot = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(context.dp(28), context.dp(28))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(dotColor)
                        setStroke(
                            context.dp(if (selected) 3 else 1),
                            if (selected) palette.primaryText else palette.cardStroke
                        )
                    }
                }
                val label = TextView(context).apply {
                    text = labelText
                    textSize = 10f
                    setTextColor(if (selected) palette.uiAccent else palette.secondaryText)
                    setPadding(0, context.dp(2), 0, 0)
                }
                chipLayout.addView(dot)
                chipLayout.addView(label)
                chipLayout.setOnClickListener {
                    selectedAccentId = accent?.id
                    renderAccentOptions()
                    updatePreview()
                    gridAdapter.notifyDataSetChanged()
                }
                accentContainer.addView(chipLayout)
            }

            addAccentChip(null, context.getString(R.string.icon_picker_accent_global))
            LockAccent.entries.forEach { accent ->
                addAccentChip(
                    accent,
                    context.getString(LockScreenCustomizerSheet.accentLabelRes(accent))
                )
            }
        }

        // Category chips
        val chipIdMap = linkedMapOf<Int, PresetCategory?>()
        val allChipId = View.generateViewId()
        chipIdMap[allChipId] = null
        categoryChips.addView(Chip(context).apply {
            id = allChipId
            text = context.getString(R.string.icon_cat_all)
            isCheckable = true
            isChecked = true
        })
        PresetCategory.entries.forEach { cat ->
            val cid = View.generateViewId()
            chipIdMap[cid] = cat
            categoryChips.addView(Chip(context).apply {
                id = cid
                text = context.getString(AppIconRenderer.categoryLabelRes(cat))
                isCheckable = true
            })
        }

        gridAdapter = PresetGridAdapter(
            context = context,
            palette = palette,
            selectedPresetProvider = { if (useAutoMinimal) -1 else selectedPresetId },
            styleProvider = { selectedStyle },
            shapeProvider = { selectedShape },
            accentProvider = { selectedAccentId },
            onSelect = { preset ->
                useAutoMinimal = false
                selectedPresetId = preset.id
                updatePreview()
                gridAdapter.notifyDataSetChanged()
            }
        )
        grid.layoutManager = GridLayoutManager(context, 5)
        grid.adapter = gridAdapter
        gridAdapter.submit(filterPresets())

        categoryChips.setOnCheckedStateChangeListener { _, checkedIds ->
            val firstId = checkedIds.firstOrNull()
            activeCategory = firstId?.let { chipIdMap[it] }
            gridAdapter.submit(filterPresets())
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString().orEmpty().trim()
                gridAdapter.submit(filterPresets())
            }
        })

        styleGroup.check(
            when (selectedStyle) {
                IconStyleMode.THEME_AUTO -> R.id.pickerStyleAuto
                IconStyleMode.MONOCHROME -> R.id.pickerStyleMono
                IconStyleMode.ACCENT_SOLID -> R.id.pickerStyleSolid
                IconStyleMode.INVERTED -> R.id.pickerStyleInverted
            }
        )
        styleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            selectedStyle = when (checkedId) {
                R.id.pickerStyleMono -> IconStyleMode.MONOCHROME
                R.id.pickerStyleSolid -> IconStyleMode.ACCENT_SOLID
                R.id.pickerStyleInverted -> IconStyleMode.INVERTED
                else -> IconStyleMode.THEME_AUTO
            }
            AppearanceController.styleSegmentedGroup(styleGroup, palette)
            updatePreview()
            gridAdapter.notifyDataSetChanged()
        }

        shapeGroup.check(
            when (selectedShape) {
                IconShape.SQUIRCLE -> R.id.pickerShapeSquircle
                IconShape.ROUNDED -> R.id.pickerShapeRounded
                IconShape.CIRCLE -> R.id.pickerShapeCircle
            }
        )
        shapeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            selectedShape = when (checkedId) {
                R.id.pickerShapeRounded -> IconShape.ROUNDED
                R.id.pickerShapeCircle -> IconShape.CIRCLE
                else -> IconShape.SQUIRCLE
            }
            AppearanceController.styleSegmentedGroup(shapeGroup, palette)
            updatePreview()
            gridAdapter.notifyDataSetChanged()
        }

        renderAccentOptions()
        updatePreview()

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.icon_picker_title_fmt, displayName))
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.icon_picker_reset) { _, _ ->
                onPersist(null)
                AppIconRenderer.clearCache()
                Toast.makeText(context, resetToastRes, Toast.LENGTH_SHORT).show()
                onUpdated()
            }
            .setPositiveButton(R.string.icon_picker_apply) { _, _ ->
                val override = AppIconOverride(
                    presetId = selectedPresetId,
                    styleMode = selectedStyle,
                    shape = selectedShape,
                    customAccentId = selectedAccentId,
                    autoMinimal = useAutoMinimal
                )
                onPersist(override)
                AppIconRenderer.clearCache()
                Toast.makeText(context, savedToastRes, Toast.LENGTH_SHORT).show()
                onUpdated()
            }
            .create()

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
            updateMinimalizeButtonStyle()
        }
        dialog.show()
    }

    private class PresetGridAdapter(
        private val context: Context,
        private val palette: AppThemePalette.ResolvedPalette,
        private val selectedPresetProvider: () -> Int,
        private val styleProvider: () -> IconStyleMode,
        private val shapeProvider: () -> IconShape,
        private val accentProvider: () -> String?,
        private val onSelect: (AppIconPreset) -> Unit
    ) : RecyclerView.Adapter<PresetGridAdapter.Holder>() {

        private val items = mutableListOf<AppIconPreset>()

        fun submit(list: List<AppIconPreset>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_icon_preset_cell, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val preset = items[position]
            val selected = preset.id == selectedPresetProvider()
            holder.root.background = GradientDrawable().apply {
                cornerRadius = context.dp(14).toFloat()
                setColor(if (selected) palette.accentSoft else palette.surfaceAlt)
                setStroke(
                    context.dp(if (selected) 2 else 1),
                    if (selected) palette.uiAccent else palette.cardStroke
                )
            }
            holder.icon.setImageDrawable(
                AppIconRenderer.buildPresetCatalogPreview(
                    context = context,
                    palette = palette,
                    preset = preset,
                    styleMode = styleProvider(),
                    shape = shapeProvider(),
                    customAccentId = accentProvider(),
                    sizePx = context.dp(42)
                )
            )
            holder.root.contentDescription = preset.title
            holder.root.setOnClickListener { onSelect(preset) }
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val root: View = view.findViewById(R.id.presetCellRoot)
            val icon: ImageView = view.findViewById(R.id.presetCellIcon)
        }
    }
}
