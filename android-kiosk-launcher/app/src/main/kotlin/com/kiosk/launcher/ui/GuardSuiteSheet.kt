package com.kiosk.launcher.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.GuardSuitePolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.GuardSuiteEnforcer

/**
 * Unified adaptive bottom sheet configuring the Extended Protection Suite:
 * - Allowed App Schedules
 * - Block Popup Screen customizer
 * - Focus Mode Profiles & Triggers (quick presets, Pomodoro, Wi-Fi, GPS, charging, bedtime)
 * - Shield Suite (open caps, SafeSearch/YT/private tabs, 4 category packs, wildcard URLs, interventions)
 * - Focus notification mute / digest / badges
 * - Bulldog strict anti-bypass guards & new-install quarantine approval
 * - Accountability partner report & approval code gate
 * - Emergency peek pass & earned time balance
 */
object GuardSuiteSheet {

    private const val TAB_SCHEDULES = 0
    private const val TAB_POPUP = 1
    private const val TAB_FOCUS = 2
    private const val TAB_SHIELD = 3
    private const val TAB_PARTNER = 4

    fun show(
        activity: Activity,
        prefs: KioskPreferences,
        policy: DevicePolicyHelper,
        installedApps: List<AppEntry>,
        onRequireReleaseGate: (label: String, onRevertUi: () -> Unit, onAllowed: () -> Unit) -> Unit,
        onChanged: () -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val handle = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
            tag = AppearanceController.ROLE_DRAG_HANDLE
        }
        val title = TextView(activity).apply {
            text = activity.getString(R.string.guard_sheet_title)
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            setPadding(dp(20), 0, dp(20), dp(4))
        }
        header.addView(handle)
        header.addView(title)

        val tabLabels = listOf(
            R.string.guard_tab_schedules,
            R.string.guard_tab_popup,
            R.string.guard_tab_focus,
            R.string.guard_tab_shield,
            R.string.guard_tab_partner
        )
        var activeTab = TAB_SCHEDULES

