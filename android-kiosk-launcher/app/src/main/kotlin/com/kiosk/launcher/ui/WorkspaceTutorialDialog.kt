package com.kiosk.launcher.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences

/**
 * Upgraded one-time, 5-step interactive Workspace Tutorial dialog for the Android launcher.
 * Features segmented progress bars, interactive step previews (mindful pause countdown,
 * habit checklist, shield toggles, one-tap ADB copy, and destination picker), reduced-motion
 * aware transitions, >=48dp touch targets, 200% font scaling support, and full RTL parity.
 */
object WorkspaceTutorialDialog {

    private const val DEVICE_OWNER_CMD =
        "dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver"

    private data class StepSpec(
        val chapterRes: Int,
        val titleRes: Int,
        val bodyRes: Int,
        val highlightsRes: Int
    )

    private val steps = listOf(
        StepSpec(
            R.string.tutorial_ch1,
            R.string.tutorial_step1_title,
            R.string.tutorial_step1_body,
            R.string.tutorial_step1_highlights
        ),
        StepSpec(
            R.string.tutorial_ch2,
            R.string.tutorial_step2_title,
            R.string.tutorial_step2_body,
            R.string.tutorial_step2_highlights
        ),
        StepSpec(
            R.string.tutorial_ch3,
            R.string.tutorial_step3_title,
            R.string.tutorial_step3_body,
            R.string.tutorial_step3_highlights
        ),
        StepSpec(
            R.string.tutorial_ch4,
            R.string.tutorial_step4_title,
            R.string.tutorial_step4_body,
            R.string.tutorial_step4_highlights
        ),
        StepSpec(
            R.string.tutorial_ch5,
            R.string.tutorial_step5_title,
            R.string.tutorial_step5_body,
            R.string.tutorial_step5_highlights
        )
    )

    fun show(
        activity: Activity,
        prefs: KioskPreferences,
        onNavigate: (WorkspaceTutorialPolicy.Destination) -> Unit = {},
        onDismissed: () -> Unit = {}
    ): AlertDialog {
        val nightMode = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isDark = nightMode == Configuration.UI_MODE_NIGHT_YES
        val bgCard = when {
            isDark && prefs.amoledEnabled -> Color.parseColor("#000000")
            isDark -> Color.parseColor("#0C121B")
            else -> Color.parseColor("#FFFFFF")
        }
        val bgStage = when {
            isDark && prefs.amoledEnabled -> Color.parseColor("#11161D")
            isDark -> Color.parseColor("#131B27")
            else -> Color.parseColor("#F1F5F9")
        }
        val borderColor = if (isDark) Color.parseColor("#243041") else Color.parseColor("#CBD5E1")
        val textPrimary = if (isDark) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textSecondary = if (isDark) Color.parseColor("#CBD5E1") else Color.parseColor("#475569")
        val accent = if (isDark) Color.parseColor("#38BDF8") else Color.parseColor("#0284C7")
        val accentSoft = if (isDark) Color.parseColor("#123047") else Color.parseColor("#E0F2FE")
        val accentTextOn = if (isDark) Color.parseColor("#082F49") else Color.parseColor("#FFFFFF")
        val trackColor = if (isDark) Color.parseColor("#1E293B") else Color.parseColor("#E2E8F0")

        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()
        fun roundedBg(fill: Int, stroke: Int = 0, radiusDp: Int = 14): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(radiusDp).toFloat()
                setColor(fill)
                if (stroke != 0) setStroke(dp(1), stroke)
            }

        var stepIndex = 0
        var dismissedNotified = false
        var selectedDestination = WorkspaceTutorialPolicy.Destination.HOME
        val checkedHabits = mutableSetOf(0)
        val activeShields = mutableSetOf(0, 1)
        val mainHandler = Handler(Looper.getMainLooper())
        var pauseRemaining = 0
        var pauseRunnable: Runnable? = null

