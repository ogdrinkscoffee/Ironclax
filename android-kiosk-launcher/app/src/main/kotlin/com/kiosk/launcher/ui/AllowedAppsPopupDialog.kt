package com.kiosk.launcher.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.MindfulPausePolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskPreferences
import java.util.Locale

/**
 * Searchable modal popup to preview and edit every installed app's allowed status,
 * weekday/weekend allowlist membership, icon customization, App Access PIN requirement,
 * mindful launch pause timer, and Home screen visibility (Hide / Show).
 */
object AllowedAppsPopupDialog {

    fun show(
        activity: Activity,
        prefs: KioskPreferences,
        installedApps: List<AppEntry>,
        editingWeekendAllowlist: Boolean,
        isRowAllowed: (String) -> Boolean,
        onPolicyChanged: () -> Unit,
        onSummaryUpdated: () -> Unit
    ) {
        val palette = AppearanceController.palette(activity, prefs)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padH = activity.dp(18)
            val padTop = activity.dp(10)
            val padBottom = activity.dp(6)
            setPadding(padH, padTop, padH, padBottom)
        }

        val countHeader = TextView(activity).apply {
            textSize = 11.5f
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextColor(palette.secondaryText)
            setPadding(0, 0, 0, activity.dp(8))
        }
        root.addView(countHeader)