        val tabBarScroll = android.widget.HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val tabBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(6), dp(20), dp(8))
        }
        tabBarScroll.addView(tabBar)
        header.addView(tabBarScroll)

        val headerDivider = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            tag = AppearanceController.ROLE_DIVIDER
        }
        header.addView(headerDivider)
        root.addView(header)

        val contentScroll = NestedScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            clipToPadding = false
            isFillViewport = false
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(6), dp(20), dp(16))
        }
        contentScroll.addView(body)
        root.addView(contentScroll)

        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        val footerDivider = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            tag = AppearanceController.ROLE_DIVIDER
        }
        val closeBtn = MaterialButton(
            activity,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = activity.getString(R.string.close)
            minHeight = dp(48)
            isAllCaps = false
            letterSpacing = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(20)
                marginEnd = dp(20)
                topMargin = dp(10)
            }
            setOnClickListener { dialog.dismiss() }
        }
        footer.addView(footerDivider)
        footer.addView(closeBtn)
        root.addView(footer)

        fun sectionTitle(text: String): TextView = TextView(activity).apply {
            this.text = text
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            setPadding(0, dp(12), 0, dp(4))
        }

        fun bodyNote(text: String): TextView = TextView(activity).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setPadding(0, dp(2), 0, dp(6))
        }

        fun addToggle(
            parent: LinearLayout,
            label: String,
            checked: Boolean,
            requireGateWhenTurningOff: Boolean = false,
            onToggle: (Boolean) -> Unit
        ) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                setPadding(dp(2), dp(4), dp(2), dp(4))
            }
            val tv = TextView(activity).apply {
                text = label
                textSize = 14f
                setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                tag = AppearanceController.ROLE_TEXT_PRIMARY
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(12)
                }
            }
            var currentChecked = checked
            var suppressing = false
            val sw = SwitchMaterial(activity).apply { isChecked = checked }
            sw.setOnCheckedChangeListener { _, isChecked ->
                if (suppressing) return@setOnCheckedChangeListener
                if (requireGateWhenTurningOff && currentChecked && !isChecked) {
                    onRequireReleaseGate(
                        label,
                        {
                            suppressing = true
                            sw.isChecked = true
                            suppressing = false
                        },
                        {
                            currentChecked = false
                            onToggle(false)
                            onChanged()
                        }
                    )
                } else {
                    currentChecked = isChecked
                    onToggle(isChecked)
                    onChanged()
                }
            }
            row.addView(tv)
            row.addView(sw)
            parent.addView(row)
        }

        fun addActionButton(parent: LinearLayout, label: String, onClick: () -> Unit) {
            val btn = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = label
                minHeight = dp(48)
                isAllCaps = false
                letterSpacing = 0f
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                }
                setOnClickListener { onClick() }
            }
            parent.addView(btn)
        }

        var appearanceReady = false
        lateinit var renderContent: () -> Unit

        fun renderTabs() {
            tabBar.removeAllViews()
            var selectedView: View? = null
            tabLabels.forEachIndexed { idx, resId ->
                val isSelectedTab = idx == activeTab
                val styleAttr = if (isSelectedTab) com.google.android.material.R.attr.materialButtonStyle
                else com.google.android.material.R.attr.materialButtonOutlinedStyle
                val btn = MaterialButton(activity, null, styleAttr).apply {
                    text = activity.getString(resId)
                    minHeight = dp(48)
                    minimumWidth = 0
                    minWidth = 0
                    insetTop = dp(4)
                    insetBottom = dp(4)
                    cornerRadius = dp(20)
                    textSize = 12.5f
                    isAllCaps = false
                    letterSpacing = 0f
                    maxLines = 1
                    isSelected = isSelectedTab
                    setPadding(dp(14), 0, dp(14), 0)
                    tag = if (isSelectedTab) {
                        AppearanceController.ROLE_BTN_PRIMARY
                    } else {
                        AppearanceController.ROLE_BTN_COMPACT_PILL
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx < tabLabels.lastIndex) marginEnd = dp(6)
                    }
                    setOnClickListener {
                        if (activeTab == idx) return@setOnClickListener
                        activeTab = idx
                        renderTabs()
                        renderContent()
                        contentScroll.scrollTo(0, 0)
                    }
                }
                if (isSelectedTab) selectedView = btn
                tabBar.addView(btn)
            }
            if (appearanceReady) {
                AppearanceController.applyViewTree(tabBar, prefs)
            }
            val focusTarget = selectedView
            if (focusTarget != null) {
                tabBarScroll.post {
                    val left = focusTarget.left - dp(20)
                    val right = focusTarget.right + dp(20)
                    val scrollX = tabBarScroll.scrollX
                    val visibleW = tabBarScroll.width
                    if (visibleW > 0) {
                        if (left < scrollX) {
                            tabBarScroll.smoothScrollTo(left.coerceAtLeast(0), 0)
                        } else if (right > scrollX + visibleW) {
                            tabBarScroll.smoothScrollTo((right - visibleW).coerceAtLeast(0), 0)
                        }
                    }
                }
            }
        }

        renderContent = {
            body.removeAllViews()
            when (activeTab) {
                TAB_SCHEDULES -> {
                    val cfg = prefs.allowedSchedulePolicy()
                    body.addView(sectionTitle(activity.getString(R.string.guard_sched_heading)))
                    body.addView(bodyNote(activity.getString(R.string.guard_sched_desc)))
                    addToggle(body, activity.getString(R.string.guard_sched_enable), cfg.enabled, requireGateWhenTurningOff = true) { on ->
                        prefs.saveAllowedSchedulePolicy(prefs.allowedSchedulePolicy().copy(enabled = on))
                    }
                    val graceView = bodyNote(activity.getString(R.string.guard_grace_fmt, cfg.graceWarningMinutes))
                    body.addView(graceView)
                    addActionButton(body, activity.getString(R.string.guard_grace_cycle_btn)) {
                        val options = listOf(0, 2, 5, 10, 15)
                        val cur = prefs.allowedSchedulePolicy().graceWarningMinutes
                        val next = options[(options.indexOf(cur) + 1) % options.size]
                        prefs.saveAllowedSchedulePolicy(prefs.allowedSchedulePolicy().copy(graceWarningMinutes = next))
                        onChanged()
                        renderContent()
                    }
                    addActionButton(body, activity.getString(R.string.guard_sched_add_app_btn)) {
                        val pkgNames = installedApps.map { it.label to it.packageName }
                        if (pkgNames.isEmpty()) return@addActionButton
                        val labels = pkgNames.map { it.first }.toTypedArray()
                        MaterialAlertDialogBuilder(activity)
                            .setTitle(R.string.guard_sched_add_app_btn)
                            .setItems(labels) { _, which ->
                                val pkg = pkgNames[which].second
                                val current = prefs.allowedSchedulePolicy()
                                val wins = current.appWindows.toMutableMap()
                                wins[pkg] = listOf(GuardSuitePolicy.ScheduleWindow(GuardSuitePolicy.ALL_DAYS_MASK, 9 * 60, 17 * 60))
                                prefs.saveAllowedSchedulePolicy(current.copy(enabled = true, appWindows = wins))
                                onChanged()
                                renderContent()
                            }.showThemed(prefs)
                    }
                    cfg.appWindows.forEach { (pkg, wins) ->
                        val label = installedApps.firstOrNull { it.packageName == pkg }?.label ?: pkg
                        val summary = wins.joinToString(", ") {
                            "${GuardSuitePolicy.formatMinuteOfDay(it.startMinute)}–${GuardSuitePolicy.formatMinuteOfDay(it.endMinute)}"
                        }
                        body.addView(bodyNote("$label: $summary"))
                        addActionButton(body, activity.getString(R.string.guard_remove_fmt, label)) {
                            onRequireReleaseGate(label, {}) {
                                val c = prefs.allowedSchedulePolicy()
                                prefs.saveAllowedSchedulePolicy(c.copy(appWindows = c.appWindows - pkg))
                                onChanged()
                                renderContent()
                            }
                        }
                    }
                }
                TAB_POPUP -> {
                    val cfg = prefs.blockScreenPolicy()
                    body.addView(sectionTitle(activity.getString(R.string.guard_popup_heading)))
                    body.addView(bodyNote(activity.getString(R.string.guard_popup_mode_fmt, cfg.mode)))
                    addActionButton(body, activity.getString(R.string.guard_popup_cycle_mode)) {
                        val nextMode = when (prefs.blockScreenPolicy().mode) {
                            GuardSuitePolicy.MODE_OVERLAY -> GuardSuitePolicy.MODE_POPUP_CARD
                            GuardSuitePolicy.MODE_POPUP_CARD -> GuardSuitePolicy.MODE_SILENT_HOME
                            else -> GuardSuitePolicy.MODE_OVERLAY
                        }
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(mode = nextMode))
                        onChanged()
                        renderContent()
                    }
                    addToggle(body, activity.getString(R.string.guard_cat_apps), cfg.appsAndTimers) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(appsAndTimers = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_cat_web), cfg.webAndBrowsers) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(webAndBrowsers = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_cat_feeds), cfg.feedsAndClipboard) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(feedsAndClipboard = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_cat_focus), cfg.focusAndSchedules) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(focusAndSchedules = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_popup_show_why), cfg.showWhyStatement) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(showWhyStatement = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_popup_show_meta), cfg.showReasonAndReset) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(showReasonAndReset = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_popup_show_count), cfg.showDailyBlockCount) {
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(showDailyBlockCount = it))
                    }
                    addActionButton(body, activity.getString(R.string.guard_popup_edit_message)) {
                        val input = EditText(activity).apply { setText(prefs.blockScreenPolicy().customMessage) }
                        MaterialAlertDialogBuilder(activity)
                            .setTitle(R.string.guard_popup_edit_message)
                            .setView(input)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(customMessage = input.text.toString().trim().take(220)))
                                onChanged()
                            }.showThemed(prefs)
                    }
                    addActionButton(body, activity.getString(R.string.guard_popup_edit_why)) {
                        val input = EditText(activity).apply { setText(prefs.blockScreenPolicy().whyStatement) }
                        MaterialAlertDialogBuilder(activity)
                            .setTitle(R.string.guard_popup_edit_why)
                            .setView(input)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(whyStatement = input.text.toString().trim().take(220)))
                                onChanged()
                            }.showThemed(prefs)
                    }
                    addActionButton(body, activity.getString(R.string.guard_popup_redirect_fmt, cfg.redirectTarget)) {
                        val nextRedir = when (prefs.blockScreenPolicy().redirectTarget) {
                            GuardSuitePolicy.REDIRECT_FOCUS -> GuardSuitePolicy.REDIRECT_NOTES
                            GuardSuitePolicy.REDIRECT_NOTES -> GuardSuitePolicy.REDIRECT_GOALS
                            GuardSuitePolicy.REDIRECT_GOALS -> GuardSuitePolicy.REDIRECT_NONE
                            else -> GuardSuitePolicy.REDIRECT_FOCUS
                        }
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(redirectTarget = nextRedir))
                        onChanged()
                        renderContent()
                    }
                    addActionButton(body, activity.getString(R.string.guard_popup_breath_fmt, cfg.breathingSeconds)) {
                        val options = listOf(0, 5, 10, 15, 30)
                        val cur = prefs.blockScreenPolicy().breathingSeconds
                        val next = options[(options.indexOf(cur) + 1) % options.size]
                        prefs.saveBlockScreenPolicy(prefs.blockScreenPolicy().copy(breathingSeconds = next))
                        onChanged()
                        renderContent()
                    }
                    addActionButton(body, activity.getString(R.string.guard_popup_preview_btn)) {
                        BlockPopupActivity.launch(
                            context = activity,
                            packageName = activity.packageName,
                            reason = activity.getString(R.string.guard_popup_preview_reason),
                            resetLabel = "12:00 AM",
                            popupCardMode = prefs.blockScreenPolicy().mode == GuardSuitePolicy.MODE_POPUP_CARD,
                            showPeekOption = true,
                            showEarnedOption = true
                        )
                    }
                }
                TAB_FOCUS -> {
                    val cfg = prefs.focusProfilesPolicy()
                    body.addView(sectionTitle(activity.getString(R.string.guard_focus_heading)))
                    addToggle(body, activity.getString(R.string.guard_focus_enable), cfg.enabled, requireGateWhenTurningOff = true) { on ->
                        prefs.saveFocusProfilesPolicy(prefs.focusProfilesPolicy().copy(enabled = on))
                    }
                    val active = GuardSuiteEnforcer.resolveActiveFocus(activity)
                    body.addView(bodyNote(activity.getString(R.string.guard_focus_active_fmt, active?.name ?: activity.getString(R.string.guard_none))))
                    addActionButton(body, activity.getString(R.string.guard_focus_add_profile)) {
                        val input = EditText(activity).apply { hint = activity.getString(R.string.guard_focus_name_hint) }
                        MaterialAlertDialogBuilder(activity)
                            .setTitle(R.string.guard_focus_add_profile)
                            .setView(input)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                val name = input.text.toString().trim().take(40)
                                if (name.isNotEmpty()) {
                                    val c = prefs.focusProfilesPolicy()
                                    val next = c.profiles + GuardSuitePolicy.FocusProfile(
                                        id = "focus_${System.currentTimeMillis()}",
                                        name = name,
                                        strictLock = true
                                    )
                                    prefs.saveFocusProfilesPolicy(c.copy(enabled = true, profiles = next.take(12)))
                                    onChanged()
                                    renderContent()
                                }
                            }.showThemed(prefs)
                    }
                    val nowMs = System.currentTimeMillis()
                    if (cfg.activeQuickProfileId.isNotBlank() && cfg.activeQuickUntilMs > nowMs) {
                        addActionButton(body, activity.getString(R.string.guard_focus_stop_quick_btn)) {
                            onRequireReleaseGate(activity.getString(R.string.guard_focus_stop_quick_btn), {}) {
                                val c = prefs.focusProfilesPolicy()
                                prefs.saveFocusProfilesPolicy(c.copy(activeQuickProfileId = "", activeQuickUntilMs = 0L))
                                onChanged()
                                renderContent()
                            }
                        }
                    }
                    if (cfg.pauseNextSessionUntilMs > nowMs) {
                        addActionButton(body, activity.getString(R.string.guard_focus_resume_sched_btn)) {
                            val c = prefs.focusProfilesPolicy()
                            prefs.saveFocusProfilesPolicy(c.copy(pauseNextSessionUntilMs = 0L))
                            onChanged()
                            renderContent()
                        }
                    }
                    addActionButton(body, activity.getString(R.string.guard_focus_pause_next_btn)) {
                        onRequireReleaseGate(activity.getString(R.string.guard_focus_pause_next_btn), {}) {
                            val c = prefs.focusProfilesPolicy()
                            prefs.saveFocusProfilesPolicy(c.copy(pauseNextSessionUntilMs = System.currentTimeMillis() + 60 * 60_000L))
                            Toast.makeText(activity, R.string.guard_focus_paused_toast, Toast.LENGTH_SHORT).show()
                            onChanged()
                            renderContent()
                        }
                    }
                    cfg.profiles.forEach { p ->
                        body.addView(bodyNote("${p.name} • ${p.allowedPackages.size} apps • Pomodoro ${p.pomodoroWorkMinutes}/${p.pomodoroBreakMinutes}m"))
                        addActionButton(body, activity.getString(R.string.guard_focus_edit_apps_fmt, p.name)) {
                            if (installedApps.isEmpty()) return@addActionButton
                            val labels = installedApps.map { it.label }.toTypedArray()
                            val checkedArr = installedApps.map { it.packageName in p.allowedPackages }.toBooleanArray()
                            MaterialAlertDialogBuilder(activity)
                                .setTitle(activity.getString(R.string.guard_focus_edit_apps_fmt, p.name))
                                .setMultiChoiceItems(labels, checkedArr) { _, which, isChecked ->
                                    checkedArr[which] = isChecked
                                }
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(android.R.string.ok) { _, _ ->
                                    val selected = installedApps
                                        .filterIndexed { idx, _ -> checkedArr[idx] }
                                        .map { it.packageName }
                                    val c = prefs.focusProfilesPolicy()
                                    val nextProfiles = c.profiles.map { prof ->
                                        if (prof.id == p.id) prof.copy(allowedPackages = selected) else prof
                                    }
                                    prefs.saveFocusProfilesPolicy(c.copy(profiles = nextProfiles))
                                    onChanged()
                                    renderContent()
                                }.showThemed(prefs)
                        }
                        addActionButton(body, activity.getString(R.string.guard_focus_quick_25_fmt, p.name)) {
                            val startNow = {
                                val c = prefs.focusProfilesPolicy()
                                prefs.saveFocusProfilesPolicy(
                                    c.copy(
                                        enabled = true,
                                        activeQuickProfileId = p.id,
                                        activeQuickUntilMs = System.currentTimeMillis() + 25 * 60_000L
                                    )
                                )
                                onChanged()
                                renderContent()
                            }
                            if (p.allowedPackages.isEmpty()) {
                                MaterialAlertDialogBuilder(activity)
                                    .setTitle(R.string.guard_focus_empty_title)
                                    .setMessage(R.string.guard_focus_empty_msg)
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .setPositiveButton(R.string.guard_focus_empty_confirm) { _, _ -> startNow() }
                                    .showThemed(prefs)
                            } else {
                                startNow()
                            }
                        }
                        addActionButton(body, activity.getString(R.string.guard_focus_delete_fmt, p.name)) {
                            onRequireReleaseGate(p.name, {}) {
                                val c = prefs.focusProfilesPolicy()
                                val nextProfiles = c.profiles.filterNot { it.id == p.id }
                                val clearQuick = if (c.activeQuickProfileId == p.id) "" else c.activeQuickProfileId
                                val clearUntil = if (c.activeQuickProfileId == p.id) 0L else c.activeQuickUntilMs
                                prefs.saveFocusProfilesPolicy(
                                    c.copy(
                                        profiles = nextProfiles,
                                        activeQuickProfileId = clearQuick,
                                        activeQuickUntilMs = clearUntil
                                    )
                                )
                                onChanged()
                                renderContent()
                            }
                        }
                    }
                }
                TAB_SHIELD -> {
                    val sh = prefs.shieldSuitePolicy()
                    body.addView(sectionTitle(activity.getString(R.string.guard_shield_browser_heading)))
                    addToggle(body, activity.getString(R.string.guard_safe_search), sh.safeSearchEnabled, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(safeSearchEnabled = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_yt_restricted), sh.youtubeRestrictedMode, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(youtubeRestrictedMode = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_private_tabs), sh.blockPrivateTabs, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(blockPrivateTabs = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_scan_title_url), sh.scanBrowserTitleAndUrl, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(scanBrowserTitleAndUrl = it))
                    }
                    body.addView(sectionTitle(activity.getString(R.string.guard_packs_heading)))
                    addToggle(body, activity.getString(R.string.guard_pack_adult), sh.packAdult, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(packAdult = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_pack_gambling), sh.packGambling, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(packGambling = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_pack_social), sh.packSocialVideo) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(packSocialVideo = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_pack_other), sh.packGamingShoppingNewsDating) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(packGamingShoppingNewsDating = it))
                    }
                    body.addView(sectionTitle(activity.getString(R.string.guard_notifs_heading)))
                    addToggle(body, activity.getString(R.string.guard_mute_focus_notifs), sh.muteBlockedDuringFocus) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(muteBlockedDuringFocus = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_digest_enable), sh.digestEnabled) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(digestEnabled = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_hide_badges), sh.hideHomeBadges) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(hideHomeBadges = it))
                    }
                    body.addView(sectionTitle(activity.getString(R.string.guard_strict_heading)))
                    addToggle(body, activity.getString(R.string.guard_block_split), sh.blockSplitAndFloating, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(blockSplitAndFloating = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_lock_settings), sh.lockGuardSettingsPages, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(lockGuardSettingsPages = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_quarantine_new), sh.quarantineNewInstalls) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(quarantineNewInstalls = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_block_sideload_dev), sh.blockSideloadAndDevDuringFocus, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(blockSideloadAndDevDuringFocus = it))
                    }
                    val quarantined = prefs.guardSuiteRuntime().quarantinedPackages
                    if (quarantined.isNotEmpty()) {
                        body.addView(sectionTitle(activity.getString(R.string.guard_quarantine_queue_heading)))
                        quarantined.forEach { pkg ->
                            addActionButton(body, activity.getString(R.string.guard_approve_app_fmt, pkg)) {
                                GuardSuiteEnforcer.approveQuarantinedPackage(activity, pkg)
                                onChanged()
                                renderContent()
                            }
                        }
                    }
                }
                TAB_PARTNER -> {
                    val sh = prefs.shieldSuitePolicy()
                    val rt = GuardSuiteEnforcer.rolloverRuntime(prefs)
                    body.addView(sectionTitle(activity.getString(R.string.guard_partner_heading)))
                    addToggle(body, activity.getString(R.string.guard_partner_enable), sh.partnerEnabled) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(partnerEnabled = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_partner_tamper), sh.instantTamperAlerts) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(instantTamperAlerts = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_partner_code_gate), sh.requireCodeToWeaken, requireGateWhenTurningOff = true) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(requireCodeToWeaken = it))
                    }
                    addActionButton(body, activity.getString(R.string.guard_partner_set_email)) {
                        val input = EditText(activity).apply {
                            inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                            setText(prefs.shieldSuitePolicy().partnerEmail)
                        }
                        MaterialAlertDialogBuilder(activity)
                            .setTitle(R.string.guard_partner_set_email)
                            .setView(input)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(partnerEmail = input.text.toString().trim().take(160)))
                                onChanged()
                            }.showThemed(prefs)
                    }
                    addActionButton(body, activity.getString(R.string.guard_partner_copy_report)) {
                        val report = GuardSuiteEnforcer.formatPartnerReport(activity)
                        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Ironclax Report", report))
                        Toast.makeText(activity, R.string.guard_report_copied, Toast.LENGTH_SHORT).show()
                        val email = prefs.shieldSuitePolicy().partnerEmail
                        if (email.isNotBlank()) {
                            runCatching {
                                val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
                                    putExtra(Intent.EXTRA_SUBJECT, "Ironclax OS Accountability Report")
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                activity.startActivity(mail)
                            }
                        }
                    }
                    body.addView(sectionTitle(activity.getString(R.string.guard_breaks_heading)))
                    addToggle(body, activity.getString(R.string.guard_peek_enable), sh.peekPassEnabled) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(peekPassEnabled = it))
                    }
                    addToggle(body, activity.getString(R.string.guard_earn_enable), sh.earnTimeEnabled) {
                        prefs.saveShieldSuitePolicy(prefs.shieldSuitePolicy().copy(earnTimeEnabled = it))
                    }
                    body.addView(bodyNote(activity.getString(R.string.guard_earned_balance_fmt, rt.earnedMinutesBalance)))
                    body.addView(bodyNote(activity.getString(R.string.guard_peek_used_fmt, rt.peekPassesUsedToday, sh.peekPassPerDay)))
                    if (rt.mutedDigest.isNotEmpty()) {
                        body.addView(sectionTitle(activity.getString(R.string.guard_digest_heading)))
                        body.addView(bodyNote(activity.getString(R.string.guard_digest_count_fmt, rt.mutedDigest.size)))
                        addActionButton(body, activity.getString(R.string.guard_digest_clear)) {
                            GuardSuiteEnforcer.clearMutedDigest(activity)
                            renderContent()
                        }
                    }
                    if (!policy.isDeviceOwner) {
                        body.addView(bodyNote(activity.getString(R.string.guard_device_owner_note)))
                    }
                }
            }
            if (appearanceReady) {
                AppearanceController.applyViewTree(body, prefs)
            }
        }

        renderTabs()
        renderContent()
        dialog.setContentView(root)
        SheetWindowHelper.configure(
            dialog = dialog,
            prefs = prefs,
            scrollBody = contentScroll,
            headerView = header,
            footerView = footer,
            onBeforeShow = {
                appearanceReady = true
            },
            onBodyMaxHeightChanged = { maxH ->
                val lp = contentScroll.layoutParams
                if (lp != null && lp.height != maxH) {
                    lp.height = maxH
                    contentScroll.layoutParams = lp
                }
            }
        )
        dialog.show()
    }

    private fun MaterialAlertDialogBuilder.showThemed(prefs: KioskPreferences): AlertDialog {
        val dlg = create()
        dlg.setOnShowListener { AppearanceController.applyToDialog(dlg, prefs) }
        dlg.show()
        return dlg
    }
}