        fun cancelPauseTimer() {
            pauseRunnable?.let { mainHandler.removeCallbacks(it) }
            pauseRunnable = null
            pauseRemaining = 0
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(bgCard, borderColor, 22)
            setPadding(dp(20), dp(18), dp(20), dp(16))
        }

        // Top segmented progress bar
        val progressStrip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(4)
            )
        }
        val segmentViews = List(steps.size) { i ->
            View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (i < steps.lastIndex) marginEnd = dp(6)
                }
                background = roundedBg(trackColor, 0, 4)
            }.also { progressStrip.addView(it) }
        }
        root.addView(progressStrip)

        // Header row: chapter label + Skip action
        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val chapterText = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setTextColor(accent)
        }
        val skipBtn = TextView(activity).apply {
            text = activity.getString(R.string.tutorial_btn_skip)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPaddingRelative(dp(12), 0, dp(4), 0)
        }
        headerRow.addView(chapterText)
        headerRow.addView(skipBtn)
        root.addView(headerRow)

        // Scrollable body
        val contentCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val titleText = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textPrimary)
            setPadding(0, dp(4), 0, 0)
        }
        val bodyText = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(0f, 1.3f)
            setTextColor(textSecondary)
            setPadding(0, dp(8), 0, 0)
        }
        val interactiveStage = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(bgStage, borderColor, 16)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        val highlightsText = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setLineSpacing(0f, 1.4f)
            setTextColor(textSecondary)
            setPadding(0, dp(14), 0, dp(6))
        }
        contentCol.addView(titleText)
        contentCol.addView(bodyText)
        contentCol.addView(interactiveStage)
        contentCol.addView(highlightsText)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isVerticalScrollBarEnabled = true
            addView(contentCol)
        }
        root.addView(scroll)

        // Bottom actions row
        val footerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        val backBtn = Button(activity).apply {
            text = activity.getString(R.string.tutorial_btn_back)
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(textPrimary)
            backgroundTintList = null
            background = roundedBg(bgStage, borderColor, 12)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10) }
        }
        val nextBtn = Button(activity).apply {
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(accentTextOn)
            backgroundTintList = null
            background = roundedBg(accent, 0, 12)
            setPadding(dp(20), dp(8), dp(20), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }
        footerRow.addView(backBtn)
        footerRow.addView(nextBtn)
        root.addView(footerRow)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(root)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setCanceledOnTouchOutside(false)

        val finishOnce = { action: WorkspaceTutorialPolicy.ExitAction, navigate: Boolean ->
            cancelPauseTimer()
            if (WorkspaceTutorialPolicy.shouldMarkCompleted(action)) {
                prefs.workspaceTutorialSeen = true
            }
            if (!dismissedNotified) {
                dismissedNotified = true
                if (navigate) onNavigate(selectedDestination)
                onDismissed()
            }
        }

        fun makeInteractiveRow(
            label: String,
            statusLabel: String,
            active: Boolean,
            onClick: () -> Unit
        ): LinearLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundedBg(
                fill = if (active) accentSoft else bgCard,
                stroke = if (active) accent else borderColor,
                radiusDp = 12
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            addView(
                TextView(activity).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(textPrimary)
                    setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            addView(
                TextView(activity).apply {
                    text = statusLabel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.MONOSPACE
                    setTextColor(if (active) accent else textSecondary)
                    setPaddingRelative(dp(8), 0, 0, 0)
                }
            )
            setOnClickListener { onClick() }
        }

        fun buildStage(safeStep: Int) {
            cancelPauseTimer()
            interactiveStage.removeAllViews()
            when (safeStep) {
                0 -> {
                    val caption = TextView(activity).apply {
                        text = activity.getString(R.string.tutorial_pause_preview_hint)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTextColor(textSecondary)
                    }
                    val pauseBtn = Button(activity).apply {
                        text = activity.getString(R.string.tutorial_pause_preview_btn)
                        isAllCaps = false
                        minHeight = dp(48)
                        setTextColor(textPrimary)
                        backgroundTintList = null
                        background = roundedBg(bgCard, borderColor, 12)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(10) }
                    }
                    pauseBtn.setOnClickListener {
                        cancelPauseTimer()
                        pauseRemaining = 3
                        fun tick() {
                            if (!dialog.isShowing) return
                            if (pauseRemaining > 0) {
                                pauseBtn.text = activity.getString(
                                    R.string.tutorial_pause_countdown_fmt,
                                    pauseRemaining
                                )
                                pauseRemaining -= 1
                                pauseRunnable = Runnable { tick() }.also {
                                    mainHandler.postDelayed(it, 900L)
                                }
                            } else {
                                pauseBtn.text = activity.getString(R.string.tutorial_pause_ready)
                                pauseRunnable = null
                            }
                        }
                        tick()
                    }
                    interactiveStage.addView(caption)
                    interactiveStage.addView(pauseBtn)
                }
                1 -> {
                    val habitLabels = listOf(
                        activity.getString(R.string.tutorial_sample_habit_1),
                        activity.getString(R.string.tutorial_sample_habit_2),
                        activity.getString(R.string.tutorial_sample_habit_3)
                    )
                    val summary = TextView(activity).apply {
                        text = activity.getString(
                            R.string.tutorial_sample_count_fmt,
                            checkedHabits.size,
                            habitLabels.size
                        )
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        typeface = Typeface.MONOSPACE
                        setTextColor(accent)
                    }
                    interactiveStage.addView(summary)
                    habitLabels.forEachIndexed { idx, label ->
                        val active = checkedHabits.contains(idx)
                        interactiveStage.addView(
                            makeInteractiveRow(
                                label = label,
                                statusLabel = activity.getString(
                                    if (active) R.string.tutorial_state_done else R.string.tutorial_state_tap
                                ),
                                active = active
                            ) {
                                if (!checkedHabits.add(idx)) checkedHabits.remove(idx)
                                buildStage(1)
                            }
                        )
                    }
                }
                2 -> {
                    val shieldLabels = listOf(
                        activity.getString(R.string.tutorial_sample_shield_1),
                        activity.getString(R.string.tutorial_sample_shield_2),
                        activity.getString(R.string.tutorial_sample_shield_3)
                    )
                    val summary = TextView(activity).apply {
                        text = activity.getString(
                            R.string.tutorial_shields_count_fmt,
                            activeShields.size,
                            shieldLabels.size
                        )
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        typeface = Typeface.MONOSPACE
                        setTextColor(accent)
                    }
                    interactiveStage.addView(summary)
                    shieldLabels.forEachIndexed { idx, label ->
                        val active = activeShields.contains(idx)
                        interactiveStage.addView(
                            makeInteractiveRow(
                                label = label,
                                statusLabel = activity.getString(
                                    if (active) R.string.tutorial_state_on else R.string.tutorial_state_off
                                ),
                                active = active
                            ) {
                                if (!activeShields.add(idx)) activeShields.remove(idx)
                                buildStage(2)
                            }
                        )
                    }
                }
                3 -> {
                    val cmdView = TextView(activity).apply {
                        text = DEVICE_OWNER_CMD
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        typeface = Typeface.MONOSPACE
                        textDirection = View.TEXT_DIRECTION_LTR
                        setTextColor(Color.parseColor("#7DD3FC"))
                        background = roundedBg(Color.parseColor("#020617"), borderColor, 10)
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                    }
                    val copyBtn = Button(activity).apply {
                        text = activity.getString(R.string.tutorial_copy_adb_btn)
                        isAllCaps = false
                        minHeight = dp(48)
                        setTextColor(textPrimary)
                        backgroundTintList = null
                        background = roundedBg(bgCard, borderColor, 12)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(10) }
                        setOnClickListener {
                            val cb = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Ironclax Device Owner", DEVICE_OWNER_CMD))
                            text = activity.getString(R.string.tutorial_copied_adb)
                            Toast.makeText(
                                activity,
                                activity.getString(R.string.tutorial_copied_adb),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    interactiveStage.addView(cmdView)
                    interactiveStage.addView(copyBtn)
                }
                else -> {
                    val heading = TextView(activity).apply {
                        text = activity.getString(R.string.tutorial_dest_prompt)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTextColor(textSecondary)
                    }
                    interactiveStage.addView(heading)
                    val choices = listOf(
                        WorkspaceTutorialPolicy.Destination.HOME to R.string.tutorial_dest_home,
                        WorkspaceTutorialPolicy.Destination.GROWTH to R.string.tutorial_dest_growth,
                        WorkspaceTutorialPolicy.Destination.ADMIN to R.string.tutorial_dest_admin
                    )
                    choices.forEach { (dest, labelRes) ->
                        val active = selectedDestination == dest
                        interactiveStage.addView(
                            makeInteractiveRow(
                                label = activity.getString(labelRes),
                                statusLabel = activity.getString(
                                    if (active) R.string.tutorial_state_selected else R.string.tutorial_state_tap
                                ),
                                active = active
                            ) {
                                selectedDestination = dest
                                buildStage(4)
                            }
                        )
                    }
                }
            }
        }

        fun renderStep(animate: Boolean) {
            val safe = WorkspaceTutorialPolicy.clampStep(stepIndex, steps.size)
            val spec = steps[safe]
            segmentViews.forEachIndexed { idx, v ->
                v.background = roundedBg(if (idx <= safe) accent else trackColor, 0, 4)
            }
            val applyTextAndStage = {
                chapterText.text = activity.getString(spec.chapterRes)
                titleText.setText(spec.titleRes)
                bodyText.setText(spec.bodyRes)
                highlightsText.setText(spec.highlightsRes)
                buildStage(safe)
                scroll.scrollTo(0, 0)
            }
            contentCol.animate().cancel()
            if (animate && ValueAnimator.areAnimatorsEnabled()) {
                contentCol.animate().alpha(0f).setDuration(90L).withEndAction {
                    applyTextAndStage()
                    contentCol.animate().alpha(1f).setDuration(150L).start()
                }.start()
            } else {
                contentCol.alpha = 1f
                applyTextAndStage()
            }
            val isFirst = safe == 0
            val isLast = WorkspaceTutorialPolicy.isLastStep(safe, steps.size)
            backBtn.visibility = if (isFirst) View.GONE else View.VISIBLE
            skipBtn.visibility = if (isLast) View.INVISIBLE else View.VISIBLE
            nextBtn.setText(if (isLast) R.string.tutorial_btn_start else R.string.tutorial_btn_next)
        }

        skipBtn.setOnClickListener {
            finishOnce(WorkspaceTutorialPolicy.ExitAction.SKIP, false)
            dialog.dismiss()
        }
        backBtn.setOnClickListener {
            stepIndex = WorkspaceTutorialPolicy.clampStep(stepIndex - 1, steps.size)
            renderStep(animate = true)
        }
        nextBtn.setOnClickListener {
            if (WorkspaceTutorialPolicy.isLastStep(stepIndex, steps.size)) {
                finishOnce(WorkspaceTutorialPolicy.ExitAction.COMPLETE, true)
                dialog.dismiss()
            } else {
                stepIndex = WorkspaceTutorialPolicy.clampStep(stepIndex + 1, steps.size)
                renderStep(animate = true)
            }
        }

        dialog.setOnCancelListener {
            finishOnce(WorkspaceTutorialPolicy.ExitAction.CANCEL, false)
        }
        dialog.setOnDismissListener {
            finishOnce(WorkspaceTutorialPolicy.ExitAction.DISMISS, false)
        }
        renderStep(animate = false)
        dialog.show()
        return dialog
    }
}
