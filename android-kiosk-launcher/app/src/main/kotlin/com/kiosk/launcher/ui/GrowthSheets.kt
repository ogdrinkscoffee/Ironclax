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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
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
 * (Habits, Tasks, Goals) with rounded outlined inputs, native date/time pickers,
 * progressive disclosure, and clear primary/secondary/danger button hierarchy.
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
        else -> raw
            .replace('_', ' ')
            .trim()
            .replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
            }
    }

    private fun showThemedSheet(
        context: Context,
        prefs: KioskPreferences,
        title: String,
        contentBuilder: (LinearLayout, BottomSheetDialog) -> Unit
    ) {
        val sheet = BottomSheetDialog(context)
        val px = dp(context, 20)
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        // Pinned header (stays above ScrollView so scrolled content never clips into rounded corners)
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
        header.addView(TextView(context).apply {
            text = title
            textSize = 19f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTypeface(typeface, Typeface.BOLD)
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        outer.addView(header)
        outer.addView(View(context).apply {
            tag = AppearanceController.ROLE_DIVIDER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1))
        })

        val scroll = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxBodyPx = (resources.displayMetrics.heightPixels * 0.70f).toInt()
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
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px, dp(context, 12), px, dp(context, 24))
        }
        contentBuilder(root, sheet)
        scroll.addView(root)
        outer.addView(scroll)
        sheet.setContentView(outer)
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
        inputTypeFlags: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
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

    private fun primaryButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context).apply {
            this.text = text
            isAllCaps = false
            tag = AppearanceController.ROLE_BTN_PRIMARY
            minimumHeight = dp(context, 52)
            cornerRadius = dp(context, 26)
            textSize = 14.5f
            layoutParams = fieldMargins(context, topDp = 12)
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

    // ------------------------------------------------------------- HABIT DETAIL SHEET
    fun openHabitDetailSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        habit: Habit,
        onChanged: () -> Unit
    ) {
        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        val existingLog = GrowthEngines.getHabitLogForDate(habit, todayIso)
        val streak = GrowthEngines.computeHabitStreakWithPauses(habit, todayIso, settings)
        val strength = GrowthEngines.computeHabitStrength(habit, todayIso, settings)

        showThemedSheet(context, prefs, "${habit.title}  ${streak}d  $strength%") { root, sheet ->
            val checkInCard = sectionCard(context, topDp = 4)
            checkInCard.addView(label(context, "Today's check-in (${formatEnumLabel(HabitModes.ALL.firstOrNull { it == habit.mode } ?: "build")})", topDp = 0))
            val statusSpinner = styledSpinner(
                context,
                HabitLogStatus.ALL.map(::formatEnumLabel),
                HabitLogStatus.ALL.indexOf(existingLog?.status ?: HabitLogStatus.FULL).coerceAtLeast(0)
            )
            val valueInput = styledInput(
                context,
                "Value (${habit.targetUnit.ifBlank { "units" }})",
                existingLog?.value?.toString() ?: habit.targetValue.toString(),
                inputTypeFlags = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
            val moodItems = listOf("No mood") + HabitMoods.ALL.map(::formatEnumLabel)
            val moodSpinner = styledSpinner(
                context,
                moodItems,
                (HabitMoods.ALL.indexOf(existingLog?.mood.orEmpty()) + 1).coerceAtLeast(0)
            )
            val triggerInput = styledInput(context, "Trigger or context (optional)", existingLog?.trigger.orEmpty())
            val noteInput = styledInput(context, "Quick reflection note", existingLog?.note.orEmpty(), singleLine = false)

            checkInCard.addView(statusSpinner)
            if (habit.targetType != HabitTargetTypes.BOOLEAN) checkInCard.addView(valueInput)
            checkInCard.addView(label(context, "Mood"))
            checkInCard.addView(moodSpinner)
            checkInCard.addView(triggerInput)
            checkInCard.addView(noteInput)
            checkInCard.addView(primaryButton(context, "Save check-in") {
                val status = HabitLogStatus.ALL.getOrElse(statusSpinner.selectedItemPosition) { HabitLogStatus.FULL }
                val v = valueInput.text?.toString()?.toDoubleOrNull()
                val mood = if (moodSpinner.selectedItemPosition == 0) "" else HabitMoods.ALL.getOrElse(moodSpinner.selectedItemPosition - 1) { "" }
                repo.upsertHabitLog(
                    habit.id,
                    HabitLogEntry(todayIso, status, v, noteInput.text.toString().trim(), mood, triggerInput.text.toString().trim())
                )
                GrowthWidgets.refreshAll(context)
                onChanged()
                sheet.dismiss()
            })
            root.addView(checkInCard)

            // Utility actions row
            val quickRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = fieldMargins(context, topDp = 12)
            }
            quickRow.addView(secondaryButton(context, "Freeze today", weight = 1f) {
                repo.toggleHabitFreeze(habit.id, todayIso)
                GrowthWidgets.refreshAll(context)
                onChanged()
                sheet.dismiss()
            })
            quickRow.addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1) })
            if (habit.mode == HabitModes.QUIT) {
                quickRow.addView(dangerButton(context, "Log relapse", weight = 1f) {
                    sheet.dismiss()
                    openRelapseDialog(context, repo, habit, onChanged)
                })
                quickRow.addView(Space(context).apply { layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1) })
            }
            quickRow.addView(secondaryButton(context, if (habit.archived) "Restore" else "Archive", weight = 1f) {
                repo.saveHabit(habit.copy(archived = !habit.archived))
                GrowthWidgets.refreshAll(context)
                onChanged()
                sheet.dismiss()
            })
            root.addView(quickRow)

            // Collapsible advanced habit settings
            val advContainer = sectionCard(context, topDp = 8).apply { visibility = View.GONE }
            val advToggle = textButton(context, context.getString(R.string.task_advanced_toggle)) {}
            advToggle.setOnClickListener {
                val show = advContainer.visibility != View.VISIBLE
                advContainer.visibility = if (show) View.VISIBLE else View.GONE
            }
            root.addView(advToggle)

            val modeSpinner = styledSpinner(context, HabitModes.ALL.map(::formatEnumLabel), HabitModes.ALL.indexOf(habit.mode).coerceAtLeast(0))
            val todSpinner = styledSpinner(context, HabitTimeOfDay.ALL.map(::formatEnumLabel), HabitTimeOfDay.ALL.indexOf(habit.timeOfDay).coerceAtLeast(0))
            val schedSpinner = styledSpinner(context, HabitScheduleTypes.ALL.map(::formatEnumLabel), HabitScheduleTypes.ALL.indexOf(habit.scheduleType).coerceAtLeast(0))
            val targetTypeSpinner = styledSpinner(context, HabitTargetTypes.ALL.map(::formatEnumLabel), HabitTargetTypes.ALL.indexOf(habit.targetType).coerceAtLeast(0))
            val remindersInput = styledInput(context, "Reminder times (e.g. 08:00, 18:30)", habit.reminderTimes.joinToString(", "))
            val tagsInput = styledInput(context, "Tags (comma-separated)", habit.tags.joinToString(", "))
            val focusAutoSwitch = MaterialSwitch(context).apply {
                text = "Auto-complete after Focus session"
                isChecked = habit.autoCompleteOnFocus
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
            advContainer.addView(primaryButton(context, "Save settings") {
                val times = remindersInput.text.toString().split(",").map { it.trim() }.filter { Regex("^\\d{1,2}:\\d{2}$").matches(it) }.distinct().take(6)
                val tags = tagsInput.text.toString().split(",").map { it.trim().lowercase().removePrefix("#") }.filter { it.isNotEmpty() }.distinct().take(8)
                val updated = habit.copy(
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
                onChanged()
                sheet.dismiss()
            })
            root.addView(advContainer)

            root.addView(dangerButton(context, context.getString(R.string.habit_delete_btn)) {
                FocusReminderScheduler.cancelHabitReminder(context, habit.id)
                repo.removeHabit(habit.id)
                GrowthWidgets.refreshAll(context)
                onChanged()
                sheet.dismiss()
                Toast.makeText(context, R.string.habit_deleted_toast, Toast.LENGTH_SHORT).show()
            })
        }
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

        showThemedSheet(context, prefs, "Habit tools  Lv ${xp.level} (${xp.currentLevelXp}/${xp.nextLevelXp} XP)") { root, sheet ->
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
                Toast.makeText(context, "Vacation pause updated", Toast.LENGTH_SHORT).show()
            })
            root.addView(vacCard)

            // Guided habit stacks
            val stacksCard = sectionCard(context)
            stacksCard.addView(label(context, "Guided habit stacks", topDp = 0))
            val stacks = repo.habitStacks()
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
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 48))
                })
                row.addView(textButton(context, context.getString(R.string.btn_delete)) {
                    repo.deleteHabitStack(st.id)
                    sheet.dismiss()
                    onChanged()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 48))
                })
                stacksCard.addView(row)
            }
            val newStackTitle = styledInput(context, "New stack name (uses active habits)")
            stacksCard.addView(newStackTitle)
            stacksCard.addView(primaryButton(context, "Create stack") {
                val active = repo.habits().filter { !it.archived }.take(6)
                val title = newStackTitle.text.toString().trim()
                if (title.isEmpty() || active.isEmpty()) return@primaryButton
                repo.saveHabitStack(
                    HabitStack(
                        id = "stack-${System.currentTimeMillis()}",
                        title = title,
                        steps = active.mapIndexed { i, h -> HabitStackStep(h.id, 180, i) }
                    )
                )
                sheet.dismiss()
                onChanged()
            })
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

    // ------------------------------------------------------------- TASK DETAIL SHEET
    fun openTaskDetailSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        task: Task,
        onChanged: () -> Unit
    ) {
        val allTasks = repo.tasks()
        val blockers = GrowthEngines.getUnresolvedBlockers(task, allTasks)
        val subProg = GrowthEngines.getSubtaskProgress(allTasks, task.id)

        showThemedSheet(context, prefs, task.title) { root, sheet ->
            if (blockers.isNotEmpty()) {
                root.addView(TextView(context).apply {
                    text = "Blocked by ${blockers.joinToString(", ") { it.title }}"
                    setTextColor(ContextCompat.getColor(context, R.color.warning))
                    textSize = 13f
                    setPadding(0, 0, 0, dp(context, 8))
                })
            }

            val titleInput = styledInput(context, context.getString(R.string.task_title_hint), task.title)
            root.addView(titleInput)

            // Native schedule pickers card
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
                inputTypeFlags = InputType.TYPE_CLASS_NUMBER
            )
            scheduleCard.addView(pickerPairRow(context, dueBtn, startBtn))
            scheduleCard.addView(pickerPairRow(context, tbStartBtn, tbEndBtn))
            scheduleCard.addView(estInput)

            // Quick snooze row inside schedule card
            val snoozeToday = secondaryButton(context, context.getString(R.string.task_tomorrow), weight = 1f) {
                repo.saveTask(task.copy(dueDate = GrowthEngines.addDaysIso(repo.todayIso(), 1), isInbox = false))
                onChanged()
                sheet.dismiss()
            }
            val snoozeWeek = secondaryButton(context, context.getString(R.string.task_snooze_next_week), weight = 1f) {
                repo.saveTask(task.copy(dueDate = GrowthEngines.addDaysIso(repo.todayIso(), 7), isInbox = false))
                onChanged()
                sheet.dismiss()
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

            // Details card (notes, tags, context, inbox)
            val detailsCard = sectionCard(context)
            detailsCard.addView(label(context, context.getString(R.string.task_section_details), topDp = 0))
            val tagsInput = styledInput(context, "Tags (comma-separated)", task.tags.joinToString(", "))
            val contextInput = styledInput(context, "Context (@desk, @phone)", task.contextTag)
            val notesInput = styledInput(context, "Task notes", RichNoteHtml.toPlainText(task.notesHtml), singleLine = false)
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

            // Nested Subtasks card
            val subCard = sectionCard(context)
            subCard.addView(label(context, "${context.getString(R.string.task_section_subtasks)} (${subProg.done}/${subProg.total})", topDp = 0))
            val children = GrowthEngines.getChildTasks(allTasks, task.id)
            children.forEach { child ->
                subCard.addView(CheckBox(context).apply {
                    text = child.title
                    isChecked = child.done
                    minimumHeight = dp(context, 48)
                    setOnClickListener {
                        repo.setTaskDone(child.id, isChecked)
                        onChanged()
                    }
                })
            }
            val addSubRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = fieldMargins(context, topDp = 8)
            }
            val newSubInput = styledInput(context, "Add subtask").apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val addSubBtn = secondaryButton(context, context.getString(R.string.goal_add_ms_btn)) {
                val t = newSubInput.text.toString().trim()
                if (t.isNotEmpty()) {
                    if (repo.tasks().none { it.id == task.id }) repo.saveTask(task)
                    repo.saveTask(Task(id = UUID.randomUUID().toString(), title = t, priority = TaskPriorities.MEDIUM, dueTime = "", done = false, parentTaskId = task.id, category = task.category))
                    onChanged()
                    sheet.dismiss()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(context, 48)).apply {
                    marginStart = dp(context, 8)
                }
            }
            addSubRow.addView(newSubInput)
            addSubRow.addView(addSubBtn)
            subCard.addView(addSubRow)
            root.addView(subCard)

            // Collapsible Advanced Details (Recurrence, Energy, Eisenhower, URL link)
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
            val linkUrlInput = styledInput(context, "Add URL link (https://...)", inputTypeFlags = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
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

            // Primary Save + quiet Delete
            root.addView(primaryButton(context, context.getString(R.string.task_save_action)) {
                val extraUrl = linkUrlInput.text.toString().trim()
                val nextLinks = if (GrowthEngines.isSafeHttpUrl(extraUrl)) task.links + TaskLink(extraUrl, extraUrl) else task.links
                val updated = task.copy(
                    title = titleInput.text.toString().trim().ifEmpty { task.title },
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
                onChanged()
                sheet.dismiss()
            })

            if (repo.tasks().any { it.id == task.id }) {
                root.addView(dangerButton(context, context.getString(R.string.task_delete_btn)) {
                    repo.removeTask(task.id)
                    onChanged()
                    sheet.dismiss()
                    Toast.makeText(context, R.string.task_deleted_toast, Toast.LENGTH_SHORT).show()
                })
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
        showThemedSheet(context, prefs, context.getString(R.string.tasks_views_tools_btn)) { root, sheet ->
            // Overdue rollover card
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
                Toast.makeText(context, "Rolled over $count task(s)", Toast.LENGTH_SHORT).show()
                onChanged()
            })
            root.addView(rollCard)

            // 2x2 Eisenhower matrix summary grid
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

            // Smart filter creator
            val filterCard = sectionCard(context)
            filterCard.addView(label(context, context.getString(R.string.growth_tools_filters), topDp = 0))
            val filterName = styledInput(context, "Filter name (e.g. High energy)")
            filterCard.addView(filterName)
            filterCard.addView(secondaryButton(context, "Save high-priority filter") {
                val nm = filterName.text.toString().trim().ifEmpty { "High Priority" }
                repo.saveSmartTaskFilter(SmartTaskFilter(UUID.randomUUID().toString(), nm, SmartTaskFilterCriteria(priority = TaskPriorities.HIGH)))
                sheet.dismiss()
                onChanged()
            })
            root.addView(filterCard)

            // Task template creator
            val tplCard = sectionCard(context)
            tplCard.addView(label(context, context.getString(R.string.growth_tools_templates), topDp = 0))
            val tplName = styledInput(context, "Template name (e.g. Weekly review)")
            val tplSubs = styledInput(context, "Subtasks (comma-separated)")
            tplCard.addView(tplName)
            tplCard.addView(tplSubs)
            tplCard.addView(primaryButton(context, "Save & use template") {
                val nm = tplName.text.toString().trim()
                if (nm.isEmpty()) return@primaryButton
                val subs = tplSubs.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                repo.saveTaskTemplate(TaskTemplate(UUID.randomUUID().toString(), nm, nm, subtaskTitles = subs))
                val pid = UUID.randomUUID().toString()
                repo.saveTask(Task(id = pid, title = nm, priority = TaskPriorities.MEDIUM, dueTime = "", dueDate = todayIso, done = false))
                subs.forEach { repo.saveTask(Task(id = UUID.randomUUID().toString(), title = it, priority = TaskPriorities.MEDIUM, dueTime = "", done = false, parentTaskId = pid)) }
                sheet.dismiss()
                onChanged()
            })
            root.addView(tplCard)
        }
    }

    // ------------------------------------------------------------- GOAL DETAIL, BLUEPRINTS & SHARE CARD
    fun openGoalDetailSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        goal: Goal,
        onChanged: () -> Unit
    ) {
        val todayIso = repo.todayIso()
        val prog = GrowthEngines.getGoalCompositeProgress(goal, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso, repo.habitSettings())
        val pacing = GrowthEngines.computeGoalPacing(goal, prog.percent, todayIso)

        showThemedSheet(context, prefs, "${goal.title}  ${prog.percent}%  $pacing") { root, sheet ->
            val statsCard = sectionCard(context, topDp = 4)
            statsCard.addView(TextView(context).apply {
                text = "Milestones ${prog.milestonesPercent}%  Sub-goals ${prog.subGoalsPercent ?: "—"}%  Habits ${prog.linkedHabitsPercent ?: "—"}%  Tasks ${prog.linkedTasksPercent ?: "—"}%"
                textSize = 12.5f
                tag = AppearanceController.ROLE_TEXT_SECONDARY
            })
            val statusSpinner = styledSpinner(context, GoalStatuses.ALL.map(::formatEnumLabel), GoalStatuses.ALL.indexOf(goal.status).coerceAtLeast(0))
            val horizonSpinner = styledSpinner(context, GoalHorizons.ALL.map(::formatEnumLabel), GoalHorizons.ALL.indexOf(goal.horizon).coerceAtLeast(0))
            val rewardInput = styledInput(context, "Reward when completed", goal.rewardNote)
            val bannerInput = styledInput(context, "Cover banner (preset:sky or https://...)", goal.coverBanner)
            statsCard.addView(label(context, "Status & horizon"))
            statsCard.addView(statusSpinner)
            statsCard.addView(horizonSpinner)
            statsCard.addView(rewardInput)
            statsCard.addView(bannerInput)
            root.addView(statsCard)

            // Add OKR Key Result
            val krCard = sectionCard(context)
            krCard.addView(label(context, "Add numeric key result", topDp = 0))
            val krTitle = styledInput(context, "Key result title")
            val krTarget = styledInput(context, "Target value (e.g. 20)", inputTypeFlags = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            krCard.addView(krTitle)
            krCard.addView(krTarget)
            krCard.addView(secondaryButton(context, "Add key result") {
                val t = krTitle.text.toString().trim()
                val tgt = krTarget.text.toString().toDoubleOrNull()?.coerceAtLeast(1.0) ?: 10.0
                if (t.isNotEmpty()) {
                    val ms = Milestone(UUID.randomUUID().toString(), t, false, weight = 1, kind = "key_result", currentValue = 0.0, targetValue = tgt, unit = "units")
                    repo.saveGoal(goal.copy(milestones = goal.milestones + ms))
                    onChanged()
                    sheet.dismiss()
                }
            })
            root.addView(krCard)

            // Weekly check-in
            val ciCard = sectionCard(context)
            ciCard.addView(label(context, "Weekly check-in", topDp = 0))
            val ciConf = styledInput(context, "Confidence (1-10)", "7", inputTypeFlags = InputType.TYPE_CLASS_NUMBER)
            val ciNote = styledInput(context, "Reflection note", singleLine = false)
            ciCard.addView(ciConf)
            ciCard.addView(ciNote)
            ciCard.addView(secondaryButton(context, "Log check-in") {
                val conf = ciConf.text.toString().toIntOrNull()?.coerceIn(1, 10) ?: 7
                val ci = GoalWeeklyCheckIn(todayIso, conf, prog.percent, ciNote.text.toString().trim())
                val act = (listOf(GoalActivityEntry(todayIso, "Weekly check-in ($conf/10)")) + goal.activityLog).take(40)
                repo.saveGoal(goal.copy(weeklyCheckIns = (listOf(ci) + goal.weeklyCheckIns).take(24), activityLog = act))
                onChanged()
                sheet.dismiss()
            })
            root.addView(ciCard)

            // Collapsible WOOP plan
            val woopCard = sectionCard(context, topDp = 6).apply { visibility = View.GONE }
            val wWish = styledInput(context, "Wish", goal.woop?.wish.orEmpty())
            val wOut = styledInput(context, "Outcome", goal.woop?.outcome.orEmpty())
            val wObs = styledInput(context, "Obstacle", goal.woop?.obstacle.orEmpty())
            val wIf = styledInput(context, "If-Then plan", goal.woop?.ifThenPlan.orEmpty())
            woopCard.addView(wWish)
            woopCard.addView(wOut)
            woopCard.addView(wObs)
            woopCard.addView(wIf)
            root.addView(textButton(context, "WOOP framework") {
                woopCard.visibility = if (woopCard.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            })
            root.addView(woopCard)

            root.addView(primaryButton(context, context.getString(R.string.goal_save_action)) {
                val nextStatus = GoalStatuses.ALL.getOrElse(statusSpinner.selectedItemPosition) { GoalStatuses.ACTIVE }
                val updated = goal.copy(
                    status = nextStatus,
                    horizon = GoalHorizons.ALL.getOrElse(horizonSpinner.selectedItemPosition) { GoalHorizons.QUARTERLY },
                    coverBanner = GrowthEngines.sanitizeCoverBanner(bannerInput.text.toString()),
                    rewardNote = rewardInput.text.toString().trim(),
                    woop = GoalWoop(wWish.text.toString(), wOut.text.toString(), wObs.text.toString(), wIf.text.toString()),
                    activityLog = (listOf(GoalActivityEntry(todayIso, "Updated goal details")) + goal.activityLog).take(40)
                )
                repo.saveGoal(updated)
                onChanged()
                sheet.dismiss()
                if (nextStatus == GoalStatuses.COMPLETED) {
                    MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.growth_goal_complete_title)
                        .setMessage("${goal.title}\n${if (updated.rewardNote.isNotBlank()) "Reward: ${updated.rewardNote}" else ""}")
                        .setPositiveButton("OK", null)
                        .show()
                }
            })

            val row = buttonRow(
                context,
                secondaryButton(context, "North star", weight = 1f) {
                    repo.toggleNorthStarGoal(goal.id)
                    onChanged()
                    sheet.dismiss()
                },
                secondaryButton(context, "Markdown", weight = 1f) {
                    val md = GrowthEngines.exportGoalToMarkdown(goal, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso)
                    shareText(context, goal.title, md)
                },
                secondaryButton(context, "Share card", weight = 1f) {
                    shareGoalSummaryCard(context, goal, prog.percent, pacing, todayIso)
                }
            )
            root.addView(row)

            root.addView(dangerButton(context, context.getString(R.string.goal_delete_btn)) {
                repo.removeGoal(goal.id)
                onChanged()
                sheet.dismiss()
                Toast.makeText(context, R.string.goal_deleted_toast, Toast.LENGTH_SHORT).show()
            })
        }
    }

    fun openGoalBlueprintsSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        showThemedSheet(context, prefs, "Goal blueprints & templates") { root, sheet ->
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
            canvas.drawText("${goal.category}  $pacing  $todayIso", 60f, 228f, paint)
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
            shareText(context, goal.title, "${goal.title} — $percent% ($pacing) · $todayIso")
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
