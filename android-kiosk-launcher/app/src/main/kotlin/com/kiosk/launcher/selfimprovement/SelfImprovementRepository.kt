package com.kiosk.launcher.selfimprovement

import android.content.Context
import com.kiosk.launcher.data.KioskPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/**
 * Habits, tasks, goals, focus sessions, clean days, urges and notes.
 *
 * Everything is stored as JSON in shared preferences so the app stays
 * account-free, offline-first and survives process death.
 */
class SelfImprovementRepository(
    context: Context,
    /** Overridable so unit tests can pin "today" instead of racing the wall clock. */
    private val todayProvider: () -> Long = { KioskPreferences.localEpochDay() }
) {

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
        recordFocusSession(minutes, FocusModes.PRESET, "")
    }

    fun recordFocusSession(
        minutes: Int,
        mode: String = FocusModes.PRESET,
        linkedTaskId: String = ""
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
        // Keep the most recent 240 sessions.
        val trimmed = JSONArray()
        val start = (array.length() - 240).coerceAtLeast(0)
        for (i in start until array.length()) {
            trimmed.put(array.get(i))
        }
        prefs.putRaw(KEY_FOCUS_SESSIONS, trimmed.toString())
        if (linkedTaskId.isNotBlank()) {
            addTaskFocusMinutes(linkedTaskId, minutes)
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
        return focusSessions()
            .filter { it.day == day }
            .sumOf { it.minutes }
    }

    fun todayFocusSessionsCount(): Int {
        val day = today()
        return focusSessions().count { it.day == day }
    }

    fun weeklyFocusMinutes(): Int {
        val end = today()
        return focusSessions()
            .filter { it.day in (end - 6)..end }
            .sumOf { it.minutes }
    }

    // ------------------------------------------------------------------- habits
    fun habits(): List<Habit> = objects(KEY_HABITS).map { item ->
        Habit(
            id = item.optString("id"),
            title = item.optString("title"),
            category = item.optString("category", HabitCategories.RECOVERY),
            days = item.optJSONArray("days")?.let { array ->
                (0 until array.length()).mapNotNull {
                    array.optLong(it, Long.MIN_VALUE).takeIf { d -> d != Long.MIN_VALUE }
                }
            } ?: emptyList(),
            weeklyTarget = item.optInt("weeklyTarget", 7).coerceIn(1, 7),
            reminderHour = item.optInt("reminderHour", -1).coerceIn(-1, 23),
            reminderMinute = item.optInt("reminderMinute", 0).coerceIn(0, 59),
            graceDayEpochDay = item.optLong("graceDayEpochDay", 0L).coerceAtLeast(0L)
        )
    }

    fun addHabit(
        title: String,
        category: String = HabitCategories.RECOVERY,
        weeklyTarget: Int = 7,
        reminderHour: Int = -1,
        reminderMinute: Int = 0
    ): String? {
        if (title.isBlank()) return null
        val id = UUID.randomUUID().toString()
        mutate(KEY_HABITS) { list ->
            list.add(
                JSONObject()
                    .put("id", id)
                    .put("title", title.trim())
                    .put("category", category)
                    .put("days", JSONArray())
                    .put("weeklyTarget", weeklyTarget.coerceIn(1, 7))
                    .put("reminderHour", reminderHour.coerceIn(-1, 23))
                    .put("reminderMinute", reminderMinute.coerceIn(0, 59))
                    .put("graceDayEpochDay", 0L)
            )
        }
        return id
    }

    fun toggleHabitDay(habitId: String, day: Long = today()) {
        update(KEY_HABITS, habitId) { item ->
            val days = item.optJSONArray("days")?.let { array ->
                (0 until array.length()).mapNotNull {
                    array.optLong(it, Long.MIN_VALUE).takeIf { d -> d != Long.MIN_VALUE }
                }
            }?.toMutableSet() ?: mutableSetOf()
            if (!days.add(day)) days.remove(day)
            val array = JSONArray()
            days.sorted().forEach { array.put(it) }
            item.put("days", array)
        }
    }

    fun useHabitGraceDay(habitId: String, day: Long = today()): Boolean {
        val target = habits().firstOrNull { it.id == habitId } ?: return false
        if (!HabitAnalytics.canUseGraceToday(target, day)) return false
        update(KEY_HABITS, habitId) { item ->
            item.put("graceDayEpochDay", day)
        }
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
        val habits = habits()
        val day = today()
        return HabitProgress(
            habits.count { it.days.contains(day) || it.graceDayEpochDay == day },
            habits.size
        )
    }

    /** Consecutive completed days ending today (or yesterday when today is still open). */
    fun habitStreak(habit: Habit, anchor: Long = today()): Int =
        HabitAnalytics.streakWithGrace(habit, anchor)

    // -------------------------------------------------------------------- tasks
    fun tasks(): List<Task> = objects(KEY_TASKS).map { item ->
        Task(
            id = item.optString("id"),
            title = item.optString("title"),
            priority = item.optString("priority", TaskPriorities.MEDIUM),
            dueTime = item.optString("dueTime", ""),
            done = item.optBoolean("done", false),
            dueDate = item.optString("dueDate", ""),
            category = item.optString("category", TaskCategories.GENERAL),
            recurrence = item.optString("recurrence", TaskRecurrence.NONE),
            focusedMinutes = item.optInt("focusedMinutes", 0).coerceAtLeast(0)
        )
    }

    fun tasks(filter: String = TaskFilters.ALL): List<Task> {
        val all = tasks()
        return when (filter) {
            TaskFilters.ACTIVE -> all.filter { !it.done }
            TaskFilters.COMPLETED -> all.filter { it.done }
            else -> all
        }
    }

    fun groupedTasks(): GroupedTasks = TaskScheduler.groupTasks(tasks(), todayIso())

    fun openTasks(): Int = tasks().count { !it.done }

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
        mutate(KEY_TASKS) { list ->
            list.add(
                0,
                JSONObject()
                    .put("id", id)
                    .put("title", title.trim())
                    .put("priority", priority)
                    .put("dueTime", dueTime.trim())
                    .put("dueDate", dueDate.trim())
                    .put("category", category)
                    .put("recurrence", recurrence)
                    .put("focusedMinutes", 0)
                    .put("done", false)
            )
        }
        return id
    }

    fun setTaskDone(id: String, done: Boolean) {
        if (!done) {
            update(KEY_TASKS, id) { it.put("done", false) }
            return
        }
        val existing = tasks().firstOrNull { it.id == id } ?: return
        update(KEY_TASKS, id) { it.put("done", true) }
        if (!existing.done && existing.recurrence != TaskRecurrence.NONE) {
            val nextDate = TaskScheduler.nextDueDateIso(existing.dueDate, existing.recurrence, todayIso())
            if (nextDate != null) {
                addTask(
                    title = existing.title,
                    priority = existing.priority,
                    dueTime = existing.dueTime,
                    dueDate = nextDate,
                    category = existing.category,
                    recurrence = existing.recurrence
                )
            }
        }
    }

    fun restoreTask(task: Task) {
        mutate(KEY_TASKS) { list ->
            if (list.none { it.optString("id") == task.id }) {
                list.add(
                    0,
                    JSONObject()
                        .put("id", task.id)
                        .put("title", task.title)
                        .put("priority", task.priority)
                        .put("dueTime", task.dueTime)
                        .put("dueDate", task.dueDate)
                        .put("category", task.category)
                        .put("recurrence", task.recurrence)
                        .put("focusedMinutes", task.focusedMinutes)
                        .put("done", task.done)
                )
            }
        }
    }

    fun addTaskFocusMinutes(id: String, minutes: Int) {
        if (minutes <= 0) return
        update(KEY_TASKS, id) { item ->
            item.put("focusedMinutes", item.optInt("focusedMinutes", 0) + minutes)
        }
    }

    fun removeTask(id: String) = remove(KEY_TASKS, id)

    // -------------------------------------------------------------------- goals
    fun goals(): List<Goal> = objects(KEY_GOALS).map { item ->
        val milestones = item.optJSONArray("milestones")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { ms ->
                    Milestone(ms.optString("id"), ms.optString("title"), ms.optBoolean("done", false))
                }
            }
        } ?: emptyList()
        Goal(
            id = item.optString("id"),
            title = item.optString("title"),
            category = item.optString("category", GoalCategories.RECOVERY),
            targetDate = item.optString("targetDate", ""),
            why = item.optString("why", ""),
            milestones = milestones
        )
    }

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
        val milestoneArray = JSONArray()
        milestones.map { it.trim() }.filter { it.isNotEmpty() }.forEach { label ->
            milestoneArray.put(
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("title", label)
                    .put("done", false)
            )
        }
        mutate(KEY_GOALS) { list ->
            list.add(
                0,
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("title", title.trim())
                    .put("category", category)
                    .put("targetDate", targetDate.trim())
                    .put("why", why.trim())
                    .put("milestones", milestoneArray)
            )
        }
    }

    fun toggleMilestone(goalId: String, milestoneId: String) {
        update(KEY_GOALS, goalId) { goal ->
            val array = goal.optJSONArray("milestones") ?: return@update
            for (index in 0 until array.length()) {
                val ms = array.optJSONObject(index) ?: continue
                if (ms.optString("id") == milestoneId) {
                    ms.put("done", !ms.optBoolean("done", false))
                }
            }
            goal.put("milestones", array)
        }
    }

    fun addMilestone(goalId: String, title: String) {
        if (title.isBlank()) return
        update(KEY_GOALS, goalId) { goal ->
            val array = goal.optJSONArray("milestones") ?: JSONArray()
            array.put(
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("title", title.trim())
                    .put("done", false)
            )
            goal.put("milestones", array)
        }
    }

    fun removeGoal(id: String) = remove(KEY_GOALS, id)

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
            if (fontFamily != null) {
                note.put("fontFamily", RichNoteHtml.normalizeFontFamily(fontFamily))
            }
            if (fontSize != null) {
                note.put("fontSize", RichNoteHtml.normalizeFontSize(fontSize))
            }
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
        val habits = habits()
        val currentStreak = prefs.streak
        return (29 downTo 0).map { offset ->
            val day = end - offset
            var running = 0
            if (cleanDays.contains(day)) {
                var cursor = day
                while (cleanDays.contains(cursor)) {
                    running += 1
                    cursor -= 1
                }
            } else if (offset == 0 && currentStreak > 0) {
                // Today is not logged yet: keep yesterday's streak visible.
                running = currentStreak
            }
            val done = habits.count { it.days.contains(day) || (it.graceDayEpochDay > 0L && it.graceDayEpochDay == day) }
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
                if (array.isNull(index)) null else array.optLong(index, Long.MIN_VALUE)
                    .takeIf { it != Long.MIN_VALUE }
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
        mutate(key) { list ->
            list.firstOrNull { it.optString("id") == id }?.let(block)
        }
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
        slipLogs: List<SlipLog>
    ) {
        prefs.streak = cleanStreakDays.coerceIn(0, 36_500)
        prefs.bestStreak = maxOf(longestCleanStreakDays.coerceIn(0, 36_500), prefs.streak)
        prefs.lastCleanDay = lastCleanDay.coerceAtLeast(0L)
        putLongArray(KEY_CLEAN_DAYS, cleanDays.filter { it > 0L }.distinct().takeLast(366))
        urgeVictories = urgeVictoriesCount.coerceIn(0, 1_000_000)
        whyIStarted = whyText.trim().take(2000)

        val habitsArr = JSONArray()
        habits.take(50).forEach { h ->
            val daysArr = JSONArray()
            h.days.distinct().sorted().takeLast(180).forEach { daysArr.put(it) }
            habitsArr.put(
                JSONObject()
                    .put("id", h.id.ifBlank { UUID.randomUUID().toString() })
                    .put("title", h.title.trim().take(120))
                    .put("category", h.category.ifBlank { HabitCategories.RECOVERY })
                    .put("days", daysArr)
                    .put("weeklyTarget", h.weeklyTarget.coerceIn(1, 7))
                    .put("reminderHour", h.reminderHour.coerceIn(-1, 23))
                    .put("reminderMinute", h.reminderMinute.coerceIn(0, 59))
                    .put("graceDayEpochDay", h.graceDayEpochDay.coerceAtLeast(0L))
            )
        }
        prefs.putRaw(KEY_HABITS, habitsArr.toString())

        val tasksArr = JSONArray()
        tasks.take(150).forEach { t ->
            tasksArr.put(
                JSONObject()
                    .put("id", t.id.ifBlank { UUID.randomUUID().toString() })
                    .put("title", t.title.trim().take(160))
                    .put("priority", t.priority.ifBlank { TaskPriorities.MEDIUM })
                    .put("dueTime", t.dueTime.trim().take(16))
                    .put("dueDate", t.dueDate.trim().take(16))
                    .put("category", t.category.ifBlank { TaskCategories.GENERAL })
                    .put("recurrence", t.recurrence.ifBlank { TaskRecurrence.NONE })
                    .put("focusedMinutes", t.focusedMinutes.coerceAtLeast(0))
                    .put("done", t.done)
            )
        }
        prefs.putRaw(KEY_TASKS, tasksArr.toString())

        val goalsArr = JSONArray()
        goals.take(40).forEach { g ->
            val msArr = JSONArray()
            g.milestones.take(30).forEach { m ->
                msArr.put(
                    JSONObject()
                        .put("id", m.id.ifBlank { UUID.randomUUID().toString() })
                        .put("title", m.title.trim().take(120))
                        .put("done", m.done)
                )
            }
            goalsArr.put(
                JSONObject()
                    .put("id", g.id.ifBlank { UUID.randomUUID().toString() })
                    .put("title", g.title.trim().take(140))
                    .put("category", g.category.ifBlank { GoalCategories.RECOVERY })
                    .put("targetDate", g.targetDate.trim().take(20))
                    .put("why", g.why.trim().take(400))
                    .put("milestones", msArr)
            )
        }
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
    }
}
