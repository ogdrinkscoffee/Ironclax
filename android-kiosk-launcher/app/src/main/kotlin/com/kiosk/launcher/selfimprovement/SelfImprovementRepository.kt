package com.kiosk.launcher.selfimprovement

import android.content.Context
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.sync.CloudSyncMapper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/**
 * Habits, tasks, goals, focus sessions, clean days, urges, notes, stacks,
 * smart filters, templates, and vacation settings.
 *
 * Everything is stored as JSON in shared preferences so the app stays
 * account-free, offline-first and survives process death.
 */
class SelfImprovementRepository(
    context: Context,
    /** Overridable so unit tests can pin "today" instead of racing the wall clock. */
    private val todayProvider: () -> Long = { KioskPreferences.localEpochDay() }
) {

    private val appContext = context.applicationContext
    private val prefs = KioskPreferences(context)

    fun today(): Long = todayProvider()

    fun todayIso(): String = TaskScheduler.todayIso(today())

    // ---------------------------------------------------------- clean day streak
    /** Every clean day ever logged, used by the streak chart. */
    fun cleanDays(): Set<Long> = longArray(KEY_CLEAN_DAYS).toSet()

    /** Returns false when today was already logged. */
    fun markCleanDay(): Boolean {
        val logged = prefs.markTodayClean()
        if (logged) {
            val days = cleanDays().toMutableSet()
            days.add(today())
            putLongArray(KEY_CLEAN_DAYS, days)
        }
        return logged
    }

    /** Ends the current streak but keeps the best streak and the history. */
    fun resetCleanStreak() {
        prefs.streak = 0
        prefs.lastCleanDay = 0L
        val days = cleanDays().toMutableSet()
        days.remove(today())
        putLongArray(KEY_CLEAN_DAYS, days)
    }

    /** Logs a compassionate slip reflection without erasing longestCleanStreakDays or urgeVictories. */
    fun recordSlipAndReflect(trigger: String, reflection: String) {
        val prevStreak = prefs.streak.coerceAtLeast(0)
        val cleanTrigger = trigger.trim().take(120).ifEmpty { "Impulse" }
        val cleanReflection = reflection.trim().take(600).ifEmpty { "Resetting and staying committed." }
        val atMs = System.currentTimeMillis()
        mutate(KEY_SLIP_LOGS) { list ->
            list.add(
                0,
                JSONObject()
                    .put("id", "slip-" + atMs)
                    .put("atMs", atMs)
                    .put("trigger", cleanTrigger)
                    .put("reflection", cleanReflection)
                    .put("previousStreakDays", prevStreak)
            )
            while (list.size > 100) {
                list.removeAt(list.lastIndex)
            }
        }
        resetCleanStreak()
        prefs.appendAuditEvent("slip_logged", "Slip logged ($cleanTrigger) · previous streak ${prevStreak}d preserved in best")
    }

    fun slipLogs(): List<SlipLog> = objects(KEY_SLIP_LOGS).map { item ->
        SlipLog(
            id = item.optString("id"),
            atMs = item.optLong("atMs", 0L),
            trigger = item.optString("trigger", ""),
            reflection = item.optString("reflection", ""),
            previousStreakDays = item.optInt("previousStreakDays", 0).coerceAtLeast(0)
        )
    }

    fun unlockedMilestones(): List<Int> =
        RecoveryMilestones.unlockedFor(maxOf(prefs.bestStreak, prefs.streak))

    var urgeVictories: Int
        get() = prefs.raw(KEY_URGE_VICTORIES)?.toIntOrNull() ?: 0
        set(value) = prefs.putRaw(KEY_URGE_VICTORIES, value.coerceAtLeast(0).toString())

    fun logUrgeVictory() {
        urgeVictories += 1
    }

    var whyIStarted: String
        get() = prefs.raw(KEY_WHY) ?: ""
        set(value) = prefs.putRaw(KEY_WHY, value.trim())

    // ------------------------------------------------------------ focus sessions
    fun recordFocusSession(minutes: Int) {
        recordFocusSession(minutes, FocusModes.PRESET, "", "")
    }

    fun recordFocusSession(
        minutes: Int,
        mode: String = FocusModes.PRESET,
        linkedTaskId: String = "",
        linkedHabitId: String = ""
    ) {
        if (minutes <= 0) return
        val nowMs = System.currentTimeMillis()
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        val array = JSONArray(prefs.raw(KEY_FOCUS_SESSIONS) ?: "[]")
        array.put(
            JSONObject()
                .put("day", today())
                .put("hourOfDay", hour)
                .put("minutes", minutes)
                .put("mode", mode)
                .put("linkedTaskId", linkedTaskId.trim().take(80))
                .put("at", nowMs)
        )
        val trimmed = JSONArray()
        val start = (array.length() - 240).coerceAtLeast(0)
        for (i in start until array.length()) {
            trimmed.put(array.get(i))
        }
        prefs.putRaw(KEY_FOCUS_SESSIONS, trimmed.toString())
        if (linkedTaskId.isNotBlank()) {
            addTaskFocusMinutes(linkedTaskId, minutes)
        }
        if (linkedHabitId.isNotBlank()) {
            val habit = habits().firstOrNull { it.id == linkedHabitId }
            if (habit != null && habit.autoCompleteOnFocus) {
                val threshold = if (habit.linkedFocusMinutes > 0) habit.linkedFocusMinutes else 1
                if (minutes >= threshold || habit.targetType == HabitTargetTypes.TIMER) {
                    val existing = GrowthEngines.getHabitLogForDate(habit, todayIso())
                    val newValue = if (habit.targetType == HabitTargetTypes.TIMER) (existing?.value ?: 0.0) + minutes else habit.targetValue
                    val nextStatus = if (habit.targetType == HabitTargetTypes.TIMER && newValue < habit.targetValue) {
                        if (newValue >= habit.minTargetValue) HabitLogStatus.MIN else HabitLogStatus.MISSED
                    } else HabitLogStatus.FULL
                    upsertHabitLog(habit.id, HabitLogEntry(date = todayIso(), status = nextStatus, value = newValue))
                }
            }
        }
    }

    fun focusSessions(): List<FocusSessionEntry> = objects(KEY_FOCUS_SESSIONS).map { item ->
        val atMs = item.optLong("at", 0L)
        val fallbackHour = if (atMs > 0L) {
            Calendar.getInstance().apply { timeInMillis = atMs }.get(Calendar.HOUR_OF_DAY)
        } else {
            12
        }
        FocusSessionEntry(
            day = item.optLong("day", -1L),
            hourOfDay = item.optInt("hourOfDay", fallbackHour).coerceIn(0, 23),
            minutes = item.optInt("minutes", 0).coerceAtLeast(0),
            mode = item.optString("mode", FocusModes.PRESET),
            linkedTaskId = item.optString("linkedTaskId", ""),
            atMs = atMs
        )
    }

    fun todayFocusMinutes(): Int {
        val day = today()
        return focusSessions().filter { it.day == day }.sumOf { it.minutes }
    }

    fun todayFocusSessionsCount(): Int {
        val day = today()
        return focusSessions().count { it.day == day }
    }

    fun weeklyFocusMinutes(): Int {
        val end = today()
        return focusSessions().filter { it.day in (end - 6)..end }.sumOf { it.minutes }
    }

    // ------------------------------------------------------------------- habits
    fun habits(): List<Habit> = objects(KEY_HABITS).map(GrowthJsonCodec::habitFromJson)

    fun addHabit(
        title: String,
        category: String = HabitCategories.RECOVERY,
        weeklyTarget: Int = 7,
        reminderHour: Int = -1,
        reminderMinute: Int = 0,
        icon: String = "",
        mode: String = HabitModes.BUILD,
        targetType: String = HabitTargetTypes.BOOLEAN,
        targetValue: Double = 1.0,
        targetUnit: String = "",
        scheduleType: String = HabitScheduleTypes.DAILY,
        scheduleWeekdays: List<Int> = emptyList(),
        timeOfDay: String = HabitTimeOfDay.ANYTIME
    ): String? {
        if (title.isBlank()) return null
        val id = UUID.randomUUID().toString()
        val existingCount = habits().size
        val reminderTimes = if (reminderHour in 0..23) {
            listOf(String.format(java.util.Locale.US, "%02d:%02d", reminderHour, reminderMinute.coerceIn(0, 59)))
        } else {
            emptyList()
        }
        val safeTarget = targetValue.coerceAtLeast(1.0)
        val h = Habit(
            id = id,
            title = title.trim(),
            category = category,
            days = emptyList(),
            weeklyTarget = weeklyTarget.coerceIn(1, 7),
            reminderHour = reminderHour.coerceIn(-1, 23),
            reminderMinute = reminderMinute.coerceIn(0, 59),
            mode = mode,
            targetType = targetType,
            targetValue = safeTarget,
            minTargetValue = if (targetType == HabitTargetTypes.BOOLEAN) 1.0 else (safeTarget * 0.5).coerceAtLeast(1.0),
            targetUnit = targetUnit.trim().take(20),
            timeOfDay = timeOfDay,
            scheduleType = scheduleType,
            scheduleWeekdays = scheduleWeekdays.filter { it in 0..6 }.distinct().sorted(),
            reminderTimes = reminderTimes,
            icon = icon.trim().take(8),
            sortOrder = existingCount
        )
        mutate(KEY_HABITS) { list -> list.add(GrowthJsonCodec.habitToJson(h)) }
        return id
    }

    fun restoreHabit(habit: Habit) {
        mutate(KEY_HABITS) { list ->
            if (list.none { it.optString("id") == habit.id }) {
                list.add(GrowthJsonCodec.habitToJson(habit))
            }
        }
    }

    fun saveHabit(habit: Habit) {
        mutate(KEY_HABITS) { list ->
            val idx = list.indexOfFirst { it.optString("id") == habit.id }
            val json = GrowthJsonCodec.habitToJson(habit)
            if (idx >= 0) list[idx] = json else list.add(json)
        }
    }

    fun upsertHabitLog(habitId: String, entry: HabitLogEntry) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val epoch = CloudSyncMapper.isoToEpochDay(entry.date)
        val nextLogs = habit.logs.filterNot { it.date == entry.date }.toMutableList()
        nextLogs.add(0, entry)
        val nextDays = habit.days.toMutableSet()
        if (epoch != null) {
            if (entry.status == HabitLogStatus.FULL || entry.status == HabitLogStatus.MIN) nextDays.add(epoch)
            else nextDays.remove(epoch)
        }
        saveHabit(habit.copy(days = nextDays.sorted(), logs = nextLogs.sortedByDescending { it.date }.take(180)))
    }

    fun logHabitRelapse(habitId: String, trigger: String, note: String, dateIso: String = todayIso()) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val rel = HabitRelapseEntry(
            id = "rel-${System.currentTimeMillis()}",
            date = dateIso,
            trigger = trigger.trim().ifEmpty { "Unspecified" }.take(120),
            note = note.trim().take(240)
        )
        val nextRelapses = (listOf(rel) + habit.relapseLogs).take(40)
        val nextLogs = habit.logs.filterNot { it.date == dateIso }.toMutableList()
        nextLogs.add(0, HabitLogEntry(date = dateIso, status = HabitLogStatus.MISSED, trigger = rel.trigger, note = rel.note))
        val epoch = CloudSyncMapper.isoToEpochDay(dateIso)
        val nextDays = if (epoch != null) habit.days.filterNot { it == epoch } else habit.days
        saveHabit(habit.copy(days = nextDays, logs = nextLogs.sortedByDescending { it.date }.take(180), relapseLogs = nextRelapses))
    }

    fun toggleHabitFreeze(habitId: String, dateIso: String = todayIso()) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val next = if (habit.freezeDays.contains(dateIso)) habit.freezeDays.filterNot { it == dateIso }
        else (habit.freezeDays + dateIso).distinct().sorted().takeLast(60)
        saveHabit(habit.copy(freezeDays = next))
    }

    fun reorderHabits(orderedIds: List<String>) {
        val all = habits()
        val indexById = orderedIds.withIndex().associate { it.value to it.index }
        val updated = all.map { h -> h.copy(sortOrder = indexById[h.id] ?: (orderedIds.size + h.sortOrder)) }
        val arr = JSONArray()
        updated.sortedBy { it.sortOrder }.forEach { arr.put(GrowthJsonCodec.habitToJson(it)) }
        prefs.putRaw(KEY_HABITS, arr.toString())
    }

    data class SubHabitToggleResult(
        val autoCompletedParent: Boolean,
        val uncheckedParent: Boolean,
        val doneCount: Int,
        val totalCount: Int
    )

    fun addSubHabit(habitId: String, title: String, note: String = ""): SubHabit? {
        val cleanTitle = title.trim().take(120)
        if (cleanTitle.isEmpty()) return null
        val habit = habits().firstOrNull { it.id == habitId } ?: return null
        if (habit.subHabits.size >= 20) return null
        val created = SubHabit(
            id = "sh-${UUID.randomUUID().toString().take(12)}",
            title = cleanTitle,
            note = note.trim().take(240),
            doneDates = emptyList(),
            sortOrder = habit.subHabits.size
        )
        saveHabit(habit.copy(subHabits = habit.subHabits + created))
        return created
    }

    fun updateSubHabit(habitId: String, subHabitId: String, title: String, note: String) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val cleanTitle = title.trim().take(120)
        val cleanNote = note.trim().take(240)
        val next = habit.subHabits.map { s ->
            if (s.id == subHabitId) s.copy(title = cleanTitle.ifEmpty { s.title }, note = cleanNote) else s
        }
        saveHabit(habit.copy(subHabits = next))
    }

    fun reorderSubHabits(habitId: String, orderedIds: List<String>) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val rank = orderedIds.withIndex().associate { it.value to it.index }
        val next = habit.subHabits
            .sortedBy { rank[it.id] ?: (orderedIds.size + it.sortOrder) }
            .mapIndexed { idx, s -> s.copy(sortOrder = idx) }
        saveHabit(habit.copy(subHabits = next))
    }

    fun removeSubHabit(habitId: String, subHabitId: String) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val next = habit.subHabits
            .filterNot { it.id == subHabitId }
            .mapIndexed { idx, s -> s.copy(sortOrder = idx) }
        saveHabit(habit.copy(subHabits = next))
    }

    fun restoreSubHabit(habitId: String, subHabit: SubHabit) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        if (habit.subHabits.any { it.id == subHabit.id } || habit.subHabits.size >= 20) return
        val next = (habit.subHabits + subHabit).sortedBy { it.sortOrder }
        saveHabit(habit.copy(subHabits = next))
    }

    fun toggleSubHabitOnDate(
        habitId: String,
        subHabitId: String,
        dateIso: String = todayIso()
    ): SubHabitToggleResult {
        val habit = habits().firstOrNull { it.id == habitId }
            ?: return SubHabitToggleResult(false, false, 0, 0)
        var toggledOn = false
        val nextSubs = habit.subHabits.map { s ->
            if (s.id != subHabitId) s
            else {
                val set = s.doneDates.toMutableSet()
                if (set.contains(dateIso)) {
                    set.remove(dateIso)
                    toggledOn = false
                } else {
                    set.add(dateIso)
                    toggledOn = true
                }
                s.copy(doneDates = set.sorted().takeLast(180))
            }
        }
        val updatedHabit = habit.copy(subHabits = nextSubs)
        saveHabit(updatedHabit)

        val doneCount = nextSubs.count { it.doneDates.contains(dateIso) }
        val totalCount = nextSubs.size
        val parentStatus = GrowthEngines.getHabitDayStatus(updatedHabit, dateIso)
        var autoCompleted = false
        var uncheckedParent = false

        if (toggledOn && totalCount > 0 && doneCount == totalCount && parentStatus != HabitLogStatus.FULL) {
            upsertHabitLog(
                habitId,
                HabitLogEntry(
                    date = dateIso,
                    status = HabitLogStatus.FULL,
                    value = if (updatedHabit.targetType != HabitTargetTypes.BOOLEAN) updatedHabit.targetValue else null
                )
            )
            autoCompleted = true
        } else if (!toggledOn && (parentStatus == HabitLogStatus.FULL || parentStatus == HabitLogStatus.MIN)) {
            val nextStatus = if (doneCount > 0) HabitLogStatus.MIN else HabitLogStatus.MISSED
            if (nextStatus != parentStatus) {
                upsertHabitLog(
                    habitId,
                    HabitLogEntry(
                        date = dateIso,
                        status = nextStatus,
                        value = if (updatedHabit.targetType != HabitTargetTypes.BOOLEAN) {
                            if (nextStatus == HabitLogStatus.MIN) updatedHabit.minTargetValue else 0.0
                        } else null
                    )
                )
                if (parentStatus == HabitLogStatus.FULL) uncheckedParent = true
            }
        }
        return SubHabitToggleResult(autoCompleted, uncheckedParent, doneCount, totalCount)
    }

    fun toggleHabitDay(habitId: String, day: Long = today()) {
        val habit = habits().firstOrNull { it.id == habitId } ?: return
        val iso = TaskScheduler.todayIso(day)
        val cur = GrowthEngines.getHabitDayStatus(habit, iso)
        val next = if (cur == HabitLogStatus.FULL) HabitLogStatus.MISSED else HabitLogStatus.FULL
        upsertHabitLog(habitId, HabitLogEntry(date = iso, status = next, value = if (next == HabitLogStatus.FULL) habit.targetValue else 0.0))
        if (next == HabitLogStatus.FULL && day == today()) {
            com.kiosk.launcher.usage.GuardSuiteEnforcer.creditHabitEarnedMinutes(appContext, 1)
        }
    }

    fun useHabitGraceDay(habitId: String, day: Long = today()): Boolean {
        val target = habits().firstOrNull { it.id == habitId } ?: return false
        if (!HabitAnalytics.canUseGraceToday(target, day)) return false
        update(KEY_HABITS, habitId) { item -> item.put("graceDayEpochDay", day) }
        return true
    }

    fun updateHabitReminder(habitId: String, hour: Int, minute: Int) {
        update(KEY_HABITS, habitId) { item ->
            item.put("reminderHour", hour.coerceIn(-1, 23))
            item.put("reminderMinute", minute.coerceIn(0, 59))
        }
    }

    fun removeHabit(id: String) = remove(KEY_HABITS, id)

    fun todayHabitProgress(): HabitProgress {
        val habits = habits().filter { !it.archived }
        val iso = todayIso()
        return HabitProgress(
            habits.count {
                val st = GrowthEngines.getHabitDayStatus(it, iso)
                st == HabitLogStatus.FULL || st == HabitLogStatus.MIN || st == "freeze"
            },
            habits.size
        )
    }

    /** Consecutive completed days ending today (or yesterday when today is still open). */
    fun habitStreak(habit: Habit, anchor: Long = today()): Int =
        GrowthEngines.computeHabitStreakWithPauses(habit, TaskScheduler.todayIso(anchor), habitSettings())

    // ------------------------------------------------------------ habit stacks & settings
    fun habitStacks(): List<HabitStack> = objects(KEY_HABIT_STACKS).map(GrowthJsonCodec::stackFromJson)

    fun saveHabitStack(stack: HabitStack) {
        mutate(KEY_HABIT_STACKS) { list ->
            val idx = list.indexOfFirst { it.optString("id") == stack.id }
            val json = GrowthJsonCodec.stackToJson(stack)
            if (idx >= 0) list[idx] = json else list.add(json)
        }
    }

    fun deleteHabitStack(id: String) = remove(KEY_HABIT_STACKS, id)

    fun habitSettings(): HabitSettings {
        val raw = prefs.raw(KEY_HABIT_SETTINGS) ?: return HabitSettings()
        return runCatching { GrowthJsonCodec.settingsFromJson(JSONObject(raw)) }.getOrDefault(HabitSettings())
    }

    fun updateHabitSettings(settings: HabitSettings) {
        prefs.putRaw(KEY_HABIT_SETTINGS, GrowthJsonCodec.settingsToJson(settings).toString())
    }

    // -------------------------------------------------------------------- tasks
    fun tasks(): List<Task> = objects(KEY_TASKS).map(GrowthJsonCodec::taskFromJson)

    fun tasks(filter: String = TaskFilters.ALL): List<Task> {
        val all = tasks()
        return when (filter) {
            TaskFilters.ACTIVE -> all.filter { !it.done && !it.archived }
            TaskFilters.COMPLETED -> all.filter { it.done || it.archived }
            else -> all
        }
    }

    fun groupedTasks(): GroupedTasks = TaskScheduler.groupTasks(tasks().filter { it.parentTaskId.isEmpty() }, todayIso())

    fun openTasks(): Int = tasks().count { !it.done && !it.archived }

    fun completedTasks(): Int = tasks().count { it.done }

    fun addTask(
        title: String,
        priority: String = TaskPriorities.MEDIUM,
        dueTime: String = "",
        dueDate: String = "",
        category: String = TaskCategories.GENERAL,
        recurrence: String = TaskRecurrence.NONE
    ): String? {
        if (title.isBlank()) return null
        val id = UUID.randomUUID().toString()
        val task = Task(
            id = id,
            title = title.trim(),
            priority = priority,
            dueTime = dueTime.trim(),
            done = false,
            dueDate = dueDate.trim(),
            category = category,
            recurrence = recurrence,
            recurrenceRule = recurrence
        )
        mutate(KEY_TASKS) { list -> list.add(0, GrowthJsonCodec.taskToJson(task)) }
        return id
    }

    fun saveTask(task: Task) {
        mutate(KEY_TASKS) { list ->
            val idx = list.indexOfFirst { it.optString("id") == task.id }
            val json = GrowthJsonCodec.taskToJson(task)
            if (idx >= 0) list[idx] = json else list.add(0, json)
        }
    }

    fun setTaskDone(id: String, done: Boolean) {
        val existing = tasks().firstOrNull { it.id == id } ?: return
        val nextCompletedAt = if (done) todayIso() else ""
        saveTask(existing.copy(done = done, completedAtIso = nextCompletedAt, archived = if (!done) false else existing.archived))
        val rule = existing.recurrenceRule.ifBlank { existing.recurrence }
        if (done && !existing.done && rule != TaskRecurrence.NONE) {
            val nextDate = GrowthEngines.computeNextTaskRecurrenceDate(rule, existing.dueDate, todayIso(), existing.recurrenceIntervalDays)
            if (nextDate != null) {
                saveTask(
                    existing.copy(
                        id = UUID.randomUUID().toString(),
                        done = false,
                        archived = false,
                        completedAtIso = "",
                        dueDate = nextDate,
                        actualMinutes = 0,
                        focusedMinutes = 0
                    )
                )
            }
        }
    }

    fun restoreTask(task: Task) {
        mutate(KEY_TASKS) { list ->
            if (list.none { it.optString("id") == task.id }) {
                list.add(0, GrowthJsonCodec.taskToJson(task))
            }
        }
    }

    fun addTaskFocusMinutes(id: String, minutes: Int) {
        if (minutes <= 0) return
        val existing = tasks().firstOrNull { it.id == id } ?: return
        saveTask(existing.copy(focusedMinutes = existing.focusedMinutes + minutes, actualMinutes = existing.actualMinutes + minutes))
    }

    fun removeTask(id: String) = remove(KEY_TASKS, id)

    fun renameTask(id: String, newTitle: String) {
        val clean = newTitle.trim().take(160)
        if (clean.isEmpty()) return
        val existing = tasks().firstOrNull { it.id == id } ?: return
        saveTask(existing.copy(title = clean))
    }

    fun promoteSubtaskToStandalone(subtaskId: String) {
        val existing = tasks().firstOrNull { it.id == subtaskId } ?: return
        saveTask(existing.copy(parentTaskId = "", isInbox = false))
    }

    fun reorderSubtasks(parentTaskId: String, orderedChildIds: List<String>) {
        val all = tasks()
        val rank = orderedChildIds.withIndex().associate { it.value to it.index }
        val updated = all.map { t ->
            if (t.parentTaskId == parentTaskId && rank.containsKey(t.id)) {
                t.copy(sortOrder = rank[t.id] ?: t.sortOrder)
            } else t
        }
        val arr = JSONArray()
        updated.forEach { arr.put(GrowthJsonCodec.taskToJson(it)) }
        prefs.putRaw(KEY_TASKS, arr.toString())
    }

    fun collectTaskTree(rootId: String): List<Task> {
        val all = tasks()
        val visited = linkedSetOf(rootId)
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            all.forEach { t ->
                if (t.parentTaskId == cur && visited.add(t.id)) queue.add(t.id)
            }
        }
        return all.filter { visited.contains(it.id) }
    }

    fun removeTaskWithChildren(rootId: String): List<Task> {
        val tree = collectTaskTree(rootId)
        val ids = tree.map { it.id }.toSet()
        mutate(KEY_TASKS) { list -> list.removeAll { ids.contains(it.optString("id")) } }
        return tree
    }

    fun restoreTasks(tasksToRestore: List<Task>) {
        mutate(KEY_TASKS) { list ->
            val existingIds = list.map { it.optString("id") }.toMutableSet()
            tasksToRestore.forEach { t ->
                if (existingIds.add(t.id)) {
                    list.add(0, GrowthJsonCodec.taskToJson(t))
                }
            }
        }
    }

    fun smartTaskFilters(): List<SmartTaskFilter> = objects(KEY_SMART_FILTERS).map(GrowthJsonCodec::filterFromJson)

    fun saveSmartTaskFilter(filter: SmartTaskFilter) {
        mutate(KEY_SMART_FILTERS) { list ->
            val idx = list.indexOfFirst { it.optString("id") == filter.id }
            val json = GrowthJsonCodec.filterToJson(filter)
            if (idx >= 0) list[idx] = json else list.add(json)
        }
    }

    fun deleteSmartTaskFilter(id: String) = remove(KEY_SMART_FILTERS, id)

    fun taskTemplates(): List<TaskTemplate> = objects(KEY_TASK_TEMPLATES).map(GrowthJsonCodec::taskTemplateFromJson)

    fun saveTaskTemplate(tpl: TaskTemplate) {
        mutate(KEY_TASK_TEMPLATES) { list ->
            val idx = list.indexOfFirst { it.optString("id") == tpl.id }
            val json = GrowthJsonCodec.taskTemplateToJson(tpl)
            if (idx >= 0) list[idx] = json else list.add(json)
        }
    }

    fun deleteTaskTemplate(id: String) = remove(KEY_TASK_TEMPLATES, id)

    var autoRolloverOverdue: Boolean
        get() = prefs.raw(KEY_AUTO_ROLLOVER) == "true"
        set(value) = prefs.putRaw(KEY_AUTO_ROLLOVER, value.toString())

    fun runAutoRolloverOverdue(): Int {
        val result = GrowthEngines.applyAutoRolloverOverdue(tasks(), todayIso())
        if (result.rolledCount > 0) {
            val arr = JSONArray()
            result.tasks.forEach { arr.put(GrowthJsonCodec.taskToJson(it)) }
            prefs.putRaw(KEY_TASKS, arr.toString())
        }
        return result.rolledCount
    }

    // -------------------------------------------------------------------- goals
    fun goals(): List<Goal> = objects(KEY_GOALS).map(GrowthJsonCodec::goalFromJson)

    fun goalProgress(): Int {
        val goals = goals()
        return if (goals.isEmpty()) 0 else goals.sumOf { it.progressPercent } / goals.size
    }

    fun addGoal(
        title: String,
        category: String,
        targetDate: String,
        why: String,
        milestones: List<String>
    ) {
        if (title.isBlank()) return
        val ms = milestones.map { it.trim() }.filter { it.isNotEmpty() }.map {
            Milestone(id = UUID.randomUUID().toString(), title = it, done = false)
        }
        val goal = Goal(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            category = category,
            targetDate = targetDate.trim(),
            why = why.trim(),
            milestones = ms,
            activityLog = listOf(GoalActivityEntry(todayIso(), "Goal created"))
        )
        saveGoal(goal)
    }

    fun saveGoal(goal: Goal) {
        mutate(KEY_GOALS) { list ->
            val idx = list.indexOfFirst { it.optString("id") == goal.id }
            val json = GrowthJsonCodec.goalToJson(goal)
            if (idx >= 0) list[idx] = json else list.add(0, json)
        }
    }

    fun toggleMilestone(goalId: String, milestoneId: String) {
        val goal = goals().firstOrNull { it.id == goalId } ?: return
        val nextMs = goal.milestones.map { if (it.id == milestoneId) it.copy(done = !it.done) else it }
        val act = (listOf(GoalActivityEntry(todayIso(), "Toggled milestone")) + goal.activityLog).take(40)
        saveGoal(goal.copy(milestones = nextMs, activityLog = act))
    }

    fun addMilestone(goalId: String, title: String) {
        if (title.isBlank()) return
        val goal = goals().firstOrNull { it.id == goalId } ?: return
        val nextMs = goal.milestones + Milestone(id = UUID.randomUUID().toString(), title = title.trim(), done = false)
        saveGoal(goal.copy(milestones = nextMs))
    }

    fun removeGoal(id: String) = remove(KEY_GOALS, id)

    fun restoreGoal(goal: Goal) {
        mutate(KEY_GOALS) { list ->
            if (list.none { it.optString("id") == goal.id }) {
                list.add(0, GrowthJsonCodec.goalToJson(goal))
            }
        }
    }

    fun northStarGoalIds(): List<String> {
        val raw = prefs.raw(KEY_NORTH_STAR_IDS) ?: return emptyList()
        return runCatching { GrowthJsonCodec.stringList(JSONArray(raw)).take(3) }.getOrDefault(emptyList())
    }

    fun toggleNorthStarGoal(goalId: String): Boolean {
        val cur = northStarGoalIds().toMutableList()
        if (cur.contains(goalId)) {
            cur.remove(goalId)
            prefs.putRaw(KEY_NORTH_STAR_IDS, GrowthJsonCodec.jsonStringArray(cur, 3, 80).toString())
            goals().firstOrNull { it.id == goalId }?.let { saveGoal(it.copy(isNorthStar = false)) }
            return false
        }
        if (cur.size >= 3) return false
        cur.add(goalId)
        prefs.putRaw(KEY_NORTH_STAR_IDS, GrowthJsonCodec.jsonStringArray(cur, 3, 80).toString())
        goals().firstOrNull { it.id == goalId }?.let { saveGoal(it.copy(isNorthStar = true)) }
        return true
    }

    fun goalTemplates(): List<GoalTemplate> = objects(KEY_GOAL_TEMPLATES).map(GrowthJsonCodec::goalTemplateFromJson)

    fun saveGoalTemplate(tpl: GoalTemplate) {
        mutate(KEY_GOAL_TEMPLATES) { list ->
            val idx = list.indexOfFirst { it.optString("id") == tpl.id }
            val json = GrowthJsonCodec.goalTemplateToJson(tpl)
            if (idx >= 0) list[idx] = json else list.add(json)
        }
    }

    fun deleteGoalTemplate(id: String) = remove(KEY_GOAL_TEMPLATES, id)

    // -------------------------------------------------------------------- notes
    fun notes(): List<Note> = objects(KEY_NOTES).map { item ->
        val tagsArr = item.optJSONArray("tags")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it, "").takeIf { s -> s.isNotBlank() } }
        } ?: emptyList()
        Note(
            id = item.optString("id"),
            title = item.optString("title"),
            body = item.optString("body"),
            notebook = item.optString("notebook", Notebooks.DIARY),
            pinned = item.optBoolean("pinned", false),
            updatedDay = item.optLong("updatedDay", 0L),
            tags = NoteHelpers.normalizeTags(tagsArr),
            fontFamily = RichNoteHtml.normalizeFontFamily(item.optString("fontFamily", RichNoteHtml.FONT_SANS)),
            fontSize = RichNoteHtml.normalizeFontSize(item.optString("fontSize", RichNoteHtml.SIZE_BASE))
        )
    }.sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedDay })

    fun notes(notebook: String, query: String = "", tagFilter: String = ""): List<Note> {
        val needle = query.trim().lowercase()
        val tagNeedle = tagFilter.trim().lowercase()
        return notes().filter { note ->
            (notebook.isBlank() || note.notebook == notebook) &&
                (tagNeedle.isEmpty() || note.tags.any { it.equals(tagNeedle, ignoreCase = true) }) &&
                (needle.isEmpty() ||
                    note.title.lowercase().contains(needle) ||
                    RichNoteHtml.toPlainText(note.body).lowercase().contains(needle) ||
                    note.tags.any { it.lowercase().contains(needle) })
        }
    }

    fun addNote(
        title: String,
        body: String,
        notebook: String,
        fallbackTitle: String = "Untitled",
        tags: List<String> = emptyList(),
        fontFamily: String = RichNoteHtml.FONT_SANS,
        fontSize: String = RichNoteHtml.SIZE_BASE
    ): String? {
        if (title.isBlank() && RichNoteHtml.isEmptyContent(body)) return null
        val id = UUID.randomUUID().toString()
        val now = today()
        val cleanTags = NoteHelpers.normalizeTags(tags)
        val tagsJson = JSONArray().apply { cleanTags.forEach { put(it) } }
        val safeBody = RichNoteHtml.ensureHtml(body)
        mutate(KEY_NOTES) { list ->
            list.add(
                0,
                JSONObject()
                    .put("id", id)
                    .put("title", title.ifBlank { fallbackTitle })
                    .put("body", safeBody)
                    .put("notebook", notebook)
                    .put("pinned", false)
                    .put("updatedDay", now)
                    .put("tags", tagsJson)
                    .put("fontFamily", RichNoteHtml.normalizeFontFamily(fontFamily))
                    .put("fontSize", RichNoteHtml.normalizeFontSize(fontSize))
            )
        }
        return id
    }

    fun updateNote(
        id: String,
        title: String,
        body: String,
        notebook: String,
        pinned: Boolean,
        fallbackTitle: String = "Untitled",
        tags: List<String>? = null,
        fontFamily: String? = null,
        fontSize: String? = null
    ) {
        val safeBody = RichNoteHtml.ensureHtml(body)
        update(KEY_NOTES, id) { note ->
            note.put("title", title.ifBlank { fallbackTitle })
            note.put("body", safeBody)
            note.put("notebook", notebook)
            note.put("pinned", pinned)
            note.put("updatedDay", today())
            if (tags != null) {
                val tagsJson = JSONArray().apply { NoteHelpers.normalizeTags(tags).forEach { put(it) } }
                note.put("tags", tagsJson)
            }
            if (fontFamily != null) note.put("fontFamily", RichNoteHtml.normalizeFontFamily(fontFamily))
            if (fontSize != null) note.put("fontSize", RichNoteHtml.normalizeFontSize(fontSize))
        }
    }

    fun toggleNotePinned(id: String) {
        update(KEY_NOTES, id) { note -> note.put("pinned", !note.optBoolean("pinned", false)) }
    }

    fun removeNote(id: String) = remove(KEY_NOTES, id)

    // ---------------------------------------------------------------- analytics
    /** Streak value and habit completion rate for each of the last 30 days. */
    fun last30Days(): List<DayProgress> {
        val end = today()
        val cleanDays = cleanDays()
        val habits = habits().filter { !it.archived }
        val currentStreak = prefs.streak
        return (29 downTo 0).map { offset ->
            val day = end - offset
            val dayIso = TaskScheduler.todayIso(day)
            var running = 0
            if (cleanDays.contains(day)) {
                var cursor = day
                while (cleanDays.contains(cursor)) {
                    running += 1
                    cursor -= 1
                }
            } else if (offset == 0 && currentStreak > 0) {
                running = currentStreak
            }
            val done = habits.count {
                val st = GrowthEngines.getHabitDayStatus(it, dayIso)
                st == HabitLogStatus.FULL || st == HabitLogStatus.MIN || st == "freeze"
            }
            DayProgress(
                day = day,
                cleanStreakDay = running,
                habitPercent = if (habits.isEmpty()) 0 else Math.round(done * 100f / habits.size)
            )
        }
    }

    // ------------------------------------------------------------------ storage
    private fun objects(key: String): List<JSONObject> {
        val raw = prefs.raw(key) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    private fun longArray(key: String): List<Long> {
        val raw = prefs.raw(key) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                if (array.isNull(index)) null else array.optLong(index, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
            }
        }.getOrDefault(emptyList()).filter { it > 0L }
    }

    private fun putLongArray(key: String, values: Collection<Long>) {
        val array = JSONArray()
        values.sorted().forEach { array.put(it) }
        prefs.putRaw(key, array.toString())
    }

    private fun mutate(key: String, block: (MutableList<JSONObject>) -> Unit) {
        val list = objects(key).toMutableList()
        block(list)
        val array = JSONArray()
        list.forEach { array.put(it) }
        prefs.putRaw(key, array.toString())
    }

    private fun update(key: String, id: String, block: (JSONObject) -> Unit) {
        mutate(key) { list -> list.firstOrNull { it.optString("id") == id }?.let(block) }
    }

    private fun remove(key: String, id: String) {
        mutate(key) { list -> list.removeAll { it.optString("id") == id } }
    }

    fun replaceStateFromCloud(
        cleanStreakDays: Int,
        longestCleanStreakDays: Int,
        lastCleanDay: Long,
        cleanDays: List<Long>,
        urgeVictoriesCount: Int,
        whyText: String,
        habits: List<Habit>,
        tasks: List<Task>,
        goals: List<Goal>,
        notes: List<Note>,
        slipLogs: List<SlipLog>,
        habitStacks: List<HabitStack>? = null,
        habitSettings: HabitSettings? = null,
        smartTaskFilters: List<SmartTaskFilter>? = null,
        taskTemplates: List<TaskTemplate>? = null,
        autoRollover: Boolean? = null,
        goalTemplates: List<GoalTemplate>? = null,
        northStarIds: List<String>? = null
    ) {
        prefs.streak = cleanStreakDays.coerceIn(0, 36_500)
        prefs.bestStreak = maxOf(longestCleanStreakDays.coerceIn(0, 36_500), prefs.streak)
        prefs.lastCleanDay = lastCleanDay.coerceAtLeast(0L)
        putLongArray(KEY_CLEAN_DAYS, cleanDays.filter { it > 0L }.distinct().takeLast(366))
        urgeVictories = urgeVictoriesCount.coerceIn(0, 1_000_000)
        whyIStarted = whyText.trim().take(2000)

        val habitsArr = JSONArray()
        habits.take(50).forEach { habitsArr.put(GrowthJsonCodec.habitToJson(it.copy(id = it.id.ifBlank { UUID.randomUUID().toString() }))) }
        prefs.putRaw(KEY_HABITS, habitsArr.toString())

        val tasksArr = JSONArray()
        tasks.take(150).forEach { tasksArr.put(GrowthJsonCodec.taskToJson(it.copy(id = it.id.ifBlank { UUID.randomUUID().toString() }))) }
        prefs.putRaw(KEY_TASKS, tasksArr.toString())

        val goalsArr = JSONArray()
        goals.take(40).forEach { goalsArr.put(GrowthJsonCodec.goalToJson(it.copy(id = it.id.ifBlank { UUID.randomUUID().toString() }))) }
        prefs.putRaw(KEY_GOALS, goalsArr.toString())

        val notesArr = JSONArray()
        notes.take(100).forEach { n ->
            val tagsArr = JSONArray().apply { NoteHelpers.normalizeTags(n.tags).forEach { put(it) } }
            notesArr.put(
                JSONObject()
                    .put("id", n.id.ifBlank { UUID.randomUUID().toString() })
                    .put("title", n.title.trim().take(160))
                    .put("body", RichNoteHtml.ensureHtml(n.body))
                    .put("notebook", n.notebook.ifBlank { Notebooks.NOTES })
                    .put("pinned", n.pinned)
                    .put("updatedDay", n.updatedDay.coerceAtLeast(0L))
                    .put("tags", tagsArr)
                    .put("fontFamily", RichNoteHtml.normalizeFontFamily(n.fontFamily))
                    .put("fontSize", RichNoteHtml.normalizeFontSize(n.fontSize))
            )
        }
        prefs.putRaw(KEY_NOTES, notesArr.toString())

        val slipsArr = JSONArray()
        slipLogs.take(100).forEach { s ->
            slipsArr.put(
                JSONObject()
                    .put("id", s.id.ifBlank { UUID.randomUUID().toString() })
                    .put("atMs", s.atMs.coerceAtLeast(0L))
                    .put("trigger", s.trigger.trim().take(120))
                    .put("reflection", s.reflection.trim().take(600))
                    .put("previousStreakDays", s.previousStreakDays.coerceAtLeast(0))
            )
        }
        prefs.putRaw(KEY_SLIP_LOGS, slipsArr.toString())

        if (habitStacks != null) {
            val arr = JSONArray()
            habitStacks.take(20).forEach { arr.put(GrowthJsonCodec.stackToJson(it)) }
            prefs.putRaw(KEY_HABIT_STACKS, arr.toString())
        }
        if (habitSettings != null) updateHabitSettings(habitSettings)
        if (smartTaskFilters != null) {
            val arr = JSONArray()
            smartTaskFilters.take(20).forEach { arr.put(GrowthJsonCodec.filterToJson(it)) }
            prefs.putRaw(KEY_SMART_FILTERS, arr.toString())
        }
        if (taskTemplates != null) {
            val arr = JSONArray()
            taskTemplates.take(30).forEach { arr.put(GrowthJsonCodec.taskTemplateToJson(it)) }
            prefs.putRaw(KEY_TASK_TEMPLATES, arr.toString())
        }
        if (autoRollover != null) autoRolloverOverdue = autoRollover
        if (goalTemplates != null) {
            val arr = JSONArray()
            goalTemplates.take(20).forEach { arr.put(GrowthJsonCodec.goalTemplateToJson(it)) }
            prefs.putRaw(KEY_GOAL_TEMPLATES, arr.toString())
        }
        if (northStarIds != null) {
            prefs.putRaw(KEY_NORTH_STAR_IDS, GrowthJsonCodec.jsonStringArray(northStarIds, 3, 80).toString())
        }
    }

    companion object {
        private const val KEY_HABITS = "habits"
        private const val KEY_TASKS = "tasks"
        private const val KEY_GOALS = "goals"
        private const val KEY_NOTES = "notes"
        private const val KEY_FOCUS_SESSIONS = "focus_sessions"
        private const val KEY_CLEAN_DAYS = "clean_days"
        private const val KEY_URGE_VICTORIES = "urge_victories"
        private const val KEY_WHY = "why_i_started"
        private const val KEY_SLIP_LOGS = "slip_logs_json"
        private const val KEY_HABIT_STACKS = "habit_stacks"
        private const val KEY_HABIT_SETTINGS = "habit_settings"
        private const val KEY_SMART_FILTERS = "smart_task_filters"
        private const val KEY_TASK_TEMPLATES = "task_templates"
        private const val KEY_AUTO_ROLLOVER = "auto_rollover_overdue"
        private const val KEY_GOAL_TEMPLATES = "goal_templates"
        private const val KEY_NORTH_STAR_IDS = "north_star_goal_ids"
    }
}
