package com.kiosk.launcher.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.CountDownTimer
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Space
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.EisenhowerQuadrants
import com.kiosk.launcher.selfimprovement.FocusReminderScheduler
import com.kiosk.launcher.selfimprovement.Goal
import com.kiosk.launcher.selfimprovement.GoalActivityEntry
import com.kiosk.launcher.selfimprovement.GoalAutoRollupConfig
import com.kiosk.launcher.selfimprovement.GoalHorizons
import com.kiosk.launcher.selfimprovement.GoalStatuses
import com.kiosk.launcher.selfimprovement.GoalWeeklyCheckIn
import com.kiosk.launcher.selfimprovement.GoalWoop
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.Habit
import com.kiosk.launcher.selfimprovement.HabitLogEntry
import com.kiosk.launcher.selfimprovement.HabitLogStatus
import com.kiosk.launcher.selfimprovement.HabitModes
import com.kiosk.launcher.selfimprovement.HabitMoods
import com.kiosk.launcher.selfimprovement.HabitScheduleTypes
import com.kiosk.launcher.selfimprovement.HabitStack
import com.kiosk.launcher.selfimprovement.HabitStackStep
import com.kiosk.launcher.selfimprovement.HabitTargetTypes
import com.kiosk.launcher.selfimprovement.HabitTimeOfDay
import com.kiosk.launcher.selfimprovement.Milestone
import com.kiosk.launcher.selfimprovement.RichNoteHtml
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.SmartTaskFilter
import com.kiosk.launcher.selfimprovement.SmartTaskFilterCriteria
import com.kiosk.launcher.selfimprovement.SubHabit
import com.kiosk.launcher.selfimprovement.Task
import com.kiosk.launcher.selfimprovement.TaskEnergyLevels
import com.kiosk.launcher.selfimprovement.TaskFilters
import com.kiosk.launcher.selfimprovement.TaskLink
import com.kiosk.launcher.selfimprovement.TaskPriorities
import com.kiosk.launcher.selfimprovement.TaskRecurrence
import com.kiosk.launcher.selfimprovement.TaskTemplate
import com.kiosk.launcher.widget.GrowthWidgets
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/**
 * Theme-harmonized Android bottom sheets powering detailed Growth workflows
 * (Habits, Subhabits, Tasks, Subtasks, Goals) with NestedScrollView scrolling,
 * fixed pinned footer bars, IME-aware inset resizing, live in-place updates,
 * rapid Enter loops, haptic feedback, and Undo snackbars.
 */