        val quickActionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = activity.dp(8)
            }
        }
        lateinit var renderRows: () -> Unit

        val generalIconsBtn = MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f).apply {
                marginEnd = activity.dp(6)
            }
            minHeight = activity.dp(38)
            minWidth = 0
            insetTop = 0
            insetBottom = 0
            text = activity.getString(R.string.general_icon_settings_btn)
            textSize = 11.5f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(palette.pillBg)
            setTextColor(palette.primaryText)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(palette.cardStroke)
            setOnClickListener {
                it.hapticTick()
                GeneralIconSettingsDialog.show(activity, prefs) {
                    renderRows()
                    onSummaryUpdated()
                }
            }
        }

        val dangerColor = ContextCompat.getColor(activity, R.color.danger)
        val removeAllBtn = MaterialButton(activity).apply {
            tag = AppearanceController.ROLE_BTN_CUSTOM
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            minHeight = activity.dp(38)
            minWidth = 0
            insetTop = 0
            insetBottom = 0
            text = activity.getString(R.string.allowed_apps_remove_all_btn)
            textSize = 11.5f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            cornerRadius = activity.dp(10)
            backgroundTintList = ColorStateList.valueOf(palette.pillBg)
            setTextColor(dangerColor)
            strokeWidth = activity.dp(1)
            strokeColor = ColorStateList.valueOf(dangerColor)
        }
        quickActionsRow.addView(generalIconsBtn)
        quickActionsRow.addView(removeAllBtn)
        root.addView(quickActionsRow)

        val searchLayout = TextInputLayout(
            activity,
            null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            hint = activity.getString(R.string.apps_search_hint)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            boxStrokeColor = palette.uiAccent
            hintTextColor = ColorStateList.valueOf(palette.secondaryText)
        }
        val searchInput = TextInputEditText(searchLayout.context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            maxLines = 1
            textSize = 13f
            setTextColor(palette.primaryText)
            setHintTextColor(palette.secondaryText)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        searchLayout.addView(searchInput)
        root.addView(searchLayout)

        val maxListHeight = (activity.resources.displayMetrics.heightPixels * 0.52f).toInt()
        val scrollView = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                maxListHeight
            ).apply {
                topMargin = activity.dp(8)
            }
            isVerticalScrollBarEnabled = true
        }
        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scrollView.addView(listContainer)
        root.addView(scrollView)

        val checkStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val checkTint = ColorStateList(checkStates, intArrayOf(palette.uiAccent, palette.secondaryText))

        var currentQuery = ""

        fun updateCount() {
            val allowedCount = installedApps.count { isRowAllowed(it.packageName) }
            countHeader.text = if (prefs.allowAllApps) {
                activity.getString(R.string.apps_count_all_fmt, allowedCount)
            } else {
                activity.getString(R.string.apps_count_allowed_fmt, allowedCount, installedApps.size)
            }
            val anyAllowed = prefs.allowAllApps || allowedCount > 0
            removeAllBtn.isEnabled = anyAllowed
            removeAllBtn.alpha = if (anyAllowed) 1f else 0.45f
        }

        removeAllBtn.setOnClickListener {
            it.hapticTick()
            prefs.clearAllowedPackagesForScope(editingWeekendAllowlist)
            renderRows()
            onSummaryUpdated()
            onPolicyChanged()
            Toast.makeText(activity, R.string.allowed_apps_removed_all_toast, Toast.LENGTH_SHORT).show()
        }

        renderRows = renderRows@{
            listContainer.removeAllViews()
            updateCount()

            if (installedApps.isEmpty()) {
                listContainer.addView(TextView(activity).apply {
                    setText(R.string.no_launchable_apps_short)
                    setTextColor(palette.secondaryText)
                    textSize = 13f
                    setPadding(0, activity.dp(12), 0, activity.dp(12))
                })
                return@renderRows
            }

            val q = currentQuery.lowercase(Locale.getDefault())
            val filtered = if (q.isEmpty()) {
                installedApps
            } else {
                installedApps.filter {
                    it.label.lowercase(Locale.getDefault()).contains(q) ||
                        it.packageName.lowercase(Locale.getDefault()).contains(q)
                }
            }

            if (filtered.isEmpty()) {
                listContainer.addView(TextView(activity).apply {
                    setText(R.string.apps_filter_empty)
                    setTextColor(palette.secondaryText)
                    textSize = 13f
                    setPadding(0, activity.dp(12), 0, activity.dp(12))
                })
                return@renderRows
            }

            filtered.forEach { entry ->
                val row = activity.layoutInflater.inflate(
                    R.layout.item_admin_app_toggle,
                    listContainer,
                    false
                )
                val toggleIcon = row.findViewById<ImageView>(R.id.toggleIcon)
                toggleIcon.setImageDrawable(
                    AppIconRenderer.renderAppIcon(activity, prefs, entry, activity.dp(36))
                )
                row.findViewById<TextView>(R.id.toggleLabel).apply {
                    text = entry.label
                    setTextColor(palette.primaryText)
                }

                val allowedForRow = isRowAllowed(entry.packageName)
                val passwordCheck = row.findViewById<MaterialCheckBox>(R.id.requirePasswordCheck)
                val editIconButton = row.findViewById<MaterialButton>(R.id.editAppIconButton)
                val mindfulPauseButton = row.findViewById<MaterialButton>(R.id.mindfulPauseButton)

                val openIconPicker = {
                    AppIconPickerDialog.show(activity, prefs, entry) {
                        renderRows()
                        onSummaryUpdated()
                    }
                }
                toggleIcon.setOnClickListener {
                    it.hapticTick()
                    openIconPicker()
                }
                editIconButton.setTextColor(palette.uiAccent)
                editIconButton.iconTint = ColorStateList.valueOf(palette.uiAccent)
                editIconButton.setOnClickListener {
                    it.hapticTick()
                    openIconPicker()
                }

                fun updateMindfulPauseText() {
                    val secs = prefs.mindfulPauseSeconds(entry.packageName)
                    mindfulPauseButton.text = if (secs > 0) {
                        activity.getString(R.string.mindful_pause_chip_fmt, secs)
                    } else {
                        activity.getString(R.string.mindful_pause_chip_off)
                    }
                }
                updateMindfulPauseText()
                mindfulPauseButton.setTextColor(palette.uiAccent)
                mindfulPauseButton.iconTint = ColorStateList.valueOf(palette.uiAccent)
                mindfulPauseButton.visibility =
                    if (prefs.allowAllApps || allowedForRow) View.VISIBLE else View.GONE
                mindfulPauseButton.setOnClickListener {
                    it.hapticTick()
                    val nextSecs = MindfulPausePolicy.cycleNext(
                        prefs.mindfulPauseSeconds(entry.packageName)
                    )
                    prefs.setMindfulPauseSeconds(entry.packageName, nextSecs)
                    updateMindfulPauseText()
                }

                // Inline Hide / Show Home button appended beside mindfulPauseButton
                val pauseParent = mindfulPauseButton.parent as? LinearLayout
                val hideToggleBtn = MaterialButton(
                    activity,
                    null,
                    com.google.android.material.R.attr.borderlessButtonStyle
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = activity.dp(0)
                    }
                    minHeight = activity.dp(36)
                    minWidth = 0
                    insetTop = 0
                    insetBottom = 0
                    textSize = 11f
                    setIconResource(R.drawable.ic_preset_82_eye)
                    iconSize = activity.dp(14)
                    fun syncHiddenStyle() {
                        val isHidden = prefs.hiddenHomePackages.contains(entry.packageName)
                        text = activity.getString(
                            if (isHidden) R.string.allowed_apps_popup_hide_home
                            else R.string.allowed_apps_popup_shown_home
                        )
                        val color = if (isHidden) palette.uiAccent else palette.secondaryText
                        setTextColor(color)
                        iconTint = ColorStateList.valueOf(color)
                    }
                    syncHiddenStyle()
                    setOnClickListener {
                        it.hapticTick()
                        val nextHidden = !prefs.hiddenHomePackages.contains(entry.packageName)
                        prefs.setAppHiddenOnHome(entry.packageName, nextHidden)
                        syncHiddenStyle()
                        onSummaryUpdated()
                    }
                }
                if (pauseParent != null) {
                    val wrapRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    }
                    val idx = pauseParent.indexOfChild(mindfulPauseButton)
                    pauseParent.removeView(mindfulPauseButton)
                    wrapRow.addView(mindfulPauseButton)
                    wrapRow.addView(hideToggleBtn)
                    pauseParent.addView(wrapRow, idx)
                }

                passwordCheck.buttonTintList = checkTint
                passwordCheck.setTextColor(palette.secondaryText)
                passwordCheck.setOnCheckedChangeListener(null)
                passwordCheck.isChecked = prefs.isAppPasswordRequired(entry.packageName)
                val passwordEnabled = prefs.allowAllApps || prefs.isAllowlistedAnywhere(entry.packageName)
                passwordCheck.isEnabled = passwordEnabled
                passwordCheck.alpha = if (passwordEnabled) 1f else 0.45f
                passwordCheck.setOnCheckedChangeListener { _, checked ->
                    prefs.setAppPasswordRequired(entry.packageName, checked)
                }

                val switch = row.findViewById<SwitchMaterial>(R.id.toggleSwitch)
                AppearanceController.applySwitchPalette(switch, palette)
                switch.setOnCheckedChangeListener(null)
                switch.isChecked = allowedForRow
                switch.isEnabled = true
                switch.alpha = 1f
                switch.setOnCheckedChangeListener { _, checked ->
                    if (!checked && prefs.allowAllApps) {
                        prefs.removeAppFromKioskScreen(
                            packageName = entry.packageName,
                            visiblePackagesSnapshot = installedApps.map { it.packageName }
                        )
                        renderRows()
                        onSummaryUpdated()
                        onPolicyChanged()
                        return@setOnCheckedChangeListener
                    }
                    if (prefs.scheduleEnabled) {
                        prefs.setDayAllowed(entry.packageName, checked, editingWeekendAllowlist)
                    } else {
                        prefs.setAppAllowed(entry.packageName, checked)
                    }
                    val nextPasswordEnabled =
                        prefs.allowAllApps || prefs.isAllowlistedAnywhere(entry.packageName)
                    passwordCheck.isEnabled = nextPasswordEnabled
                    passwordCheck.alpha = if (nextPasswordEnabled) 1f else 0.45f
                    mindfulPauseButton.visibility =
                        if (prefs.allowAllApps || isRowAllowed(entry.packageName)) View.VISIBLE else View.GONE
                    updateCount()
                    onSummaryUpdated()
                    onPolicyChanged()
                }

                row.setOnClickListener {
                    switch.toggle()
                }

                listContainer.addView(row)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                currentQuery = s?.toString().orEmpty().trim()
                renderRows()
            }
        })

        renderRows()

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.allowed_apps_popup_title)
            .setView(root)
            .setPositiveButton(R.string.allowed_apps_popup_close, null)
            .setOnDismissListener {
                onSummaryUpdated()
                onPolicyChanged()
            }
            .show()

        AppearanceController.applyToDialog(dialog, prefs)
    }
}
