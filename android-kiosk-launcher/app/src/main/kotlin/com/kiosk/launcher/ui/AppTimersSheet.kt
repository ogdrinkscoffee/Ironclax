package com.kiosk.launcher.ui

import android.content.Intent
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.AppTimerEnforcer
import com.kiosk.launcher.usage.DailyUsageTracker
import java.util.UUID

/**
 * Adaptive bottom sheet for configuring Allowed App Timers, Shared App Group Budgets,
 * Custom Daily Reset Hour, and Integrity Guardrails (Usage Access, Accessibility Guard,
 * Clock Tamper recovery, and Release Friction gating).
 */
object AppTimersSheet {

    fun show(
        activity: AppCompatActivity,
        prefs: KioskPreferences,
        policy: DevicePolicyHelper,
        installedApps: List<AppEntry>,
        onRequireReleaseGate: (label: String, onRevertUi: () -> Unit, onAllowed: () -> Unit) -> Unit,
        onChanged: () -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(10))
        }
        val handle = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
            setBackgroundColor(ContextCompat.getColor(activity, R.color.divider_rim))
        }
        val title = TextView(activity).apply {
            setText(R.string.app_timers_sheet_title)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val subtitle = TextView(activity).apply {
            setText(R.string.app_timers_sheet_subtitle)
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
            textSize = 13f
            setPadding(0, dp(4), 0, 0)
        }
        header.addView(handle)
        header.addView(title)
        header.addView(subtitle)

        val scroll = NestedScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            clipToPadding = false
            isFillViewport = false
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(16))
        }
        scroll.addView(body)

        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(20), dp(10), dp(20), dp(14))
            gravity = Gravity.END
        }
        val closeButton = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setText(R.string.app_timers_close)
            minHeight = dp(48)
            setOnClickListener { dialog.dismiss() }
        }
        footer.addView(closeButton)

        root.addView(header)
        root.addView(scroll)
        root.addView(footer)
        dialog.setContentView(root)

        val frictionActive = prefs.releaseMode != KioskPreferences.RELEASE_MODE_COOLDOWN ||
            prefs.coolOffDelayMinutes > 0 ||
            prefs.releaseMode == KioskPreferences.RELEASE_MODE_IRONCLAD ||
            prefs.releaseMode == KioskPreferences.RELEASE_MODE_PARTNER_COSIGN ||
            prefs.releaseMode == KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI

        lateinit var renderContent: () -> Unit

        fun commitPolicyChange(
            nextConfig: AppTimerPolicy.PolicyConfig,
            label: String,
            onRevertUi: () -> Unit = {}
        ) {
            val prevConfig = prefs.appTimerPolicy()
            val transition = AppTimerPolicy.decideEditTransition(
                prev = prevConfig,
                next = nextConfig,
                kioskActive = prefs.isKioskActiveNow() && policy.isDeviceOwner,
                frictionActive = frictionActive
            )
            val applySave: () -> Unit = {
                prefs.saveAppTimerPolicy(nextConfig)
                AppTimerEnforcer.reconcileAndEnforce(activity, "policy_updated")
                onChanged()
                renderContent()
            }
            if (transition.requiresReleaseGate) {
                onRequireReleaseGate(label, onRevertUi, applySave)
            } else {
                applySave()
            }
        }

        renderContent = {
            body.removeAllViews()
            val config = prefs.appTimerPolicy()
            val nowMs = System.currentTimeMillis()
            val runtime = AppTimerPolicy.rolloverIfNeeded(prefs.appTimerRuntime(nowMs), nowMs, config.resetHour)
            val exempt = AppTimerEnforcer.exemptPackages(activity, policy)
            val usageGranted = DailyUsageTracker.isUsageStatsGranted(activity)
            val a11yGranted = AppTimerEnforcer.isAccessibilityGuardEnabled(activity)

            val healthCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(activity, R.drawable.bg_tonal_card)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            healthCard.addView(sectionHeading(activity, activity.getString(R.string.app_timers_integrity_heading)))
            healthCard.addView(
                statusRow(
                    activity,
                    activity.getString(R.string.app_timers_health_owner),
                    if (policy.isDeviceOwner) activity.getString(R.string.app_timers_state_ready)
                    else activity.getString(R.string.app_timers_state_preview),
                    ok = policy.isDeviceOwner
                )
            )
            healthCard.addView(
                statusRow(
                    activity,
                    activity.getString(R.string.app_timers_health_usage),
                    if (usageGranted) activity.getString(R.string.app_timers_state_granted)
                    else activity.getString(R.string.app_timers_state_missing),
                    ok = usageGranted,
                    actionLabel = if (!usageGranted) activity.getString(R.string.app_timers_fix_btn) else null,
                    onAction = {
                        runCatching { activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    }
                )
            )
            healthCard.addView(
                statusRow(
                    activity,
                    activity.getString(R.string.app_timers_health_a11y),
                    if (a11yGranted) activity.getString(R.string.app_timers_state_enabled)
                    else activity.getString(R.string.app_timers_state_missing),
                    ok = a11yGranted,
                    actionLabel = if (!a11yGranted) activity.getString(R.string.app_timers_fix_btn) else null,
                    onAction = {
                        runCatching { activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }
                )
            )
            healthCard.addView(
                statusRow(
                    activity,
                    activity.getString(R.string.app_timers_health_clock),
                    if (!runtime.clockTamperActive) activity.getString(R.string.app_timers_state_ok)
                    else activity.getString(R.string.app_timers_state_tamper),
                    ok = !runtime.clockTamperActive,
                    actionLabel = if (runtime.clockTamperActive) activity.getString(R.string.app_timers_clear_tamper_btn) else null,
                    onAction = {
                        onRequireReleaseGate(
                            activity.getString(R.string.app_timers_clear_tamper_btn),
                            {}
                        ) {
                            AppTimerEnforcer.clearClockTamperLock(activity)
                            renderContent()
                        }
                    }
                )
            )
            healthCard.addView(
                statusRow(
                    activity,
                    activity.getString(R.string.app_timers_health_warnings_fmt, prefs.tamperWarningsCount),
                    activity.getString(R.string.app_timers_emergency_exempt_note),
                    ok = prefs.tamperWarningsCount == 0
                )
            )
            body.addView(healthCard)

            val resetRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val resetTextCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            resetTextCol.addView(TextView(activity).apply {
                setText(R.string.app_timers_reset_hour_title)
                setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                textSize = 14f
            })
            resetTextCol.addView(TextView(activity).apply {
                text = activity.getString(R.string.app_timers_reset_hour_value_fmt, AppTimerPolicy.formatResetHour(config.resetHour))
                setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                textSize = 12f
            })
            val resetPickBtn = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.app_timers_change_btn)
                minHeight = dp(48)
                setOnClickListener {
                    promptResetHour(activity, prefs, config.resetHour) { picked ->
                        commitPolicyChange(
                            config.copy(resetHour = picked),
                            activity.getString(R.string.app_timers_reset_hour_title)
                        )
                    }
                }
            }
            resetRow.addView(resetTextCol)
            resetRow.addView(resetPickBtn)
            body.addView(resetRow)

            body.addView(
                toggleRow(
                    activity,
                    activity.getString(R.string.app_timers_guard_usage),
                    config.integrity.failClosedWithoutUsageStats
                ) { checked, revert ->
                    commitPolicyChange(
                        config.copy(integrity = config.integrity.copy(failClosedWithoutUsageStats = checked)),
                        activity.getString(R.string.app_timers_guard_usage),
                        onRevertUi = revert
                    )
                }
            )
            body.addView(
                toggleRow(
                    activity,
                    activity.getString(R.string.app_timers_guard_a11y),
                    config.integrity.failClosedWithoutAccessibility
                ) { checked, revert ->
                    commitPolicyChange(
                        config.copy(integrity = config.integrity.copy(failClosedWithoutAccessibility = checked)),
                        activity.getString(R.string.app_timers_guard_a11y),
                        onRevertUi = revert
                    )
                }
            )
            body.addView(
                toggleRow(
                    activity,
                    activity.getString(R.string.app_timers_guard_friction),
                    config.integrity.enforceReleaseFriction
                ) { checked, revert ->
                    commitPolicyChange(
                        config.copy(integrity = config.integrity.copy(enforceReleaseFriction = checked)),
                        activity.getString(R.string.app_timers_guard_friction),
                        onRevertUi = revert
                    )
                }
            )
            body.addView(
                toggleRow(
                    activity,
                    activity.getString(R.string.app_timers_guard_resuspend),
                    config.integrity.resuspendOnUpdateAndBoot
                ) { checked, revert ->
                    commitPolicyChange(
                        config.copy(integrity = config.integrity.copy(resuspendOnUpdateAndBoot = checked)),
                        activity.getString(R.string.app_timers_guard_resuspend),
                        onRevertUi = revert
                    )
                }
            )

            body.addView(spacer(activity, 14))
            val groupHeaderRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            groupHeaderRow.addView(
                sectionHeading(activity, activity.getString(R.string.app_timers_groups_heading)).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            val eligibleApps = installedApps
                .filter { it.packageName !in exempt && (prefs.allowAllApps || prefs.isAllowed(it.packageName)) }
                .sortedBy { it.label.lowercase() }

            val addGroupBtn = MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                setText(R.string.app_timers_add_group_btn)
                minHeight = dp(48)
                setOnClickListener {
                    promptGroupEditor(activity, prefs, null, eligibleApps, onSave = { nextGroup ->
                        val nextGroups = config.groups.toMutableList()
                        nextGroups.add(nextGroup)
                        commitPolicyChange(
                            config.copy(groups = nextGroups),
                            activity.getString(R.string.app_timers_add_group_btn)
                        )
                    })
                }
            }
            groupHeaderRow.addView(addGroupBtn)
            body.addView(groupHeaderRow)

            if (config.groups.isEmpty()) {
                body.addView(TextView(activity).apply {
                    setText(R.string.app_timers_groups_empty)
                    setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                    textSize = 12.5f
                    setPadding(0, dp(4), 0, dp(10))
                })
            } else {
                for (group in config.groups) {
                    val usedSec = group.packages.sumOf { (runtime.dailyUsageSeconds[it] ?: 0).coerceAtLeast(0) }
                    val limitMins = AppTimerPolicy.effectiveGroupDailyLimitMinutes(group, nowMs, config.resetHour)
                    val row = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(52)
                        setPadding(0, dp(8), 0, dp(8))
                        background = ContextCompat.getDrawable(activity, R.drawable.bg_tonal_card)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(8) }
                    }
                    val info = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, dp(8), 0)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    info.addView(TextView(activity).apply {
                        text = group.name
                        setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                        textSize = 14f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    })
                    info.addView(TextView(activity).apply {
                        text = activity.getString(
                            R.string.app_timers_group_row_summary_fmt,
                            group.packages.size,
                            AppTimerPolicy.formatRemainingCompact(usedSec),
                            limitMins
                        )
                        setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                        textSize = 12f
                    })
                    val editBtn = MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                        setText(R.string.app_timers_edit_btn)
                        minHeight = dp(48)
                        setOnClickListener {
                            promptGroupEditor(
                                activity = activity,
                                prefs = prefs,
                                existing = group,
                                eligibleApps = eligibleApps,
                                onSave = { updated ->
                                    val nextGroups = config.groups.map { if (it.id == group.id) updated else it }
                                    commitPolicyChange(config.copy(groups = nextGroups), updated.name)
                                },
                                onDelete = {
                                    val nextGroups = config.groups.filterNot { it.id == group.id }
                                    commitPolicyChange(
                                        config.copy(groups = nextGroups),
                                        activity.getString(R.string.app_timers_delete_group_fmt, group.name)
                                    )
                                }
                            )
                        }
                    }
                    row.addView(info)
                    row.addView(editBtn)
                    body.addView(row)
                }
            }

            body.addView(spacer(activity, 12))
            body.addView(sectionHeading(activity, activity.getString(R.string.app_timers_apps_heading)))
            if (eligibleApps.isEmpty()) {
                body.addView(TextView(activity).apply {
                    setText(R.string.app_timers_apps_empty)
                    setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                    textSize = 13f
                    setPadding(0, dp(6), 0, dp(12))
                })
            } else {
                for (app in eligibleApps) {
                    val rule = config.rules[app.packageName]
                    val eval = AppTimerPolicy.evaluate(
                        config = config,
                        runtime = runtime,
                        packageName = app.packageName,
                        nowMs = nowMs,
                        exemptPackages = exempt,
                        usageStatsGranted = usageGranted,
                        accessibilityEnabled = a11yGranted
                    )
                    val row = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(52)
                        setPadding(0, dp(8), 0, dp(8))
                        isClickable = true
                        isFocusable = true
                        val typedValue = android.util.TypedValue()
                        activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true)
                        setBackgroundResource(typedValue.resourceId)
                        setOnClickListener {
                            promptRuleEditor(
                                activity = activity,
                                prefs = prefs,
                                app = app,
                                existing = rule,
                                onSave = { nextRule ->
                                    val nextRules = config.rules.toMutableMap()
                                    if (nextRule == null || !nextRule.hasActiveConstraint()) {
                                        nextRules.remove(app.packageName)
                                    } else {
                                        nextRules[app.packageName] = nextRule
                                    }
                                    commitPolicyChange(config.copy(rules = nextRules), app.label)
                                }
                            )
                        }
                    }
                    val textCol = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    textCol.addView(TextView(activity).apply {
                        text = app.label
                        setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                        textSize = 14.5f
                    })
                    val statusLine = when {
                        rule == null || !rule.hasActiveConstraint() -> activity.getString(R.string.app_timers_no_limit)
                        eval.blocked -> activity.getString(R.string.app_timers_blocked_status_fmt, eval.reason.replace('_', ' '))
                        else -> activity.getString(
                            R.string.app_timers_rule_status_fmt,
                            rule.weekdayLimitMinutes,
                            rule.weekendLimitMinutes,
                            AppTimerPolicy.formatRemainingCompact(eval.remainingSeconds)
                        )
                    }
                    textCol.addView(TextView(activity).apply {
                        text = statusLine
                        setTextColor(
                            ContextCompat.getColor(
                                activity,
                                if (eval.blocked) R.color.danger else R.color.text_secondary
                            )
                        )
                        textSize = 12f
                    })
                    val actionBadge = TextView(activity).apply {
                        text = if (rule != null && rule.hasActiveConstraint()) {
                            activity.getString(R.string.app_timers_edit_btn)
                        } else {
                            activity.getString(R.string.app_timers_set_btn)
                        }
                        setTextColor(ContextCompat.getColor(activity, R.color.accent))
                        textSize = 13f
                        setPadding(dp(12), dp(6), dp(4), dp(6))
                    }
                    row.addView(textCol)
                    row.addView(actionBadge)
                    body.addView(row)
                }
            }
        }

        SheetWindowHelper.configure(
            dialog = dialog,
            prefs = prefs,
            scrollBody = scroll,
            headerView = header,
            footerView = footer,
            onBeforeShow = { renderContent() },
            onBodyMaxHeightChanged = { maxH ->
                val lp = scroll.layoutParams
                if (lp != null && lp.height != maxH) {
                    lp.height = maxH
                    scroll.layoutParams = lp
                }
            }
        )
        dialog.show()
    }

    private fun promptResetHour(activity: AppCompatActivity, prefs: KioskPreferences, currentHour: Int, onPicked: (Int) -> Unit) {
        val labels = (0..23).map { AppTimerPolicy.formatResetHour(it) }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.app_timers_reset_hour_title)
            .setSingleChoiceItems(labels, currentHour.coerceIn(0, 23)) { dlg, which ->
                dlg.dismiss()
                onPicked(which)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .showThemed(prefs)
    }

    private fun promptRuleEditor(
        activity: AppCompatActivity,
        prefs: KioskPreferences,
        app: AppEntry,
        existing: AppTimerPolicy.Rule?,
        onSave: (AppTimerPolicy.Rule?) -> Unit
    ) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val weekdayInput = numberField(container, activity, activity.getString(R.string.app_timers_weekday_limit_hint), existing?.weekdayLimitMinutes ?: 30)
        val weekendInput = numberField(container, activity, activity.getString(R.string.app_timers_weekend_limit_hint), existing?.weekendLimitMinutes ?: 60)
        val sessionInput = numberField(container, activity, activity.getString(R.string.app_timers_session_cap_hint), existing?.sessionCapMinutes ?: 0)
        val breakInput = numberField(container, activity, activity.getString(R.string.app_timers_break_cooldown_hint), existing?.breakCooldownMinutes ?: 10)
        val warn5 = SwitchMaterial(activity).apply {
            setText(R.string.app_timers_warn_5m)
            isChecked = existing?.warnAt5Min ?: true
            minHeight = dp(48)
        }
        val warn1 = SwitchMaterial(activity).apply {
            setText(R.string.app_timers_warn_1m)
            isChecked = existing?.warnAt1Min ?: true
            minHeight = dp(48)
        }
        container.addView(warn5)
        container.addView(warn1)

        val scroll = NestedScrollView(activity).apply { addView(container) }
        MaterialAlertDialogBuilder(activity)
            .setTitle(app.label)
            .setView(scroll)
            .setPositiveButton(R.string.app_timers_save_btn) { _, _ ->
                val rule = AppTimerPolicy.Rule(
                    enabled = true,
                    weekdayLimitMinutes = (weekdayInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_DAILY_MINUTES),
                    weekendLimitMinutes = (weekendInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_DAILY_MINUTES),
                    sessionCapMinutes = (sessionInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_SESSION_CAP_MINUTES),
                    breakCooldownMinutes = (breakInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_BREAK_COOLDOWN_MINUTES),
                    warnAt5Min = warn5.isChecked,
                    warnAt1Min = warn1.isChecked
                )
                onSave(if (rule.hasActiveConstraint()) rule else null)
            }
            .setNeutralButton(R.string.app_timers_clear_btn) { _, _ -> onSave(null) }
            .setNegativeButton(android.R.string.cancel, null)
            .showThemed(prefs)
    }

    private fun promptGroupEditor(
        activity: AppCompatActivity,
        prefs: KioskPreferences,
        existing: AppTimerPolicy.Group?,
        eligibleApps: List<AppEntry>,
        onSave: (AppTimerPolicy.Group) -> Unit,
        onDelete: (() -> Unit)? = null
    ) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val nameLayout = TextInputLayout(activity).apply {
            hint = activity.getString(R.string.app_timers_group_name_hint)
        }
        val nameInput = TextInputEditText(activity).apply {
            setText(existing?.name.orEmpty())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        nameLayout.addView(nameInput)
        container.addView(nameLayout)

        val weekdayInput = numberField(container, activity, activity.getString(R.string.app_timers_weekday_limit_hint), existing?.weekdayLimitMinutes ?: 60)
        val weekendInput = numberField(container, activity, activity.getString(R.string.app_timers_weekend_limit_hint), existing?.weekendLimitMinutes ?: 90)
        val sessionInput = numberField(container, activity, activity.getString(R.string.app_timers_session_cap_hint), existing?.sessionCapMinutes ?: 0)
        val breakInput = numberField(container, activity, activity.getString(R.string.app_timers_break_cooldown_hint), existing?.breakCooldownMinutes ?: 10)

        val selectedPkgs = (existing?.packages.orEmpty()).toMutableSet()
        container.addView(sectionHeading(activity, activity.getString(R.string.app_timers_group_apps_label)))
        for (app in eligibleApps) {
            val cb = com.google.android.material.checkbox.MaterialCheckBox(activity).apply {
                text = app.label
                isChecked = app.packageName in selectedPkgs
                minHeight = dp(48)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedPkgs.add(app.packageName) else selectedPkgs.remove(app.packageName)
                }
            }
            container.addView(cb)
        }

        val scroll = NestedScrollView(activity).apply { addView(container) }
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(if (existing == null) R.string.app_timers_add_group_btn else R.string.app_timers_edit_group_title)
            .setView(scroll)
            .setPositiveButton(R.string.app_timers_save_btn) { _, _ ->
                val cleanName = nameInput.text?.toString()?.trim().orEmpty().take(40)
                if (cleanName.isEmpty() || selectedPkgs.size < 2) {
                    Toast.makeText(activity, R.string.app_timers_group_validation_error, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                onSave(
                    AppTimerPolicy.Group(
                        id = existing?.id ?: ("grp_" + UUID.randomUUID().toString().replace("-", "").take(10)),
                        name = cleanName,
                        packages = selectedPkgs.toList(),
                        weekdayLimitMinutes = (weekdayInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_DAILY_MINUTES),
                        weekendLimitMinutes = (weekendInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_DAILY_MINUTES),
                        sessionCapMinutes = (sessionInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_SESSION_CAP_MINUTES),
                        breakCooldownMinutes = (breakInput.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, AppTimerPolicy.MAX_BREAK_COOLDOWN_MINUTES)
                    )
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
        if (onDelete != null) {
            builder.setNeutralButton(R.string.app_timers_delete_btn) { _, _ -> onDelete() }
        }
        builder.showThemed(prefs)
    }

    private fun MaterialAlertDialogBuilder.showThemed(prefs: KioskPreferences): AlertDialog {
        val dlg = create()
        dlg.setOnShowListener { AppearanceController.applyToDialog(dlg, prefs) }
        dlg.show()
        return dlg
    }

    private fun numberField(
        parent: LinearLayout,
        activity: AppCompatActivity,
        hintText: String,
        value: Int
    ): TextInputEditText {
        val layout = TextInputLayout(activity).apply {
            hint = hintText
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * activity.resources.displayMetrics.density).toInt() }
        }
        val input = TextInputEditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(value.toString())
        }
        layout.addView(input)
        parent.addView(layout)
        return input
    }

    private fun sectionHeading(activity: AppCompatActivity, textValue: String): TextView =
        TextView(activity).apply {
            text = textValue
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, (6 * activity.resources.displayMetrics.density).toInt())
        }

    private fun statusRow(
        activity: AppCompatActivity,
        label: String,
        value: String,
        ok: Boolean,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ): View {
        val d = activity.resources.displayMetrics.density
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (4 * d).toInt(), 0, (4 * d).toInt())
        }
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(activity).apply {
            text = label
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            textSize = 13f
        })
        col.addView(TextView(activity).apply {
            text = value
            setTextColor(ContextCompat.getColor(activity, if (ok) R.color.success else R.color.danger))
            textSize = 12f
        })
        row.addView(col)
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            row.addView(
                MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    text = actionLabel
                    minHeight = (48 * d).toInt()
                    setOnClickListener { onAction() }
                }
            )
        }
        return row
    }

    private fun toggleRow(
        activity: AppCompatActivity,
        label: String,
        checked: Boolean,
        onToggle: (Boolean, () -> Unit) -> Unit
    ): View {
        val d = activity.resources.displayMetrics.density
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = (48 * d).toInt()
        }
        val tv = TextView(activity).apply {
            text = label
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            textSize = 13.5f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sw = SwitchMaterial(activity).apply {
            isChecked = checked
        }
        var ignoring = false
        sw.setOnCheckedChangeListener { _, isChecked ->
            if (ignoring) return@setOnCheckedChangeListener
            onToggle(isChecked) {
                ignoring = true
                sw.isChecked = !isChecked
                ignoring = false
            }
        }
        row.addView(tv)
        row.addView(sw)
        return row
    }

    private fun spacer(activity: AppCompatActivity, dpHeight: Int): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (dpHeight * activity.resources.displayMetrics.density).toInt()
        )
    }
}
