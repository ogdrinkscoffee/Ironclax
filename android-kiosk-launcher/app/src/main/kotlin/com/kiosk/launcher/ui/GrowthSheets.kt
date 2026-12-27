package com.kiosk.launcher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.EisenhowerQuadrants
import com.kiosk.launcher.selfimprovement.Goal
import com.kiosk.launcher.selfimprovement.GoalActivityEntry
import com.kiosk.launcher.selfimprovement.GoalAutoRollupConfig
import com.kiosk.launcher.selfimprovement.GoalHorizons
import com.kiosk.launcher.selfimprovement.GoalStatuses
import com.kiosk.launcher.selfimprovement.GoalTemplate
import com.kiosk.launcher.selfimprovement.GoalWeeklyCheckIn
import com.kiosk.launcher.selfimprovement.GoalWoop
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.Habit
import com.kiosk.launcher.selfimprovement.HabitLogEntry
import com.kiosk.launcher.selfimprovement.HabitLogStatus
import com.kiosk.launcher.selfimprovement.HabitModes
import com.kiosk.launcher.selfimprovement.HabitMoods
import com.kiosk.launcher.selfimprovement.HabitScheduleTypes
import com.kiosk.launcher.selfimprovement.HabitSettings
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
import com.kiosk.launcher.selfimprovement.TaskLink
import com.kiosk.launcher.selfimprovement.TaskPriorities
import com.kiosk.launcher.selfimprovement.TaskRecurrence
import com.kiosk.launcher.selfimprovement.TaskTemplate
import com.kiosk.launcher.widget.GrowthWidgets
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Modular, theme-harmonized Android sheets and dialogs powering all 45 secondary
 * Growth features (Habits, Tasks, Goals) while keeping SelfImprovementActivity crisp.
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

    private fun showThemedSheet(
        context: Context,
        prefs: KioskPreferences,
        title: String,
        contentBuilder: (LinearLayout, BottomSheetDialog) -> Unit
    ) {
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(context, 18)
            setPadding(p, p, p, dp(context, 28))
        }
        root.addView(TextView(context).apply {
            text = title
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(context, 12))
        })
        contentBuilder(root, sheet)
        scroll.addView(root)
        sheet.setContentView(scroll)
        sheet.setOnShowListener { AppearanceController.applyToBottomSheet(sheet, prefs) }
        sheet.show()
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

        showThemedSheet(context, prefs, "${habit.title} · ${streak}d · $strength%") { root, sheet ->
            // 3-state status picker
            val statusSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, HabitLogStatus.ALL)
                setSelection(HabitLogStatus.ALL.indexOf(existingLog?.status ?: HabitLogStatus.FULL).coerceAtLeast(0))
            }
            val valueInput = EditText(context).apply {
                hint = "Value (${habit.targetUnit.ifBlank { "units" }})"
                setText(existingLog?.value?.toString() ?: habit.targetValue.toString())
                setSingleLine(true)
            }
            val moodSpinner = Spinner(context).apply {
                val items = listOf("") + HabitMoods.ALL
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, items)
                setSelection(items.indexOf(existingLog?.mood.orEmpty()).coerceAtLeast(0))
            }
            val triggerInput = EditText(context).apply {
                hint = "Trigger / context (optional)"
                setText(existingLog?.trigger.orEmpty())
                setSingleLine(true)
            }
            val noteInput = EditText(context).apply {
                hint = "Quick reflection note..."
                setText(existingLog?.note.orEmpty())
            }

            root.addView(label(context, "Today's check-in (${HabitModes.ALL.firstOrNull { it == habit.mode } ?: "build"})"))
            root.addView(statusSpinner)
            if (habit.targetType != HabitTargetTypes.BOOLEAN) root.addView(valueInput)
            root.addView(label(context, "Mood"))
            root.addView(moodSpinner)
            root.addView(triggerInput)
            root.addView(noteInput)

            root.addView(MaterialButton(context).apply {
                text = "Save Check-In"
                isAllCaps = false
                setOnClickListener {
                    val status = HabitLogStatus.ALL.getOrElse(statusSpinner.selectedItemPosition) { HabitLogStatus.FULL }
                    val v = valueInput.text?.toString()?.toDoubleOrNull()
                    val mood = (listOf("") + HabitMoods.ALL).getOrElse(moodSpinner.selectedItemPosition) { "" }
                    repo.upsertHabitLog(
                        habit.id,
                        HabitLogEntry(todayIso, status, v, noteInput.text.toString().trim(), mood, triggerInput.text.toString().trim())
                    )
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                    sheet.dismiss()
                }
            })

            // Advanced config
            root.addView(label(context, "Mode / Time of Day / Schedule / Reminders"))
            val modeSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, HabitModes.ALL)
                setSelection(HabitModes.ALL.indexOf(habit.mode).coerceAtLeast(0))
            }
            val todSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, HabitTimeOfDay.ALL)
                setSelection(HabitTimeOfDay.ALL.indexOf(habit.timeOfDay).coerceAtLeast(0))
            }
            val schedSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, HabitScheduleTypes.ALL)
                setSelection(HabitScheduleTypes.ALL.indexOf(habit.scheduleType).coerceAtLeast(0))
            }
            val targetTypeSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, HabitTargetTypes.ALL)
                setSelection(HabitTargetTypes.ALL.indexOf(habit.targetType).coerceAtLeast(0))
            }
            val remindersInput = EditText(context).apply {
                hint = "Reminder times (e.g. 08:00, 18:30)"
                setText(habit.reminderTimes.joinToString(", "))
                setSingleLine(true)
            }
            val tagsInput = EditText(context).apply {
                hint = "Tags (comma-separated)"
                setText(habit.tags.joinToString(", "))
                setSingleLine(true)
            }
            val focusAutoSwitch = MaterialSwitch(context).apply {
                text = "Auto-complete after Focus session"
                isChecked = habit.autoCompleteOnFocus
            }
            root.addView(modeSpinner)
            root.addView(todSpinner)
            root.addView(schedSpinner)
            root.addView(targetTypeSpinner)
            root.addView(remindersInput)
            root.addView(tagsInput)
            root.addView(focusAutoSwitch)

            root.addView(MaterialButton(context).apply {
                text = "Save Settings"
                isAllCaps = false
                setOnClickListener {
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
                    com.kiosk.launcher.selfimprovement.FocusReminderScheduler.scheduleHabitReminder(context, updated)
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                    sheet.dismiss()
                }
            })

            // Quick utility buttons: Freeze, Relapse (quit), Archive/Restore, Reorder Up
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(MaterialButton(context).apply {
                text = "Freeze"
                isAllCaps = false
                setOnClickListener {
                    repo.toggleHabitFreeze(habit.id, todayIso)
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                    sheet.dismiss()
                }
            })
            if (habit.mode == HabitModes.QUIT) {
                row.addView(MaterialButton(context).apply {
                    text = "Relapse"
                    isAllCaps = false
                    setOnClickListener {
                        sheet.dismiss()
                        openRelapseDialog(context, repo, habit, onChanged)
                    }
                })
            }
            row.addView(MaterialButton(context).apply {
                text = if (habit.archived) "Restore" else "Archive"
                isAllCaps = false
                setOnClickListener {
                    repo.saveHabit(habit.copy(archived = !habit.archived))
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                    sheet.dismiss()
                }
            })
            root.addView(row)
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
            val p = dp(context, 16)
            setPadding(p, p, p, p)
        }
        val trigger = EditText(context).apply { hint = "Trigger (e.g. stress, late night)" }
        val note = EditText(context).apply { hint = "What helps next time?" }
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

        showThemedSheet(context, prefs, "Habit Stacks · Lv ${xp.level} (${xp.currentLevelXp}/${xp.nextLevelXp} XP)") { root, sheet ->
            // Vacation pause
            val vacSwitch = MaterialSwitch(context).apply {
                text = "Vacation Pause (protects streaks & skips reminders)"
                isChecked = settings.vacationPauseEnabled
            }
            val startInput = EditText(context).apply { hint = "Start YYYY-MM-DD"; setText(settings.vacationPauseStart); setSingleLine(true) }
            val endInput = EditText(context).apply { hint = "End YYYY-MM-DD"; setText(settings.vacationPauseEnd); setSingleLine(true) }
            root.addView(vacSwitch)
            root.addView(startInput)
            root.addView(endInput)
            root.addView(MaterialButton(context).apply {
                text = "Save Vacation Pause"
                isAllCaps = false
                setOnClickListener {
                    repo.updateHabitSettings(
                        settings.copy(
                            vacationPauseEnabled = vacSwitch.isChecked,
                            vacationPauseStart = startInput.text.toString().trim(),
                            vacationPauseEnd = endInput.text.toString().trim()
                        )
                    )
                    GrowthWidgets.refreshAll(context)
                    onChanged()
                    Toast.makeText(context, "Vacation pause updated", Toast.LENGTH_SHORT).show()
                }
            })

            // Badges summary
            root.addView(label(context, "Milestone Badges"))
            xp.badges.forEach { b ->
                root.addView(TextView(context).apply {
                    text = "${if (b.unlocked) "✓" else "○"} ${b.label} — ${b.description}"
                    textSize = 12.5f
                    setPadding(0, dp(context, 2), 0, dp(context, 2))
                })
            }

            // Guided habit stacks
            root.addView(label(context, "Guided Habit Stacks"))
            val stacks = repo.habitStacks()
            stacks.forEach { st ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(TextView(context).apply {
                    text = "${st.title} (${st.steps.size} steps)"
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(MaterialButton(context).apply {
                    text = "Run"
                    isAllCaps = false
                    setOnClickListener {
                        sheet.dismiss()
                        runGuidedStackTimer(context, repo, st, onChanged)
                    }
                })
                row.addView(MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    text = "Del"
                    isAllCaps = false
                    setOnClickListener {
                        repo.deleteHabitStack(st.id)
                        sheet.dismiss()
                        onChanged()
                    }
                })
                root.addView(row)
            }

            val newStackTitle = EditText(context).apply { hint = "New stack name (uses active habits)" }
            root.addView(newStackTitle)
            root.addView(MaterialButton(context).apply {
                text = "Create Stack From Active Habits"
                isAllCaps = false
                setOnClickListener {
                    val active = repo.habits().filter { !it.archived }.take(6)
                    val title = newStackTitle.text.toString().trim()
                    if (title.isEmpty() || active.isEmpty()) return@setOnClickListener
                    repo.saveHabitStack(
                        HabitStack(
                            id = "stack-${System.currentTimeMillis()}",
                            title = title,
                            steps = active.mapIndexed { i, h -> HabitStackStep(h.id, 180, i) }
                        )
                    )
                    sheet.dismiss()
                    onChanged()
                }
            })

            // Export CSV
            root.addView(MaterialButton(context).apply {
                text = "Export Habits CSV"
                isAllCaps = false
                setOnClickListener {
                    val csv = GrowthEngines.exportHabitsToCsv(repo.habits(), todayIso, settings)
                    shareText(context, "Ironclax Habits CSV", csv)
                }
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
            .setPositiveButton("Done & Next", null)
            .create()

        fun showStep() {
            timer?.cancel()
            val step = stack.steps.getOrNull(idx) ?: return
            titleView.text = "${idx + 1}/${stack.steps.size} · ${habitsById[step.habitId]?.title ?: "Step"}"
            timer = object : CountDownTimer(step.durationSeconds * 1000L, 1000L) {
                override fun onTick(ms: Long) {
                    val s = (ms / 1000L).toInt()
                    clockView.text = String.format("%02d:%02d", s / 60, s % 60)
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
                    Toast.makeText(context, "Habit stack complete!", Toast.LENGTH_SHORT).show()
                } else {
                    showStep()
                }
            }
        }
        dialog.show()
    }

    // ------------------------------------------------------------- TASK DETAIL SHEET (NOTION STYLE)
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
                    text = "Warning: Blocked by ${blockers.joinToString(", ") { it.title }}"
                    setTextColor(Color.parseColor("#d97706"))
                    setPadding(0, 0, 0, dp(context, 8))
                })
            }

            val titleInput = EditText(context).apply { setText(task.title); setSingleLine(true) }
            val dueDateInput = EditText(context).apply { hint = "Due YYYY-MM-DD"; setText(task.dueDate); setSingleLine(true) }
            val startDateInput = EditText(context).apply { hint = "Start YYYY-MM-DD"; setText(task.startDate); setSingleLine(true) }
            val tbStartInput = EditText(context).apply { hint = "Time block start HH:mm"; setText(task.timeBlockStart); setSingleLine(true) }
            val tbEndInput = EditText(context).apply { hint = "Time block end HH:mm"; setText(task.timeBlockEnd); setSingleLine(true) }
            val estInput = EditText(context).apply { hint = "Estimate mins"; setText(if (task.estimatedMinutes > 0) task.estimatedMinutes.toString() else ""); setSingleLine(true) }
            val reminderInput = EditText(context).apply { hint = "Reminder YYYY-MM-DD HH:mm"; setText(task.reminderAtIso); setSingleLine(true) }
            val tagsInput = EditText(context).apply { hint = "Tags (comma-separated)"; setText(task.tags.joinToString(", ")); setSingleLine(true) }
            val contextInput = EditText(context).apply { hint = "Context (@desk, @phone)"; setText(task.contextTag); setSingleLine(true) }
            val notesInput = EditText(context).apply {
                hint = "Task notes..."
                setText(RichNoteHtml.toPlainText(task.notesHtml))
                minLines = 3
            }
            val recSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, TaskRecurrence.ALL)
                setSelection(TaskRecurrence.ALL.indexOf(task.recurrenceRule.ifBlank { task.recurrence }).coerceAtLeast(0))
            }
            val energySpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, TaskEnergyLevels.ALL)
                setSelection(TaskEnergyLevels.ALL.indexOf(task.energyLevel).coerceAtLeast(0))
            }
            val quadSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, EisenhowerQuadrants.ALL)
                setSelection(EisenhowerQuadrants.ALL.indexOf(task.eisenhowerQuadrant).coerceAtLeast(0))
            }
            val inboxSwitch = MaterialSwitch(context).apply {
                text = "In Inbox"
                isChecked = task.isInbox
            }
            val linkUrlInput = EditText(context).apply { hint = "Add URL link (https://...)" }

            root.addView(titleInput)
            root.addView(dueDateInput)
            root.addView(startDateInput)
            root.addView(tbStartInput)
            root.addView(tbEndInput)
            root.addView(estInput)
            root.addView(reminderInput)
            root.addView(tagsInput)
            root.addView(contextInput)
            root.addView(label(context, "Recurrence / Energy / Eisenhower"))
            root.addView(recSpinner)
            root.addView(energySpinner)
            root.addView(quadSpinner)
            root.addView(inboxSwitch)
            root.addView(notesInput)
            root.addView(linkUrlInput)

            // Nested Subtasks
            root.addView(label(context, "Nested Subtasks (${subProg.done}/${subProg.total} · ${subProg.percent}%)"))
            val children = GrowthEngines.getChildTasks(allTasks, task.id)
            children.forEach { child ->
                root.addView(CheckBox(context).apply {
                    text = child.title
                    isChecked = child.done
                    setOnClickListener {
                        repo.setTaskDone(child.id, isChecked)
                        onChanged()
                    }
                })
            }
            val newSubInput = EditText(context).apply { hint = "Add subtask..." }
            root.addView(newSubInput)
            root.addView(MaterialButton(context).apply {
                text = "Add Subtask"
                isAllCaps = false
                setOnClickListener {
                    val t = newSubInput.text.toString().trim()
                    if (t.isNotEmpty()) {
                        repo.saveTask(Task(id = UUID.randomUUID().toString(), title = t, priority = TaskPriorities.MEDIUM, dueTime = "", done = false, parentTaskId = task.id, category = task.category))
                        onChanged()
                        sheet.dismiss()
                    }
                }
            })

            // One-tap Snooze & Save
            val snoozeRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            snoozeRow.addView(MaterialButton(context).apply {
                text = "Tomorrow"
                isAllCaps = false
                setOnClickListener {
                    repo.saveTask(task.copy(dueDate = GrowthEngines.addDaysIso(repo.todayIso(), 1), isInbox = false))
                    onChanged()
                    sheet.dismiss()
                }
            })
            snoozeRow.addView(MaterialButton(context).apply {
                text = "Next Week"
                isAllCaps = false
                setOnClickListener {
                    repo.saveTask(task.copy(dueDate = GrowthEngines.addDaysIso(repo.todayIso(), 7), isInbox = false))
                    onChanged()
                    sheet.dismiss()
                }
            })
            root.addView(snoozeRow)

            root.addView(MaterialButton(context).apply {
                text = "Save Task"
                isAllCaps = false
                setOnClickListener {
                    val extraUrl = linkUrlInput.text.toString().trim()
                    val nextLinks = if (GrowthEngines.isSafeHttpUrl(extraUrl)) task.links + TaskLink(extraUrl, extraUrl) else task.links
                    val updated = task.copy(
                        title = titleInput.text.toString().trim().ifEmpty { task.title },
                        dueDate = dueDateInput.text.toString().trim(),
                        startDate = startDateInput.text.toString().trim(),
                        timeBlockStart = tbStartInput.text.toString().trim(),
                        timeBlockEnd = tbEndInput.text.toString().trim(),
                        estimatedMinutes = estInput.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        reminderAtIso = reminderInput.text.toString().trim(),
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
                    com.kiosk.launcher.selfimprovement.FocusReminderScheduler.scheduleTaskReminder(context, updated)
                    onChanged()
                    sheet.dismiss()
                }
            })
        }
    }

    fun openQuickAddTaskDialog(
        context: Context,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        val input = EditText(context).apply {
            hint = context.getString(R.string.growth_quick_add_hint)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Quick-Add Task")
            .setView(input)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton("Add") { _, _ ->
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
        showThemedSheet(context, prefs, "Task Views, Filters & Templates") { root, sheet ->
            val rolloverSwitch = MaterialSwitch(context).apply {
                text = "Auto-rollover overdue tasks to today"
                isChecked = repo.autoRolloverOverdue
            }
            rolloverSwitch.setOnCheckedChangeListener { _, checked -> repo.autoRolloverOverdue = checked }
            root.addView(rolloverSwitch)
            root.addView(MaterialButton(context).apply {
                text = "Run Overdue Rollover Now"
                isAllCaps = false
                setOnClickListener {
                    val count = repo.runAutoRolloverOverdue()
                    Toast.makeText(context, "Rolled over $count task(s)", Toast.LENGTH_SHORT).show()
                    onChanged()
                }
            })

            // Eisenhower overview
            val todayIso = repo.todayIso()
            val open = repo.tasks(com.kiosk.launcher.selfimprovement.TaskFilters.ACTIVE).filter { it.parentTaskId.isEmpty() }
            val byQuad = open.groupBy { GrowthEngines.resolveEisenhowerQuadrant(it, todayIso) }
            root.addView(label(context, "Eisenhower Matrix Summary"))
            root.addView(TextView(context).apply {
                text = "Do First: ${byQuad[EisenhowerQuadrants.DO]?.size ?: 0} · Schedule: ${byQuad[EisenhowerQuadrants.SCHEDULE]?.size ?: 0} · Delegate: ${byQuad[EisenhowerQuadrants.DELEGATE]?.size ?: 0} · Later: ${byQuad[EisenhowerQuadrants.ELIMINATE]?.size ?: 0}"
                textSize = 12.5f
            })

            // Smart filter creator
            val filterName = EditText(context).apply { hint = "Save smart filter name (e.g. High Energy)" }
            root.addView(filterName)
            root.addView(MaterialButton(context).apply {
                text = "Save High-Priority Filter"
                isAllCaps = false
                setOnClickListener {
                    val nm = filterName.text.toString().trim().ifEmpty { "High Priority" }
                    repo.saveSmartTaskFilter(SmartTaskFilter(UUID.randomUUID().toString(), nm, SmartTaskFilterCriteria(priority = TaskPriorities.HIGH)))
                    sheet.dismiss()
                    onChanged()
                }
            })

            // Task template creator
            val tplName = EditText(context).apply { hint = "Template name (e.g. Weekly Review)" }
            val tplSubs = EditText(context).apply { hint = "Subtasks (comma-separated)" }
            root.addView(tplName)
            root.addView(tplSubs)
            root.addView(MaterialButton(context).apply {
                text = "Save & Use Template"
                isAllCaps = false
                setOnClickListener {
                    val nm = tplName.text.toString().trim()
                    if (nm.isEmpty()) return@setOnClickListener
                    val subs = tplSubs.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    repo.saveTaskTemplate(TaskTemplate(UUID.randomUUID().toString(), nm, nm, subtaskTitles = subs))
                    val pid = UUID.randomUUID().toString()
                    repo.saveTask(Task(id = pid, title = nm, priority = TaskPriorities.MEDIUM, dueTime = "", dueDate = todayIso, done = false))
                    subs.forEach { repo.saveTask(Task(id = UUID.randomUUID().toString(), title = it, priority = TaskPriorities.MEDIUM, dueTime = "", done = false, parentTaskId = pid)) }
                    sheet.dismiss()
                    onChanged()
                }
            })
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

        showThemedSheet(context, prefs, "${goal.title} · ${prog.percent}% · $pacing") { root, sheet ->
            root.addView(TextView(context).apply {
                text = "Milestones ${prog.milestonesPercent}% · Sub-goals ${prog.subGoalsPercent ?: "—"}% · Habits ${prog.linkedHabitsPercent ?: "—"}% · Tasks ${prog.linkedTasksPercent ?: "—"}%"
                textSize = 12f
            })

            val statusSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, GoalStatuses.ALL)
                setSelection(GoalStatuses.ALL.indexOf(goal.status).coerceAtLeast(0))
            }
            val horizonSpinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, GoalHorizons.ALL)
                setSelection(GoalHorizons.ALL.indexOf(goal.horizon).coerceAtLeast(0))
            }
            val rewardInput = EditText(context).apply { hint = "Reward when completed"; setText(goal.rewardNote) }
            val wWish = EditText(context).apply { hint = "WOOP: Wish"; setText(goal.woop?.wish.orEmpty()) }
            val wOut = EditText(context).apply { hint = "WOOP: Outcome"; setText(goal.woop?.outcome.orEmpty()) }
            val wObs = EditText(context).apply { hint = "WOOP: Obstacle"; setText(goal.woop?.obstacle.orEmpty()) }
            val wIf = EditText(context).apply { hint = "WOOP: If-Then Plan"; setText(goal.woop?.ifThenPlan.orEmpty()) }
            val bannerInput = EditText(context).apply { hint = "Cover banner (preset:sky or https://...)"; setText(goal.coverBanner) }

            root.addView(label(context, "Status & Horizon"))
            root.addView(statusSpinner)
            root.addView(horizonSpinner)
            root.addView(bannerInput)
            root.addView(rewardInput)
            root.addView(label(context, "WOOP Framework"))
            root.addView(wWish)
            root.addView(wOut)
            root.addView(wObs)
            root.addView(wIf)

            // Add OKR Key Result
            val krTitle = EditText(context).apply { hint = "Add numeric OKR Key Result title" }
            val krTarget = EditText(context).apply { hint = "Target value (e.g. 20)"; setSingleLine(true) }
            root.addView(krTitle)
            root.addView(krTarget)
            root.addView(MaterialButton(context).apply {
                text = "Add Numeric Key Result"
                isAllCaps = false
                setOnClickListener {
                    val t = krTitle.text.toString().trim()
                    val tgt = krTarget.text.toString().toDoubleOrNull()?.coerceAtLeast(1.0) ?: 10.0
                    if (t.isNotEmpty()) {
                        val ms = Milestone(UUID.randomUUID().toString(), t, false, weight = 1, kind = "key_result", currentValue = 0.0, targetValue = tgt, unit = "units")
                        repo.saveGoal(goal.copy(milestones = goal.milestones + ms))
                        onChanged()
                        sheet.dismiss()
                    }
                }
            })

            // Weekly check-in
            val ciConf = EditText(context).apply { hint = "Confidence (1-10)"; setText("7"); setSingleLine(true) }
            val ciNote = EditText(context).apply { hint = "Weekly check-in reflection" }
            root.addView(label(context, "Weekly Check-In Ritual"))
            root.addView(ciConf)
            root.addView(ciNote)
            root.addView(MaterialButton(context).apply {
                text = "Log Weekly Check-In"
                isAllCaps = false
                setOnClickListener {
                    val conf = ciConf.text.toString().toIntOrNull()?.coerceIn(1, 10) ?: 7
                    val ci = GoalWeeklyCheckIn(todayIso, conf, prog.percent, ciNote.text.toString().trim())
                    val act = (listOf(GoalActivityEntry(todayIso, "Weekly check-in ($conf/10)")) + goal.activityLog).take(40)
                    repo.saveGoal(goal.copy(weeklyCheckIns = (listOf(ci) + goal.weeklyCheckIns).take(24), activityLog = act))
                    onChanged()
                    sheet.dismiss()
                }
            })

            // Actions row
            root.addView(MaterialButton(context).apply {
                text = "Save Goal Details"
                isAllCaps = false
                setOnClickListener {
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
                }
            })

            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(MaterialButton(context).apply {
                text = "North Star"
                isAllCaps = false
                setOnClickListener {
                    repo.toggleNorthStarGoal(goal.id)
                    onChanged()
                    sheet.dismiss()
                }
            })
            row.addView(MaterialButton(context).apply {
                text = "Markdown"
                isAllCaps = false
                setOnClickListener {
                    val md = GrowthEngines.exportGoalToMarkdown(goal, repo.goals(), repo.habits(), repo.tasks(), repo.focusSessions(), todayIso)
                    shareText(context, goal.title, md)
                }
            })
            row.addView(MaterialButton(context).apply {
                text = "Share Card"
                isAllCaps = false
                setOnClickListener {
                    shareGoalSummaryCard(context, goal, prog.percent, pacing, todayIso)
                }
            })
            root.addView(row)
        }
    }

    fun openGoalBlueprintsSheet(
        context: Context,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        onChanged: () -> Unit
    ) {
        showThemedSheet(context, prefs, "Goal Blueprints & Templates") { root, sheet ->
            val all = GrowthEngines.BUILT_IN_GOAL_BLUEPRINTS + repo.goalTemplates()
            all.forEach { bp ->
                root.addView(MaterialButton(context).apply {
                    text = "${bp.name} (${bp.horizon})"
                    isAllCaps = false
                    setOnClickListener {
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
                    }
                })
            }
            root.addView(MaterialButton(context).apply {
                text = "Export All Goals JSON"
                isAllCaps = false
                setOnClickListener {
                    shareText(context, "Ironclax Goals JSON", GrowthEngines.exportGoalsToJson(repo.goals()))
                }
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
            canvas.drawText("IRONCLAX OS · ${goal.horizon.uppercase()}", 60f, 96f, paint)
            paint.color = Color.WHITE
            paint.textSize = 48f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(goal.title.take(32), 60f, 174f, paint)
            paint.color = Color.parseColor("#cbd5e1")
            paint.textSize = 26f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("${goal.category} · $pacing · $todayIso", 60f, 228f, paint)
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

    private fun label(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(context, 12), 0, dp(context, 4))
    }
}