object GrowthSheets {

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun shareText(context: Context, subject: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, subject)) }
    }

    internal fun formatEnumLabel(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
        "after_completion" -> "After completion"
        "weekly_count" -> "Weekly target"
        "sprint_90" -> "90-day sprint"
        "do" -> "Do first"
        "eliminate" -> "Later"
        "min" -> "Minimum"
        "boolean" -> "Check off"
        "numeric" -> "Amount"
        "quit" -> "Quit"
        "neutral" -> "Track"
        "none" -> "None"
        else -> raw
            .replace('_', ' ')
            .trim()
            .replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
            }
    }

    private fun sheetSnackbar(sheet: BottomSheetDialog, fallbackView: View, message: String, onUndo: (() -> Unit)? = null) {
        val anchor = sheet.findViewById<View>(com.google.android.material.R.id.coordinator) ?: fallbackView
        val bar = Snackbar.make(anchor, message, Snackbar.LENGTH_LONG)
        if (onUndo != null) {
            bar.setAction(R.string.btn_undo) { onUndo() }
        }
        bar.show()
    }

    private fun onImeSubmit(editText: EditText, action: () -> Unit) {
        editText.imeOptions = EditorInfo.IME_ACTION_DONE
        editText.setOnEditorActionListener { _, actionId, event ->
            val isDone = actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_SEND ||
                actionId == EditorInfo.IME_ACTION_GO ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isDone) {
                action()
                true
            } else {
                false
            }
        }
    }

    private fun scrollViewToFocus(scroll: NestedScrollView, target: View) {
        scroll.postDelayed({
            if (target.isAttachedToWindow) {
                val rect = android.graphics.Rect(0, 0, target.width, target.height + dp(target.context, 24))
                target.requestRectangleOnScreen(rect, false)
            }
        }, 180L)
    }

    private fun showThemedSheet(
        context: Context,
        prefs: KioskPreferences,
        title: String,
        footerBuilder: ((LinearLayout, BottomSheetDialog) -> Unit)? = null,
        contentBuilder: (LinearLayout, BottomSheetDialog, (String) -> Unit, NestedScrollView) -> Unit
    ): BottomSheetDialog {
        val sheet = BottomSheetDialog(context)
        val px = dp(context, 20)
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Pinned header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px, dp(context, 12), px, dp(context, 10))
        }
        header.addView(View(context).apply {
            tag = AppearanceController.ROLE_DRAG_HANDLE
            layoutParams = LinearLayout.LayoutParams(dp(context, 40), dp(context, 4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(context, 12)
            }
        })
        val titleView = TextView(context).apply {
            text = title
            textSize = 19f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(typeface, Typeface.BOLD)
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        header.addView(titleView)
        outer.addView(header)
        outer.addView(View(context).apply {
            tag = AppearanceController.ROLE_DIVIDER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1))
        })

        // NestedScrollView cooperates smoothly with BottomSheetBehavior vertical dragging
        val scroll = object : NestedScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxRatio = if (footerBuilder != null) 0.62f else 0.74f
                val maxBodyPx = (resources.displayMetrics.heightPixels * maxRatio).toInt()
                val cappedSpec = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
                    val h = MeasureSpec.getSize(heightMeasureSpec).coerceAtMost(maxBodyPx)
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
                } else {
                    MeasureSpec.makeMeasureSpec(maxBodyPx, MeasureSpec.AT_MOST)
                }
                super.onMeasure(widthMeasureSpec, cappedSpec)
            }
        }.apply {
            isFillViewport = false
            isNestedScrollingEnabled = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px, dp(context, 12), px, dp(context, 20))
        }
        val setTitle: (String) -> Unit = { next -> titleView.text = next }
        contentBuilder(root, sheet, setTitle, scroll)
        scroll.addView(root)
        outer.addView(scroll)

        // Optional fixed pinned footer bar (Save / Delete / Done stay visible above keyboard)
        if (footerBuilder != null) {
            outer.addView(View(context).apply {
                tag = AppearanceController.ROLE_DIVIDER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1))
            })
            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px, dp(context, 10), px, dp(context, 12))
                tag = AppearanceController.ROLE_NAV_BAR
            }
            footerBuilder(footer, sheet)
            outer.addView(footer)
        }

        // Smooth IME resize + edge-to-edge inset padding
        ViewCompat.setOnApplyWindowInsetsListener(outer) { view, insets ->
            val imeOrBars = insets.getInsets(WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.navigationBars())
            view.setPadding(0, 0, 0, imeOrBars.bottom)
            insets
        }

        sheet.setContentView(outer)
        @Suppress("DEPRECATION")
        sheet.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        sheet.setOnShowListener {
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { bs ->
                bs.layoutParams = bs.layoutParams.apply {
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                }
            }
            sheet.behavior.apply {
                skipCollapsed = true
                state = BottomSheetBehavior.STATE_EXPANDED
            }
            AppearanceController.applyToBottomSheet(sheet, prefs)
        }
        sheet.show()
        return sheet
    }

    private fun fieldMargins(context: Context, topDp: Int = 8, bottomDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(context, topDp)
            bottomMargin = dp(context, bottomDp)
        }

    private fun styledInput(
        context: Context,
        hintText: String,
        value: String = "",
        singleLine: Boolean = true,
        inputTypeFlags: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
        scrollParent: NestedScrollView? = null
    ): EditText = EditText(context).apply {
        hint = hintText
        setText(value)
        setSingleLine(singleLine)
        if (!singleLine) {
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            inputType = inputTypeFlags or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        } else {
            inputType = inputTypeFlags
        }
        tag = AppearanceController.ROLE_INPUT
        minHeight = dp(context, 48)
        setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
        textSize = 14.5f
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        layoutParams = fieldMargins(context, topDp = 8)
        if (scrollParent != null) {
            setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) scrollViewToFocus(scrollParent, v)
            }
        }
    }

    private fun styledSpinner(
        context: Context,
        items: List<String>,
        selectedIndex: Int
    ): Spinner = Spinner(context).apply {
        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
        tag = AppearanceController.ROLE_INPUT
        minimumHeight = dp(context, 48)
        setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 48)
        ).apply { topMargin = dp(context, 6) }
    }

    private fun sectionCard(context: Context, topDp: Int = 12): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        tag = AppearanceController.ROLE_TONAL_CARD
        val p = dp(context, 14)
        setPadding(p, p, p, p)
        layoutParams = fieldMargins(context, topDp = topDp)
    }

    private fun primaryButton(context: Context, text: String, weight: Float = 0f, onClick: () -> Unit): MaterialButton =
        MaterialButton(context).apply {
            this.text = text
            isAllCaps = false
            tag = AppearanceController.ROLE_BTN_PRIMARY
            minimumHeight = dp(context, 48)
            cornerRadius = dp(context, 24)
            textSize = 14f
            insetTop = 0
            insetBottom = 0
            layoutParams = if (weight > 0f) {
                LinearLayout.LayoutParams(0, dp(context, 48), weight)
            } else {
                fieldMargins(context, topDp = 10)
            }
            setOnClickListener { onClick() }
        }

    private fun secondaryButton(
        context: Context,
        text: String,
        weight: Float = 0f,
        onClick: () -> Unit
    ): MaterialButton = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        this.text = text
        isAllCaps = false
        tag = AppearanceController.ROLE_BTN_COMPACT_PILL
        minimumHeight = dp(context, 48)
        cornerRadius = dp(context, 24)
        textSize = 13f
        insetTop = 0
        insetBottom = 0
        layoutParams = if (weight > 0f) {
            LinearLayout.LayoutParams(0, dp(context, 48), weight)
        } else {
            fieldMargins(context, topDp = 8)
        }
        setOnClickListener { onClick() }
    }

    private fun dangerButton(
        context: Context,
        text: String,
        weight: Float = 0f,
        onClick: () -> Unit
    ): MaterialButton = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        this.text = text
        isAllCaps = false
        tag = AppearanceController.ROLE_BTN_DANGER_OUTLINED
        minimumHeight = dp(context, 48)
        cornerRadius = dp(context, 24)
        textSize = 13f
        insetTop = 0
        insetBottom = 0
        layoutParams = if (weight > 0f) {
            LinearLayout.LayoutParams(0, dp(context, 48), weight)
        } else {
            fieldMargins(context, topDp = 10)
        }
        setOnClickListener { onClick() }
    }

    private fun iconActionBtn(
        context: Context,
        label: String,
        contentDesc: String,
        isDanger: Boolean = false,
        onClick: () -> Unit
    ): MaterialButton = MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
        text = label
        contentDescription = contentDesc
        isAllCaps = false
        textSize = 14f
        minimumWidth = dp(context, 40)
        minimumHeight = dp(context, 40)
        setPadding(dp(context, 4), 0, dp(context, 4), 0)
        insetTop = 0
        insetBottom = 0
        tag = if (isDanger) AppearanceController.ROLE_BTN_DANGER_OUTLINED else AppearanceController.ROLE_BTN_TEXT
        layoutParams = LinearLayout.LayoutParams(dp(context, 40), dp(context, 40))
        setOnClickListener { onClick() }
    }

    private fun textButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            this.text = text
            isAllCaps = false
            tag = AppearanceController.ROLE_BTN_TEXT
            minimumHeight = dp(context, 48)
            textSize = 13f
            layoutParams = fieldMargins(context, topDp = 6)
            setOnClickListener { onClick() }
        }

    private fun buttonRow(context: Context, vararg buttons: View): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = fieldMargins(context, topDp = 10)
        buttons.forEachIndexed { i, v ->
            if (i > 0) addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1) })
            addView(v)
        }
    }

    private fun pickerPairRow(context: Context, left: View, right: View): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = fieldMargins(context, topDp = 8)
        addView(left, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
        addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1) })
        addView(right, LinearLayout.LayoutParams(0, dp(context, 48), 1f))
    }

    private fun pickIsoDate(context: Context, currentIso: String, onPicked: (String) -> Unit) {
        val cal = Calendar.getInstance()
        val parts = currentIso.split("-")
        if (parts.size == 3) {
            val y = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            val d = parts[2].toIntOrNull()
            if (y != null && m != null && d != null) {
                cal.set(y, (m - 1).coerceIn(0, 11), d.coerceIn(1, 31))
            }
        }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                onPicked(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d))
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickTimeHm(context: Context, currentHm: String, defaultHour: Int = 9, onPicked: (String) -> Unit) {
        val parts = currentHm.split(":")
        val initH = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: defaultHour
        val initM = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        TimePickerDialog(
            context,
            { _, h, m ->
                onPicked(String.format(Locale.US, "%02d:%02d", h, m))
            },
            initH,
            initM,
            false
        ).show()
    }

    private fun pickDateTimeIso(context: Context, currentIso: String, onPicked: (String) -> Unit) {
        val datePart = currentIso.substringBefore(" ")
        val timePart = currentIso.substringAfter(" ", "")
        pickIsoDate(context, datePart) { pickedDate ->
            pickTimeHm(context, timePart, defaultHour = 9) { pickedTime ->
                onPicked("$pickedDate $pickedTime")
            }
        }
    }

    private fun confirmDeleteDialog(
        context: Context,
        title: String,
        message: String,
        onConfirm: () -> Unit
    ) {
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ -> onConfirm() }
            .show()
    }

    // ------------------------------------------------------------- HABIT DETAIL SHEET (WITH SUBHABITS)
    fun openHabitDetailSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        initialHabit: Habit,
        onChanged: () -> Unit
    ) {
        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        fun currentHabit(): Habit = repo.habits().firstOrNull { it.id == initialHabit.id } ?: initialHabit
        fun formatHeader(h: Habit): String {
            val streak = GrowthEngines.computeHabitStreakWithPauses(h, todayIso, settings)
            val strength = GrowthEngines.computeHabitStrength(h, todayIso, settings)
            return "${h.title} (${streak}d, $strength%)"
        }

        var saveCheckInAction: (() -> Unit)? = null

        showThemedSheet(
            context = context,
            prefs = prefs,
            title = formatHeader(currentHabit()),
            footerBuilder = { footer, sheet ->
                footer.addView(dangerButton(context, context.getString(R.string.btn_delete), weight = 1f) {
                    val h = currentHabit()
                    val subCount = h.subHabits.size
                    val performDelete = {
                        FocusReminderScheduler.cancelHabitReminder(context, h.id)
                        repo.removeHabit(h.id)
                        GrowthWidgets.refreshAll(context)
                        onChanged()
                        sheet.dismiss()
                        Toast.makeText(context, R.string.habit_deleted_toast, Toast.LENGTH_SHORT).show()
                    }
                    if (subCount > 0) {
                        confirmDeleteDialog(
                            context,
                            context.getString(R.string.confirm_delete_title, h.title),
                            context.getString(R.string.confirm_delete_habit_children, subCount),
                            performDelete
                        )
                    } else {
                        performDelete()
                    }
                })
                footer.addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 10), 1) })
                footer.addView(primaryButton(context, context.getString(R.string.btn_save), weight = 1.4f) {
                    saveCheckInAction?.invoke()
                })
            }
        ) { root, sheet, setSheetTitle, scroll ->
            val h0 = currentHabit()
            val existingLog = GrowthEngines.getHabitLogForDate(h0, todayIso)

            // Today's check-in card
            val checkInCard = sectionCard(context, topDp = 4)
            checkInCard.addView(label(context, "Today's check-in (${formatEnumLabel(HabitModes.ALL.firstOrNull { it == h0.mode } ?: "build")})", topDp = 0))
            val statusSpinner = styledSpinner(
                context,
                HabitLogStatus.ALL.map(::formatEnumLabel),
                HabitLogStatus.ALL.indexOf(existingLog?.status ?: HabitLogStatus.FULL).coerceAtLeast(0)
            )
            val valueInput = styledInput(
                context,
                "Value (${h0.targetUnit.ifBlank { "units" }})",
                existingLog?.value?.toString() ?: h0.targetValue.toString(),
                inputTypeFlags = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
                scrollParent = scroll
            )
            val moodItems = listOf("No mood") + HabitMoods.ALL.map(::formatEnumLabel)
            val moodSpinner = styledSpinner(
                context,
                moodItems,
                (HabitMoods.ALL.indexOf(existingLog?.mood.orEmpty()) + 1).coerceAtLeast(0)
            )
            val triggerInput = styledInput(context, "Trigger or context (optional)", existingLog?.trigger.orEmpty(), scrollParent = scroll)
            val noteInput = styledInput(context, "Quick reflection note", existingLog?.note.orEmpty(), singleLine = false, scrollParent = scroll)

            checkInCard.addView(statusSpinner)
            if (h0.targetType != HabitTargetTypes.BOOLEAN) checkInCard.addView(valueInput)
            checkInCard.addView(label(context, "Mood"))
            checkInCard.addView(moodSpinner)
            checkInCard.addView(triggerInput)
            checkInCard.addView(noteInput)

            saveCheckInAction = {
                val h = currentHabit()
                val status = HabitLogStatus.ALL.getOrElse(statusSpinner.selectedItemPosition) { HabitLogStatus.FULL }
                val v = valueInput.text?.toString()?.toDoubleOrNull()
                val mood = if (moodSpinner.selectedItemPosition == 0) "" else HabitMoods.ALL.getOrElse(moodSpinner.selectedItemPosition - 1) { "" }
                repo.upsertHabitLog(
                    h.id,
                    HabitLogEntry(todayIso, status, v, noteInput.text.toString().trim(), mood, triggerInput.text.toString().trim())
                )
                GrowthWidgets.refreshAll(context)
                setSheetTitle(formatHeader(currentHabit()))
                onChanged()
                root.hapticConfirm()
                sheetSnackbar(sheet, root, context.getString(R.string.check_in_saved_toast))
            }
            root.addView(checkInCard)

            // Subhabits live editor card (rapid Enter loop, inline rename/note edit, reorder, auto-complete parent)
            val subHabitCard = sectionCard(context)
            val subHabitHeader = label(context, "", topDp = 0)
            val subHabitHint = TextView(context).apply {
                text = context.getString(R.string.subhabit_auto_complete_hint)
                textSize = 11.5f
                tag = AppearanceController.ROLE_TEXT_SECONDARY
                setPadding(0, 0, 0, dp(context, 4))
            }
            val subHabitList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            subHabitCard.addView(subHabitHeader)
            subHabitCard.addView(subHabitHint)
            subHabitCard.addView(subHabitList)

            lateinit var renderSubHabits: () -> Unit
            renderSubHabits = {
                val h = currentHabit()
                val subs = h.subHabits.sortedBy { it.sortOrder }
                val doneCount = subs.count { it.doneDates.contains(todayIso) }
                subHabitHeader.text = context.getString(R.string.subhabit_section_fmt, doneCount, subs.size)
                setSheetTitle(formatHeader(h))
                subHabitList.removeAllViews()
                if (subs.isEmpty()) {
                    subHabitList.addView(TextView(context).apply {
                        text = context.getString(R.string.subhabit_empty_hint)
                        textSize = 12.5f
                        tag = AppearanceController.ROLE_TEXT_SECONDARY
                        setPadding(0, dp(context, 4), 0, dp(context, 6))
                    })
                }
                subs.forEachIndexed { idx, sub ->
                    val checked = sub.doneDates.contains(todayIso)
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(context, 2), 0, dp(context, 2))
                    }
                    val cb = CheckBox(context).apply {
                        isChecked = checked
                        minimumWidth = dp(context, 44)
                        minimumHeight = dp(context, 44)
                        setOnClickListener {
                            hapticConfirm()
                            val res = repo.toggleSubHabitOnDate(h.id, sub.id, todayIso)
                            GrowthWidgets.refreshAll(context)
                            renderSubHabits()
                            onChanged()
                            if (res.autoCompletedParent) {
                                sheetSnackbar(sheet, root, context.getString(R.string.subhabit_parent_autocompleted))
                            }
                        }
                    }
                    row.addView(cb)

                    val textCol = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        setPadding(dp(context, 2), dp(context, 4), dp(context, 4), dp(context, 4))
                        setOnClickListener {
                            openSubHabitEditDialog(context, sub) { nextTitle, nextNote ->
                                repo.updateSubHabit(h.id, sub.id, nextTitle, nextNote)
                                renderSubHabits()
                                onChanged()
                            }
                        }
                    }
                    textCol.addView(TextView(context).apply {
                        text = sub.title
                        textSize = 14f
                        tag = if (checked) AppearanceController.ROLE_TEXT_SECONDARY else AppearanceController.ROLE_TEXT_PRIMARY
                        if (checked) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    })
                    if (sub.note.isNotBlank()) {
                        textCol.addView(TextView(context).apply {
                            text = sub.note
                            textSize = 11.5f
                            tag = AppearanceController.ROLE_TEXT_SECONDARY
                            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        })
                    }
                    row.addView(textCol)

                    if (idx > 0) {
                        row.addView(iconActionBtn(context, "↑", context.getString(R.string.action_move_up)) {
                            row.hapticTick()
                            val ids = subs.map { s -> s.id }.toMutableList()
                            java.util.Collections.swap(ids, idx, idx - 1)
                            repo.reorderSubHabits(h.id, ids)
                            renderSubHabits()
                            onChanged()
                        })
                    }
                    if (idx < subs.lastIndex) {
                        row.addView(iconActionBtn(context, "↓", context.getString(R.string.action_move_down)) {
                            row.hapticTick()
                            val ids = subs.map { s -> s.id }.toMutableList()
                            java.util.Collections.swap(ids, idx, idx + 1)
                            repo.reorderSubHabits(h.id, ids)
                            renderSubHabits()
                            onChanged()
                        })
                    }
                    row.addView(iconActionBtn(context, "×", context.getString(R.string.btn_delete), isDanger = true) {
                        row.hapticTick()
                        repo.removeSubHabit(h.id, sub.id)
                        renderSubHabits()
                        onChanged()
                        sheetSnackbar(sheet, root, context.getString(R.string.subhabit_deleted_toast)) {
                            repo.restoreSubHabit(h.id, sub)
                            renderSubHabits()
                            onChanged()
                        }
                    })
                    subHabitList.addView(row)
                }
                AppearanceController.applyToBottomSheet(sheet, prefs)
            }

            val newSubTitle = styledInput(context, context.getString(R.string.subhabit_add_hint), scrollParent = scroll)
            val newSubNote = styledInput(context, context.getString(R.string.subhabit_note_hint), scrollParent = scroll)
            newSubTitle.imeOptions = EditorInfo.IME_ACTION_NEXT
            val addSubHabitAction = {
                val t = newSubTitle.text.toString().trim()
                if (t.isNotEmpty()) {
                    val created = repo.addSubHabit(initialHabit.id, t, newSubNote.text.toString())
                    if (created != null) {
                        newSubTitle.setText("")
                        newSubNote.setText("")
                        newSubTitle.requestFocus()
                        newSubTitle.hapticConfirm()
                        renderSubHabits()
                        onChanged()
                        scrollViewToFocus(scroll, newSubTitle)
                    } else {
                        sheetSnackbar(sheet, root, context.getString(R.string.subhabit_limit_toast))
                    }
                }
            }
            onImeSubmit(newSubTitle) { addSubHabitAction() }
            onImeSubmit(newSubNote) { addSubHabitAction() }
            subHabitCard.addView(newSubTitle)
            subHabitCard.addView(newSubNote)
            subHabitCard.addView(secondaryButton(context, context.getString(R.string.subhabit_add_btn)) {
                addSubHabitAction()
            })
            renderSubHabits()
            root.addView(subHabitCard)

            // Utility actions row (keep sheet open live!)
            val freezeBtn = secondaryButton(context, if (currentHabit().freezeDays.contains(todayIso)) "Unfreeze today" else "Freeze today", weight = 1f) {}
            freezeBtn.setOnClickListener {
                repo.toggleHabitFreeze(initialHabit.id, todayIso)
                GrowthWidgets.refreshAll(context)
                val frozen = currentHabit().freezeDays.contains(todayIso)
                freezeBtn.text = if (frozen) "Unfreeze today" else "Freeze today"
                setSheetTitle(formatHeader(currentHabit()))
                onChanged()
                it.hapticConfirm()
                sheetSnackbar(sheet, root, if (frozen) "Streak frozen for today" else "Today's freeze removed")
            }
            val archiveBtn = secondaryButton(context, if (currentHabit().archived) "Restore" else "Archive", weight = 1f) {}
            archiveBtn.setOnClickListener {
                val h = currentHabit()
                val nextArch = !h.archived
                repo.saveHabit(h.copy(archived = nextArch))
                GrowthWidgets.refreshAll(context)
                archiveBtn.text = if (nextArch) "Restore" else "Archive"
                onChanged()
                it.hapticConfirm()
                sheetSnackbar(sheet, root, if (nextArch) "Habit archived" else "Habit restored") {
                    repo.saveHabit(currentHabit().copy(archived = !nextArch))
                    archiveBtn.text = if (!nextArch) "Restore" else "Archive"
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                }
            }
            if (h0.mode == HabitModes.QUIT) {
                val relapseBtn = dangerButton(context, "Log relapse", weight = 1f) {
                    openRelapseDialog(context, repo, currentHabit()) {
                        setSheetTitle(formatHeader(currentHabit()))
                        onChanged()
                    }
                }
                root.addView(buttonRow(context, freezeBtn, relapseBtn, archiveBtn))
            } else {
                root.addView(buttonRow(context, freezeBtn, archiveBtn))
            }

            // Collapsible advanced habit settings
            val advContainer = sectionCard(context, topDp = 8).apply { visibility = View.GONE }
            val advToggle = textButton(context, context.getString(R.string.task_advanced_toggle)) {
                advContainer.visibility = if (advContainer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            root.addView(advToggle)

            val modeSpinner = styledSpinner(context, HabitModes.ALL.map(::formatEnumLabel), HabitModes.ALL.indexOf(h0.mode).coerceAtLeast(0))
            val todSpinner = styledSpinner(context, HabitTimeOfDay.ALL.map(::formatEnumLabel), HabitTimeOfDay.ALL.indexOf(h0.timeOfDay).coerceAtLeast(0))
            val schedSpinner = styledSpinner(context, HabitScheduleTypes.ALL.map(::formatEnumLabel), HabitScheduleTypes.ALL.indexOf(h0.scheduleType).coerceAtLeast(0))
            val targetTypeSpinner = styledSpinner(context, HabitTargetTypes.ALL.map(::formatEnumLabel), HabitTargetTypes.ALL.indexOf(h0.targetType).coerceAtLeast(0))
            val remindersInput = styledInput(context, "Reminder times (e.g. 08:00, 18:30)", h0.reminderTimes.joinToString(", "), scrollParent = scroll)
            val tagsInput = styledInput(context, "Tags (comma-separated)", h0.tags.joinToString(", "), scrollParent = scroll)
            val focusAutoSwitch = MaterialSwitch(context).apply {
                text = "Auto-complete after Focus session"
                isChecked = h0.autoCompleteOnFocus
                minimumHeight = dp(context, 48)
                layoutParams = fieldMargins(context, topDp = 8)
            }
            advContainer.addView(label(context, "Mode", topDp = 0))
            advContainer.addView(modeSpinner)
            advContainer.addView(label(context, "Time of day"))
            advContainer.addView(todSpinner)
            advContainer.addView(label(context, "Schedule"))
            advContainer.addView(schedSpinner)
            advContainer.addView(label(context, "Tracking type"))
            advContainer.addView(targetTypeSpinner)
            advContainer.addView(remindersInput)
            advContainer.addView(tagsInput)
            advContainer.addView(focusAutoSwitch)
            advContainer.addView(secondaryButton(context, "Save settings") {
                val h = currentHabit()
                val times = remindersInput.text.toString().split(",").map { it.trim() }.filter { Regex("^\\d{1,2}:\\d{2}$").matches(it) }.distinct().take(6)
                val tags = tagsInput.text.toString().split(",").map { it.trim().lowercase().removePrefix("#") }.filter { it.isNotEmpty() }.distinct().take(8)
                val updated = h.copy(
                    mode = HabitModes.ALL.getOrElse(modeSpinner.selectedItemPosition) { HabitModes.BUILD },
                    timeOfDay = HabitTimeOfDay.ALL.getOrElse(todSpinner.selectedItemPosition) { HabitTimeOfDay.ANYTIME },
                    scheduleType = HabitScheduleTypes.ALL.getOrElse(schedSpinner.selectedItemPosition) { HabitScheduleTypes.DAILY },
                    targetType = HabitTargetTypes.ALL.getOrElse(targetTypeSpinner.selectedItemPosition) { HabitTargetTypes.BOOLEAN },
                    reminderTimes = times,
                    tags = tags,
                    autoCompleteOnFocus = focusAutoSwitch.isChecked
                )
                repo.saveHabit(updated)
                FocusReminderScheduler.scheduleHabitReminder(context, updated)
                GrowthWidgets.refreshAll(context)
                setSheetTitle(formatHeader(updated))
                onChanged()
                root.hapticConfirm()
                sheetSnackbar(sheet, root, "Habit settings saved")
            })
            root.addView(advContainer)
        }
    }

    private fun openSubHabitEditDialog(
        context: Context,
        subHabit: SubHabit,
        onSave: (String, String) -> Unit
    ) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(context, 18)
            setPadding(p, dp(context, 8), p, dp(context, 4))
        }
        val titleInput = styledInput(context, context.getString(R.string.subhabit_add_hint), subHabit.title)
        val noteInput = styledInput(context, context.getString(R.string.subhabit_note_hint), subHabit.note)
        box.addView(titleInput)
        box.addView(noteInput)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.subhabit_edit_title)
            .setView(box)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val nextTitle = titleInput.text.toString().trim()
                if (nextTitle.isNotEmpty()) {
                    onSave(nextTitle, noteInput.text.toString().trim())
                }
            }
            .show()
    }

    private fun openInlineRenameDialog(
        context: Context,
        dialogTitle: String,
        currentValue: String,
        onSave: (String) -> Unit
    ) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(context, 18)
            setPadding(p, dp(context, 8), p, dp(context, 4))
        }
        val input = styledInput(context, dialogTitle, currentValue)
        box.addView(input)
        MaterialAlertDialogBuilder(context)
            .setTitle(dialogTitle)
            .setView(box)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val clean = input.text.toString().trim()
                if (clean.isNotEmpty()) onSave(clean)
            }
            .show()
    }

    fun openRelapseDialog(
        context: Context,
        repo: SelfImprovementRepository,
        habit: Habit,
        onChanged: () -> Unit
    ) {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(context, 18)
            setPadding(p, dp(context, 8), p, dp(context, 4))
        }
        val trigger = styledInput(context, "Trigger (e.g. stress, late night)")
        val note = styledInput(context, "What helps next time?", singleLine = false)
        box.addView(trigger)
        box.addView(note)
        MaterialAlertDialogBuilder(context)
            .setTitle("Log relapse & learn")
            .setView(box)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                repo.logHabitRelapse(habit.id, trigger.text.toString(), note.text.toString())
                GrowthWidgets.refreshAll(context)
                onChanged()
            }
            .show()
    }

    // ------------------------------------------------------------- HABIT STACKS, VACATION, XP & CSV
    fun openHabitsToolsSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        val xp = GrowthEngines.computeHabitXpAndBadges(repo.habits(), prefs.streak, repo.focusSessions().size, settings, todayIso)

        showThemedSheet(context, prefs, "Habit tools (Lv ${xp.level}, ${xp.currentLevelXp}/${xp.nextLevelXp} XP)") { root, sheet, _, scroll ->
            // Vacation pause with native date pickers
            val vacCard = sectionCard(context, topDp = 4)
            var vacStart = settings.vacationPauseStart
            var vacEnd = settings.vacationPauseEnd
            val vacSwitch = MaterialSwitch(context).apply {
                text = "Vacation pause (protects streaks)"
                isChecked = settings.vacationPauseEnabled
                minimumHeight = dp(context, 48)
            }
            val startBtn = secondaryButton(context, vacStart.ifBlank { "Start date" }) {}
            startBtn.setOnClickListener {
                pickIsoDate(context, vacStart) { d ->
                    vacStart = d
                    startBtn.text = d
                }
            }
            val endBtn = secondaryButton(context, vacEnd.ifBlank { "End date" }) {}
            endBtn.setOnClickListener {
                pickIsoDate(context, vacEnd) { d ->
                    vacEnd = d
                    endBtn.text = d
                }
            }
            vacCard.addView(vacSwitch)
            vacCard.addView(pickerPairRow(context, startBtn, endBtn))
            vacCard.addView(secondaryButton(context, "Save vacation pause") {
                repo.updateHabitSettings(
                    settings.copy(
                        vacationPauseEnabled = vacSwitch.isChecked,
                        vacationPauseStart = vacStart,
                        vacationPauseEnd = vacEnd
                    )
                )
                GrowthWidgets.refreshAll(context)
                onChanged()
                root.hapticConfirm()
                sheetSnackbar(sheet, root, "Vacation pause updated")
            })
            root.addView(vacCard)

            // Guided habit stacks (updates live in place without closing!)
            val stacksCard = sectionCard(context)
            stacksCard.addView(label(context, "Guided habit stacks", topDp = 0))
            val stacksList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            stacksCard.addView(stacksList)

            lateinit var renderStacks: () -> Unit
            renderStacks = {
                stacksList.removeAllViews()
                val stacks = repo.habitStacks()
                if (stacks.isEmpty()) {
                    stacksList.addView(TextView(context).apply {
                        text = "No stacks yet. Group active habits into a guided routine."
                        textSize = 12.5f
                        tag = AppearanceController.ROLE_TEXT_SECONDARY
                        setPadding(0, dp(context, 4), 0, dp(context, 4))
                    })
                }
                stacks.forEach { st ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = fieldMargins(context, topDp = 6)
                    }
                    row.addView(TextView(context).apply {
                        text = "${st.title} (${st.steps.size} steps)"
                        tag = AppearanceController.ROLE_TEXT_PRIMARY
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    row.addView(secondaryButton(context, "Run") {
                        sheet.dismiss()
                        runGuidedStackTimer(context, repo, st, onChanged)
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 44))
                    })
                    row.addView(iconActionBtn(context, "×", context.getString(R.string.btn_delete), isDanger = true) {
                        repo.deleteHabitStack(st.id)
                        renderStacks()
                        onChanged()
                        sheetSnackbar(sheet, root, "Stack removed") {
                            repo.saveHabitStack(st)
                            renderStacks()
                            onChanged()
                        }
                    })
                    stacksList.addView(row)
                }
                AppearanceController.applyToBottomSheet(sheet, prefs)
            }
            val newStackTitle = styledInput(context, "New stack name (uses active habits)", scrollParent = scroll)
            val createStackAction = {
                val active = repo.habits().filter { !it.archived }.take(6)
                val title = newStackTitle.text.toString().trim()
                if (title.isEmpty()) {
                    sheetSnackbar(sheet, root, "Enter a stack name first")
                } else if (active.isEmpty()) {
                    sheetSnackbar(sheet, root, "Create an active habit first")
                } else {
                    repo.saveHabitStack(
                        HabitStack(
                            id = "stack-${System.currentTimeMillis()}",
                            title = title,
                            steps = active.mapIndexed { i, h -> HabitStackStep(h.id, 180, i) }
                        )
                    )
                    newStackTitle.setText("")
                    newStackTitle.hapticConfirm()
                    renderStacks()
                    onChanged()
                    sheetSnackbar(sheet, root, "Habit stack created")
                }
            }
            onImeSubmit(newStackTitle) { createStackAction() }
            stacksCard.addView(newStackTitle)
            stacksCard.addView(primaryButton(context, "Create stack") { createStackAction() })
            renderStacks()
            root.addView(stacksCard)

            // Milestone badges
            val badgeCard = sectionCard(context)
            badgeCard.addView(label(context, "Milestone badges", topDp = 0))
            xp.badges.forEach { b ->
                badgeCard.addView(TextView(context).apply {
                    text = "${if (b.unlocked) "✓" else "○"} ${b.label}: ${b.description}"
                    textSize = 12.5f
                    tag = if (b.unlocked) AppearanceController.ROLE_TEXT_PRIMARY else AppearanceController.ROLE_TEXT_SECONDARY
                    setPadding(0, dp(context, 3), 0, dp(context, 3))
                })
            }
            root.addView(badgeCard)

            root.addView(secondaryButton(context, "Export habits CSV") {
                val csv = GrowthEngines.exportHabitsToCsv(repo.habits(), todayIso, settings)
                shareText(context, "Ironclax Habits CSV", csv)
            })
        }
    }

    private fun runGuidedStackTimer(
        context: Context,
        repo: SelfImprovementRepository,
        stack: HabitStack,
        onChanged: () -> Unit
    ) {
        if (stack.steps.isEmpty()) return
        var idx = 0
        var timer: CountDownTimer? = null
        val habitsById = repo.habits().associateBy { it.id }

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val p = dp(context, 20)
            setPadding(p, p, p, p)
        }
        val titleView = TextView(context).apply { textSize = 18f; setTypeface(typeface, Typeface.BOLD) }
        val clockView = TextView(context).apply { textSize = 36f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setPadding(0, dp(context, 12), 0, dp(context, 12)) }
        box.addView(titleView)
        box.addView(clockView)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(stack.title)
            .setView(box)
            .setNegativeButton(R.string.btn_close) { _, _ -> timer?.cancel() }
            .setPositiveButton("Done & next", null)
            .create()

        dialog.setOnDismissListener { timer?.cancel() }

        fun showStep() {
            timer?.cancel()
            val step = stack.steps.getOrNull(idx) ?: return
            titleView.text = "${idx + 1}/${stack.steps.size}  ${habitsById[step.habitId]?.title ?: "Step"}"
            timer = object : CountDownTimer(step.durationSeconds * 1000L, 1000L) {
                override fun onTick(ms: Long) {
                    val s = (ms / 1000L).toInt()
                    clockView.text = String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
                }
                override fun onFinish() { clockView.text = "00:00" }
            }.start()
        }

        dialog.setOnShowListener {
            showStep()
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val step = stack.steps.getOrNull(idx)
                if (step != null) {
                    repo.upsertHabitLog(step.habitId, HabitLogEntry(repo.todayIso(), HabitLogStatus.FULL))
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                }
                idx += 1
                if (idx >= stack.steps.size) {
                    timer?.cancel()
                    dialog.dismiss()
                    Toast.makeText(context, "Habit stack complete", Toast.LENGTH_SHORT).show()
                } else {
                    showStep()
                }
            }
        }
        dialog.show()
    }

    // ------------------------------------------------------------- TASK DETAIL SHEET (LIVE SUBTASKS + PINNED FOOTER)
    fun openTaskDetailSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        initialTask: Task,
        onChanged: () -> Unit
    ) {
        fun currentTask(): Task = repo.tasks().firstOrNull { it.id == initialTask.id } ?: initialTask
        var saveTaskAction: (() -> Unit)? = null

        showThemedSheet(
            context = context,
            prefs = prefs,
            title = currentTask().title,
            footerBuilder = { footer, sheet ->
                if (repo.tasks().any { it.id == initialTask.id }) {
                    footer.addView(dangerButton(context, context.getString(R.string.btn_delete), weight = 1f) {
                        val tree = repo.collectTaskTree(initialTask.id)
                        val childCount = (tree.size - 1).coerceAtLeast(0)
                        val performDelete = {
                            repo.removeTaskWithChildren(initialTask.id)
                            onChanged()
                            sheet.dismiss()
                            Toast.makeText(context, R.string.task_deleted_toast, Toast.LENGTH_SHORT).show()
                        }
                        if (childCount > 0) {
                            confirmDeleteDialog(
                                context,
                                context.getString(R.string.confirm_delete_title, currentTask().title),
                                context.getString(R.string.confirm_delete_task_children, childCount),
                                performDelete
                            )
                        } else {
                            performDelete()
                        }
                    })
                    footer.addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 10), 1) })
                }
                footer.addView(primaryButton(context, context.getString(R.string.task_save_action), weight = 1.4f) {
                    saveTaskAction?.invoke()
                })
            }
        ) { root, sheet, setSheetTitle, scroll ->
            val task = currentTask()
            val allTasksInit = repo.tasks()
            val blockers = GrowthEngines.getUnresolvedBlockers(task, allTasksInit)

            if (blockers.isNotEmpty()) {
                root.addView(TextView(context).apply {
                    text = "Blocked by ${blockers.joinToString(", ") { it.title }}"
                    setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.warning))
                    textSize = 13f
                    setPadding(0, 0, 0, dp(context, 8))
                })
            }

            val titleInput = styledInput(context, context.getString(R.string.task_title_hint), task.title, scrollParent = scroll)
            root.addView(titleInput)

            // Schedule card with live quick snooze
            var dueDate = task.dueDate
            var startDate = task.startDate
            var tbStart = task.timeBlockStart
            var tbEnd = task.timeBlockEnd
            var reminderAt = task.reminderAtIso

            val scheduleCard = sectionCard(context)
            scheduleCard.addView(label(context, context.getString(R.string.task_section_schedule), topDp = 0))
            val dueBtn = secondaryButton(context, dueDate.ifBlank { context.getString(R.string.task_due_date_label) }) {}
            dueBtn.setOnClickListener {
                pickIsoDate(context, dueDate) { d -> dueDate = d; dueBtn.text = d }
            }
            val startBtn = secondaryButton(context, startDate.ifBlank { context.getString(R.string.task_start_date_label) }) {}
            startBtn.setOnClickListener {
                pickIsoDate(context, startDate) { d -> startDate = d; startBtn.text = d }
            }
            val tbStartBtn = secondaryButton(context, tbStart.ifBlank { context.getString(R.string.task_time_block_start) }) {}
            tbStartBtn.setOnClickListener {
                pickTimeHm(context, tbStart, 9) { t -> tbStart = t; tbStartBtn.text = t }
            }
            val tbEndBtn = secondaryButton(context, tbEnd.ifBlank { context.getString(R.string.task_time_block_end) }) {}
            tbEndBtn.setOnClickListener {
                pickTimeHm(context, tbEnd, 10) { t -> tbEnd = t; tbEndBtn.text = t }
            }
            val estInput = styledInput(
                context,
                "Estimate (mins)",
                if (task.estimatedMinutes > 0) task.estimatedMinutes.toString() else "",
                inputTypeFlags = InputType.TYPE_CLASS_NUMBER,
                scrollParent = scroll
            )
            scheduleCard.addView(pickerPairRow(context, dueBtn, startBtn))
            scheduleCard.addView(pickerPairRow(context, tbStartBtn, tbEndBtn))
            scheduleCard.addView(estInput)

            val snoozeToday = secondaryButton(context, context.getString(R.string.task_tomorrow), weight = 1f) {
                val nextDate = GrowthEngines.addDaysIso(repo.todayIso(), 1)
                dueDate = nextDate
                dueBtn.text = nextDate
                val cur = currentTask()
                if (repo.tasks().any { it.id == cur.id }) {
                    repo.saveTask(cur.copy(dueDate = nextDate, isInbox = false))
                    onChanged()
                }
                root.hapticConfirm()
                sheetSnackbar(sheet, root, context.getString(R.string.task_snoozed_fmt, nextDate))
            }
            val snoozeWeek = secondaryButton(context, context.getString(R.string.task_snooze_next_week), weight = 1f) {
                val nextDate = GrowthEngines.addDaysIso(repo.todayIso(), 7)
                dueDate = nextDate
                dueBtn.text = nextDate
                val cur = currentTask()
                if (repo.tasks().any { it.id == cur.id }) {
                    repo.saveTask(cur.copy(dueDate = nextDate, isInbox = false))
                    onChanged()
                }
                root.hapticConfirm()
                sheetSnackbar(sheet, root, context.getString(R.string.task_snoozed_fmt, nextDate))
            }
            scheduleCard.addView(buttonRow(context, snoozeToday, snoozeWeek))
            root.addView(scheduleCard)

            // Reminder switch row card
            val remCard = sectionCard(context)
            val remLabel = TextView(context).apply {
                text = reminderAt.ifBlank { context.getString(R.string.task_reminder_pick) }
                tag = AppearanceController.ROLE_TEXT_SECONDARY
                textSize = 12.5f
            }
            val remSwitch = MaterialSwitch(context).apply {
                text = context.getString(R.string.task_reminder_switch)
                isChecked = reminderAt.isNotBlank()
                minimumHeight = dp(context, 48)
            }
            remSwitch.setOnCheckedChangeListener { _, checked ->
                if (checked && reminderAt.isBlank()) {
                    pickDateTimeIso(context, dueDate) { dt ->
                        reminderAt = dt
                        remLabel.text = dt
                    }
                } else if (!checked) {
                    reminderAt = ""
                    remLabel.text = context.getString(R.string.task_reminder_pick)
                }
            }
            remCard.addView(remSwitch)
            remCard.addView(remLabel.apply {
                setPadding(0, dp(context, 2), 0, 0)
                setOnClickListener {
                    pickDateTimeIso(context, reminderAt.ifBlank { dueDate }) { dt ->
                        reminderAt = dt
                        remSwitch.isChecked = true
                        remLabel.text = dt
                    }
                }
            })
            root.addView(remCard)

            // Details card
            val detailsCard = sectionCard(context)
            detailsCard.addView(label(context, context.getString(R.string.task_section_details), topDp = 0))
            val tagsInput = styledInput(context, "Tags (comma-separated)", task.tags.joinToString(", "), scrollParent = scroll)
            val contextInput = styledInput(context, "Context (@desk, @phone)", task.contextTag, scrollParent = scroll)
            val notesInput = styledInput(context, "Task notes", RichNoteHtml.toPlainText(task.notesHtml), singleLine = false, scrollParent = scroll)
            val inboxSwitch = MaterialSwitch(context).apply {
                text = "Keep in Inbox"
                isChecked = task.isInbox
                minimumHeight = dp(context, 48)
                layoutParams = fieldMargins(context, topDp = 8)
            }
            detailsCard.addView(tagsInput)
            detailsCard.addView(contextInput)
            detailsCard.addView(notesInput)
            detailsCard.addView(inboxSwitch)
            root.addView(detailsCard)

            // Nested Subtasks card — stays open on Enter, clears & refocuses, inline rename, reorder, promote, undo delete
            val subCard = sectionCard(context)
            val subHeader = label(context, "", topDp = 0)
            val subList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            subCard.addView(subHeader)
            subCard.addView(subList)

            lateinit var renderSubtasks: () -> Unit
            renderSubtasks = {
                val all = repo.tasks()
                val subProg = GrowthEngines.getSubtaskProgress(all, initialTask.id)
                val children = GrowthEngines.getChildTasks(all, initialTask.id).sortedBy { it.sortOrder }
                subHeader.text = "${context.getString(R.string.task_section_subtasks)} (${subProg.done}/${subProg.total})"
                subList.removeAllViews()
                children.forEachIndexed { idx, child ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    row.addView(CheckBox(context).apply {
                        isChecked = child.done
                        minimumWidth = dp(context, 44)
                        minimumHeight = dp(context, 44)
                        setOnClickListener {
                            hapticConfirm()
                            repo.setTaskDone(child.id, isChecked)
                            renderSubtasks()
                            onChanged()
                        }
                    })
                    row.addView(TextView(context).apply {
                        text = child.title
                        textSize = 14f
                        tag = if (child.done) AppearanceController.ROLE_TEXT_SECONDARY else AppearanceController.ROLE_TEXT_PRIMARY
                        if (child.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        setPadding(dp(context, 2), dp(context, 8), dp(context, 4), dp(context, 8))
                        setOnClickListener {
                            openInlineRenameDialog(context, context.getString(R.string.subtask_rename_title), child.title) { next ->
                                repo.renameTask(child.id, next)
                                renderSubtasks()
                                onChanged()
                            }
                        }
                    })
                    if (idx > 0) {
                        row.addView(iconActionBtn(context, "↑", context.getString(R.string.action_move_up)) {
                            row.hapticTick()
                            val ids = children.map { c -> c.id }.toMutableList()
                            java.util.Collections.swap(ids, idx, idx - 1)
                            repo.reorderSubtasks(initialTask.id, ids)
                            renderSubtasks()
                            onChanged()
                        })
                    }
                    if (idx < children.lastIndex) {
                        row.addView(iconActionBtn(context, "↓", context.getString(R.string.action_move_down)) {
                            row.hapticTick()
                            val ids = children.map { c -> c.id }.toMutableList()
                            java.util.Collections.swap(ids, idx, idx + 1)
                            repo.reorderSubtasks(initialTask.id, ids)
                            renderSubtasks()
                            onChanged()
                        })
                    }
                    row.addView(iconActionBtn(context, "↗", context.getString(R.string.subtask_promote_btn)) {
                        row.hapticConfirm()
                        repo.promoteSubtaskToStandalone(child.id)
                        renderSubtasks()
                        onChanged()
                        sheetSnackbar(sheet, root, context.getString(R.string.subtask_promoted_toast))
                    })
                    row.addView(iconActionBtn(context, "×", context.getString(R.string.btn_delete), isDanger = true) {
                        row.hapticTick()
                        val removedTree = repo.removeTaskWithChildren(child.id)
                        renderSubtasks()
                        onChanged()
                        sheetSnackbar(sheet, root, context.getString(R.string.subtask_deleted_toast)) {
                            repo.restoreTasks(removedTree)
                            renderSubtasks()
                            onChanged()
                        }
                    })
                    subList.addView(row)
                }
                AppearanceController.applyToBottomSheet(sheet, prefs)
            }

            val addSubRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = fieldMargins(context, topDp = 8)
            }
            val newSubInput = styledInput(context, context.getString(R.string.subtask_add_hint), scrollParent = scroll).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val addSubtaskNow = {
                val t = newSubInput.text.toString().trim()
                if (t.isNotEmpty()) {
                    val cur = currentTask()
                    if (repo.tasks().none { it.id == cur.id }) repo.saveTask(cur)
                    val existingCount = GrowthEngines.getChildTasks(repo.tasks(), cur.id).size
                    repo.saveTask(
                        Task(
                            id = UUID.randomUUID().toString(),
                            title = t,
                            priority = TaskPriorities.MEDIUM,
                            dueTime = "",
                            done = false,
                            parentTaskId = cur.id,
                            category = cur.category,
                            sortOrder = existingCount
                        )
                    )
                    newSubInput.setText("")
                    newSubInput.requestFocus()
                    newSubInput.hapticConfirm()
                    renderSubtasks()
                    onChanged()
                    scrollViewToFocus(scroll, newSubInput)
                }
            }
            onImeSubmit(newSubInput) { addSubtaskNow() }
            val addSubBtn = secondaryButton(context, context.getString(R.string.goal_add_ms_btn)) {
                addSubtaskNow()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 48)).apply {
                    marginStart = dp(context, 8)
                }
            }
            addSubRow.addView(newSubInput)
            addSubRow.addView(addSubBtn)
            subCard.addView(addSubRow)
            renderSubtasks()
            root.addView(subCard)

            // Collapsible Advanced Details
            val advCard = sectionCard(context, topDp = 6).apply { visibility = View.GONE }
            val recSpinner = styledSpinner(
                context,
                TaskRecurrence.ALL.map(::formatEnumLabel),
                TaskRecurrence.ALL.indexOf(task.recurrenceRule.ifBlank { task.recurrence }).coerceAtLeast(0)
            )
            val energySpinner = styledSpinner(
                context,
                TaskEnergyLevels.ALL.map(::formatEnumLabel),
                TaskEnergyLevels.ALL.indexOf(task.energyLevel).coerceAtLeast(0)
            )
            val quadSpinner = styledSpinner(
                context,
                EisenhowerQuadrants.ALL.map(::formatEnumLabel),
                EisenhowerQuadrants.ALL.indexOf(task.eisenhowerQuadrant).coerceAtLeast(0)
            )
            val linkUrlInput = styledInput(
                context,
                "Add URL link (https://...)",
                inputTypeFlags = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
                scrollParent = scroll
            )
            advCard.addView(label(context, "Repeat", topDp = 0))
            advCard.addView(recSpinner)
            advCard.addView(label(context, "Energy"))
            advCard.addView(energySpinner)
            advCard.addView(label(context, "Eisenhower quadrant"))
            advCard.addView(quadSpinner)
            advCard.addView(linkUrlInput)

            root.addView(textButton(context, context.getString(R.string.task_advanced_toggle)) {
                advCard.visibility = if (advCard.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            })
            root.addView(advCard)

            saveTaskAction = {
                val cur = currentTask()
                val extraUrl = linkUrlInput.text.toString().trim()
                val nextLinks = if (GrowthEngines.isSafeHttpUrl(extraUrl)) cur.links + TaskLink(extraUrl, extraUrl) else cur.links
                val updated = cur.copy(
                    title = titleInput.text.toString().trim().ifEmpty { cur.title },
                    dueDate = dueDate,
                    startDate = startDate,
                    timeBlockStart = tbStart,
                    timeBlockEnd = tbEnd,
                    estimatedMinutes = estInput.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
                    reminderAtIso = if (remSwitch.isChecked) reminderAt else "",
                    tags = tagsInput.text.toString().split(",").map { it.trim().lowercase().removePrefix("#") }.filter { it.isNotEmpty() }.distinct().take(8),
                    contextTag = contextInput.text.toString().trim().take(24),
                    notesHtml = RichNoteHtml.ensureHtml(notesInput.text.toString()),
                    links = nextLinks,
                    recurrenceRule = TaskRecurrence.ALL.getOrElse(recSpinner.selectedItemPosition) { TaskRecurrence.NONE },
                    recurrence = TaskRecurrence.ALL.getOrElse(recSpinner.selectedItemPosition) { TaskRecurrence.NONE },
                    energyLevel = TaskEnergyLevels.ALL.getOrElse(energySpinner.selectedItemPosition) { TaskEnergyLevels.NONE },
                    eisenhowerQuadrant = EisenhowerQuadrants.ALL.getOrElse(quadSpinner.selectedItemPosition) { EisenhowerQuadrants.AUTO },
                    isInbox = inboxSwitch.isChecked
                )
                repo.saveTask(updated)
                FocusReminderScheduler.scheduleTaskReminder(context, updated)
                setSheetTitle(updated.title)
                onChanged()
                root.hapticConfirm()
                sheet.dismiss()
            }
        }
    }

    fun openQuickAddTaskDialog(
        context: Context,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        val input = styledInput(context, context.getString(R.string.growth_quick_add_hint))
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(context, 18)
            setPadding(p, dp(context, 8), p, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tasks_quick_add_btn)
            .setView(container)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.goal_add_ms_btn) { _, _ ->
                val parsed = GrowthEngines.parseQuickAddTask(input.text.toString(), repo.todayIso())
                if (parsed.title.isNotEmpty()) {
                    repo.saveTask(
                        Task(
                            id = UUID.randomUUID().toString(),
                            title = parsed.title,
                            priority = parsed.priority.ifEmpty { TaskPriorities.MEDIUM },
                            dueTime = parsed.dueTime,
                            dueDate = parsed.dueDate,
                            done = false,
                            tags = parsed.tags,
                            contextTag = parsed.contextTag,
                            estimatedMinutes = parsed.estimatedMinutes,
                            energyLevel = parsed.energyLevel.ifEmpty { TaskEnergyLevels.NONE },
                            category = parsed.tags.firstOrNull() ?: "Focus"
                        )
                    )
                    onChanged()
                }
            }
            .show()
    }

    fun openTaskToolsSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        showThemedSheet(context, prefs, context.getString(R.string.tasks_views_tools_btn)) { root, sheet, _, scroll ->
            val rollCard = sectionCard(context, topDp = 4)
            rollCard.addView(label(context, context.getString(R.string.growth_tools_rollover), topDp = 0))
            val rolloverSwitch = MaterialSwitch(context).apply {
                text = "Auto-rollover overdue tasks to today"
                isChecked = repo.autoRolloverOverdue
                minimumHeight = dp(context, 48)
            }
            rolloverSwitch.setOnCheckedChangeListener { _, checked -> repo.autoRolloverOverdue = checked }
            rollCard.addView(rolloverSwitch)
            rollCard.addView(secondaryButton(context, "Roll over overdue now") {
                val count = repo.runAutoRolloverOverdue()
                sheetSnackbar(sheet, root, "Rolled over $count task(s)")
                onChanged()
            })
            root.addView(rollCard)

            val todayIso = repo.todayIso()
            val open = repo.tasks(TaskFilters.ACTIVE).filter { it.parentTaskId.isEmpty() }
            val byQuad = open.groupBy { GrowthEngines.resolveEisenhowerQuadrant(it, todayIso) }
            val matrixCard = sectionCard(context)
            matrixCard.addView(label(context, context.getString(R.string.growth_tools_matrix), topDp = 0))

            fun quadTile(title: String, count: Int): LinearLayout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                tag = AppearanceController.ROLE_PILL
                val p = dp(context, 12)
                setPadding(p, p, p, p)
                addView(TextView(context).apply {
                    text = count.toString()
                    textSize = 22f
                    setTypeface(typeface, Typeface.BOLD)
                    tag = AppearanceController.ROLE_TEXT_PRIMARY
                })
                addView(TextView(context).apply {
                    text = title
                    textSize = 12f
                    tag = AppearanceController.ROLE_TEXT_SECONDARY
                })
            }
            val row1 = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = fieldMargins(context, topDp = 8)
                addView(quadTile("Do first", byQuad[EisenhowerQuadrants.DO]?.size ?: 0), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1) })
                addView(quadTile("Schedule", byQuad[EisenhowerQuadrants.SCHEDULE]?.size ?: 0), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            val row2 = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = fieldMargins(context, topDp = 8)
                addView(quadTile("Delegate", byQuad[EisenhowerQuadrants.DELEGATE]?.size ?: 0), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1) })
                addView(quadTile("Later", byQuad[EisenhowerQuadrants.ELIMINATE]?.size ?: 0), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            matrixCard.addView(row1)
            matrixCard.addView(row2)
            root.addView(matrixCard)

            val filterCard = sectionCard(context)
            filterCard.addView(label(context, context.getString(R.string.growth_tools_filters), topDp = 0))
            val filterName = styledInput(context, "Filter name (e.g. High energy)", scrollParent = scroll)
            val saveFilterAction = {
                val nm = filterName.text.toString().trim().ifEmpty { "High Priority" }
                repo.saveSmartTaskFilter(SmartTaskFilter(UUID.randomUUID().toString(), nm, SmartTaskFilterCriteria(priority = TaskPriorities.HIGH)))
                filterName.setText("")
                filterName.hapticConfirm()
                onChanged()
                sheetSnackbar(sheet, root, "Saved filter \"$nm\"")
            }
            onImeSubmit(filterName) { saveFilterAction() }
            filterCard.addView(filterName)
            filterCard.addView(secondaryButton(context, "Save high-priority filter") { saveFilterAction() })
            root.addView(filterCard)

            val tplCard = sectionCard(context)
            tplCard.addView(label(context, context.getString(R.string.growth_tools_templates), topDp = 0))
            val tplName = styledInput(context, "Template name (e.g. Weekly review)", scrollParent = scroll)
            val tplSubs = styledInput(context, "Subtasks (comma-separated)", scrollParent = scroll)
            tplName.imeOptions = EditorInfo.IME_ACTION_NEXT
            val saveTplAction = {
                val nm = tplName.text.toString().trim()
                if (nm.isEmpty()) {
                    sheetSnackbar(sheet, root, "Enter a template name first")
                } else {
                    val subs = tplSubs.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    repo.saveTaskTemplate(TaskTemplate(UUID.randomUUID().toString(), nm, nm, subtaskTitles = subs))
                    val pid = UUID.randomUUID().toString()
                    repo.saveTask(Task(id = pid, title = nm, priority = TaskPriorities.MEDIUM, dueTime = "", dueDate = todayIso, done = false))
                    subs.forEachIndexed { idx, subTitle ->
                        repo.saveTask(Task(id = UUID.randomUUID().toString(), title = subTitle, priority = TaskPriorities.MEDIUM, dueTime = "", done = false, parentTaskId = pid, sortOrder = idx))
                    }
                    tplName.setText("")
                    tplSubs.setText("")
                    tplName.hapticConfirm()
                    onChanged()
                    sheetSnackbar(sheet, root, "Created task from template \"$nm\"")
                }
            }
            onImeSubmit(tplSubs) { saveTplAction() }
            tplCard.addView(tplName)
            tplCard.addView(tplSubs)
            tplCard.addView(primaryButton(context, "Save & use template") { saveTplAction() })
            root.addView(tplCard)
        }
    }

    // ------------------------------------------------------------- GOAL DETAIL, BLUEPRINTS & SHARE CARD
    fun openGoalDetailSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        initialGoal: Goal,
        onChanged: () -> Unit
    ) {
        val todayIso = repo.todayIso()
        fun currentGoal(): Goal = repo.goals().firstOrNull { it.id == initialGoal.id } ?: initialGoal
        var saveGoalAction: (() -> Unit)? = null

        showThemedSheet(
            context = context,
            prefs = prefs,
            title = currentGoal().title,
            footerBuilder = { footer, sheet ->
                footer.addView(dangerButton(context, context.getString(R.string.btn_delete), weight = 1f) {
                    val g = currentGoal()
                    val performDelete = {
                        repo.removeGoal(g.id)
                        onChanged()
                        sheet.dismiss()
                        Toast.makeText(context, R.string.goal_deleted_toast, Toast.LENGTH_SHORT).show()
                    }
                    if (g.milestones.isNotEmpty()) {
                        confirmDeleteDialog(
                            context,
                            context.getString(R.string.confirm_delete_title, g.title),
                            context.getString(R.string.confirm_delete_goal_children, g.milestones.size),
                            performDelete
                        )
                    } else {
                        performDelete()
                    }
                })
                footer.addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 10), 1) })
                footer.addView(primaryButton(context, context.getString(R.string.goal_save_action), weight = 1.4f) {
                    saveGoalAction?.invoke()
                })
            }
        ) { root, sheet, setSheetTitle, scroll ->
            val statsCard = sectionCard(context, topDp = 4)
            val statsSummary = TextView(context).apply {
                textSize = 12.5f
                tag = AppearanceController.ROLE_TEXT_SECONDARY
            }
            fun updateGoalStats() {
                val g = currentGoal()
                val prog = GrowthEngines.getGoalCompositeProgress(g, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso, repo.habitSettings())
                val pacing = GrowthEngines.computeGoalPacing(g, prog.percent, todayIso)
                setSheetTitle("${g.title} (${prog.percent}%, $pacing)")
                statsSummary.text = "Milestones ${prog.milestonesPercent}%, Sub-goals ${prog.subGoalsPercent ?: "—"}%, Habits ${prog.linkedHabitsPercent ?: "—"}%, Tasks ${prog.linkedTasksPercent ?: "—"}%"
            }
            val g0 = currentGoal()
            val statusSpinner = styledSpinner(context, GoalStatuses.ALL.map(::formatEnumLabel), GoalStatuses.ALL.indexOf(g0.status).coerceAtLeast(0))
            val horizonSpinner = styledSpinner(context, GoalHorizons.ALL.map(::formatEnumLabel), GoalHorizons.ALL.indexOf(g0.horizon).coerceAtLeast(0))
            val rewardInput = styledInput(context, "Reward when completed", g0.rewardNote, scrollParent = scroll)
            val bannerInput = styledInput(context, "Cover banner (preset:sky or https://...)", g0.coverBanner, scrollParent = scroll)
            statsCard.addView(statsSummary)
            statsCard.addView(label(context, "Status & horizon"))
            statsCard.addView(statusSpinner)
            statsCard.addView(horizonSpinner)
            statsCard.addView(rewardInput)
            statsCard.addView(bannerInput)
            root.addView(statsCard)

            // Key results & milestones (stays open live on add/toggle!)
            val krCard = sectionCard(context)
            krCard.addView(label(context, "Key results & milestones", topDp = 0))
            val krList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            krCard.addView(krList)

            lateinit var renderMilestones: () -> Unit
            renderMilestones = {
                val g = currentGoal()
                krList.removeAllViews()
                g.milestones.forEach { ms ->
                    krList.addView(CheckBox(context).apply {
                        val suffix = if (ms.kind == "key_result") " (${ms.currentValue.toInt()}/${ms.targetValue.toInt()})" else ""
                        text = "${ms.title}$suffix"
                        isChecked = ms.done
                        minimumHeight = dp(context, 44)
                        if (ms.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                        setOnClickListener {
                            hapticConfirm()
                            repo.toggleMilestone(g.id, ms.id)
                            renderMilestones()
                            updateGoalStats()
                            onChanged()
                        }
                    })
                }
                AppearanceController.applyToBottomSheet(sheet, prefs)
            }

            val krTitle = styledInput(context, "Key result title", scrollParent = scroll)
            val krTarget = styledInput(context, "Target value (e.g. 20)", inputTypeFlags = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, scrollParent = scroll)
            krTitle.imeOptions = EditorInfo.IME_ACTION_NEXT
            val addKrAction = {
                val t = krTitle.text.toString().trim()
                val tgt = krTarget.text.toString().toDoubleOrNull()?.coerceAtLeast(1.0) ?: 10.0
                if (t.isNotEmpty()) {
                    val g = currentGoal()
                    val ms = Milestone(UUID.randomUUID().toString(), t, false, weight = 1, kind = "key_result", currentValue = 0.0, targetValue = tgt, unit = "units")
                    repo.saveGoal(g.copy(milestones = g.milestones + ms))
                    krTitle.setText("")
                    krTarget.setText("")
                    krTitle.requestFocus()
                    krTitle.hapticConfirm()
                    renderMilestones()
                    updateGoalStats()
                    onChanged()
                    scrollViewToFocus(scroll, krTitle)
                }
            }
            onImeSubmit(krTitle) { addKrAction() }
            onImeSubmit(krTarget) { addKrAction() }
            krCard.addView(krTitle)
            krCard.addView(krTarget)
            krCard.addView(secondaryButton(context, "Add key result") { addKrAction() })
            renderMilestones()
            root.addView(krCard)

            // Weekly check-in (updates live in place!)
            val ciCard = sectionCard(context)
            ciCard.addView(label(context, "Weekly check-in", topDp = 0))
            val ciList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            ciCard.addView(ciList)

            fun renderCheckIns() {
                val g = currentGoal()
                ciList.removeAllViews()
                g.weeklyCheckIns.take(4).forEach { ci ->
                    ciList.addView(TextView(context).apply {
                        text = "${ci.date} (${ci.confidence}/10) ${ci.note}".trim()
                        textSize = 12f
                        tag = AppearanceController.ROLE_TEXT_SECONDARY
                        setPadding(0, dp(context, 3), 0, dp(context, 3))
                    })
                }
                AppearanceController.applyToBottomSheet(sheet, prefs)
            }
            val ciConf = styledInput(context, "Confidence (1-10)", "7", inputTypeFlags = InputType.TYPE_CLASS_NUMBER, scrollParent = scroll)
            val ciNote = styledInput(context, "Reflection note", singleLine = false, scrollParent = scroll)
            ciCard.addView(ciConf)
            ciCard.addView(ciNote)
            ciCard.addView(secondaryButton(context, "Log check-in") {
                val g = currentGoal()
                val prog = GrowthEngines.getGoalCompositeProgress(g, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso, repo.habitSettings())
                val conf = ciConf.text.toString().toIntOrNull()?.coerceIn(1, 10) ?: 7
                val noteText = ciNote.text.toString().trim()
                val ci = GoalWeeklyCheckIn(todayIso, conf, prog.percent, noteText)
                val act = (listOf(GoalActivityEntry(todayIso, "Weekly check-in ($conf/10)")) + g.activityLog).take(40)
                repo.saveGoal(g.copy(weeklyCheckIns = (listOf(ci) + g.weeklyCheckIns).take(24), activityLog = act))
                ciNote.setText("")
                root.hapticConfirm()
                renderCheckIns()
                onChanged()
                sheetSnackbar(sheet, root, "Check-in logged ($conf/10)")
            })
            renderCheckIns()
            root.addView(ciCard)

            // Collapsible WOOP plan
            val woopCard = sectionCard(context, topDp = 6).apply { visibility = View.GONE }
            val wWish = styledInput(context, "Wish", g0.woop?.wish.orEmpty(), scrollParent = scroll)
            val wOut = styledInput(context, "Outcome", g0.woop?.outcome.orEmpty(), scrollParent = scroll)
            val wObs = styledInput(context, "Obstacle", g0.woop?.obstacle.orEmpty(), scrollParent = scroll)
            val wIf = styledInput(context, "If-Then plan", g0.woop?.ifThenPlan.orEmpty(), scrollParent = scroll)
            woopCard.addView(wWish)
            woopCard.addView(wOut)
            woopCard.addView(wObs)
            woopCard.addView(wIf)
            root.addView(textButton(context, "WOOP framework") {
                woopCard.visibility = if (woopCard.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            })
            root.addView(woopCard)

            val northStarBtn = secondaryButton(context, if (repo.northStarGoalIds().contains(g0.id)) "Unpin star" else "North star", weight = 1f) {}
            northStarBtn.setOnClickListener {
                val pinned = repo.toggleNorthStarGoal(initialGoal.id)
                northStarBtn.text = if (pinned) "Unpin star" else "North star"
                it.hapticConfirm()
                onChanged()
                sheetSnackbar(sheet, root, if (pinned) "Pinned to North Star goals" else "Removed from North Star goals")
            }
            root.addView(
                buttonRow(
                    context,
                    northStarBtn,
                    secondaryButton(context, "Markdown", weight = 1f) {
                        val g = currentGoal()
                        val md = GrowthEngines.exportGoalToMarkdown(g, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso)
                        shareText(context, g.title, md)
                    },
                    secondaryButton(context, "Share card", weight = 1f) {
                        val g = currentGoal()
                        val prog = GrowthEngines.getGoalCompositeProgress(g, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso, repo.habitSettings())
                        val pacing = GrowthEngines.computeGoalPacing(g, prog.percent, todayIso)
                        shareGoalSummaryCard(context, g, prog.percent, pacing, todayIso)
                    }
                )
            )

            updateGoalStats()

            saveGoalAction = {
                val g = currentGoal()
                val nextStatus = GoalStatuses.ALL.getOrElse(statusSpinner.selectedItemPosition) { GoalStatuses.ACTIVE }
                val updated = g.copy(
                    status = nextStatus,
                    horizon = GoalHorizons.ALL.getOrElse(horizonSpinner.selectedItemPosition) { GoalHorizons.QUARTERLY },
                    coverBanner = GrowthEngines.sanitizeCoverBanner(bannerInput.text.toString()),
                    rewardNote = rewardInput.text.toString().trim(),
                    woop = GoalWoop(wWish.text.toString(), wOut.text.toString(), wObs.text.toString(), wIf.text.toString()),
                    activityLog = (listOf(GoalActivityEntry(todayIso, "Updated goal details")) + g.activityLog).take(40)
                )
                repo.saveGoal(updated)
                onChanged()
                root.hapticConfirm()
                sheet.dismiss()
                if (nextStatus == GoalStatuses.COMPLETED) {
                    MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.growth_goal_complete_title)
                        .setMessage("${g.title}\n${if (updated.rewardNote.isNotBlank()) "Reward: ${updated.rewardNote}" else ""}")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    fun openGoalBlueprintsSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        showThemedSheet(context, prefs, "Goal blueprints & templates") { root, sheet, _, _ ->
            val all = GrowthEngines.BUILT_IN_GOAL_BLUEPRINTS + repo.goalTemplates()
            all.forEach { bp ->
                root.addView(secondaryButton(context, "${bp.name} (${formatEnumLabel(bp.horizon)})") {
                    repo.saveGoal(
                        Goal(
                            id = UUID.randomUUID().toString(),
                            title = bp.name,
                            category = bp.category,
                            targetDate = "",
                            why = bp.whyItMatters,
                            milestones = bp.milestoneTitles.map { Milestone(UUID.randomUUID().toString(), it, false) },
                            horizon = bp.horizon,
                            coverBanner = bp.coverBanner,
                            accentColor = bp.accentColor,
                            woop = bp.woop,
                            autoRollup = GoalAutoRollupConfig(true, true, 0),
                            activityLog = listOf(GoalActivityEntry(repo.todayIso(), "Created from blueprint"))
                        )
                    )
                    onChanged()
                    sheet.dismiss()
                })
            }
            root.addView(textButton(context, "Export all goals JSON") {
                shareText(context, "Ironclax Goals JSON", GrowthEngines.exportGoalsToJson(repo.goals()))
            })
        }
    }

    private fun shareGoalSummaryCard(context: Context, goal: Goal, percent: Int, pacing: String, todayIso: String) {
        runCatching {
            val bmp = Bitmap.createBitmap(960, 520, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.parseColor("#0f172a"))
            paint.color = runCatching { Color.parseColor(goal.accentColor) }.getOrDefault(Color.parseColor("#0284c7"))
            canvas.drawRect(0f, 0f, 960f, 18f, paint)
            paint.color = Color.parseColor("#94a3b8")
            paint.textSize = 24f
            canvas.drawText("IRONCLAX OS  ${formatEnumLabel(goal.horizon).uppercase(Locale.getDefault())}", 60f, 96f, paint)
            paint.color = Color.WHITE
            paint.textSize = 48f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(goal.title.take(32), 60f, 174f, paint)
            paint.color = Color.parseColor("#cbd5e1")
            paint.textSize = 26f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("${goal.category}, $pacing, $todayIso", 60f, 228f, paint)
            paint.color = Color.parseColor("#1e293b")
            canvas.drawRect(60f, 286f, 900f, 324f, paint)
            paint.color = runCatching { Color.parseColor(goal.accentColor) }.getOrDefault(Color.parseColor("#0284c7"))
            canvas.drawRect(60f, 286f, 60f + (840f * percent.coerceIn(0, 100) / 100f), 324f, paint)
            paint.color = Color.WHITE
            paint.textSize = 72f
            paint.typeface = Typeface.MONOSPACE
            canvas.drawText("$percent%", 60f, 434f, paint)

            val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            val file = File(dir, "ironclax_goal_card.png")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Goal Card"))
        }.onFailure {
            shareText(context, goal.title, "${goal.title}: $percent% ($pacing), $todayIso")
        }
    }

    private fun label(context: Context, text: String, topDp: Int = 12): TextView = TextView(context).apply {
        this.text = text
        textSize = 12.5f
        setTypeface(typeface, Typeface.BOLD)
        tag = AppearanceController.ROLE_TEXT_PRIMARY
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        setPadding(0, dp(context, topDp), 0, dp(context, 2))
    }
}
