package com.kiosk.launcher.selfimprovement

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class GroupedTasks(
    val today: List<Task>,
    val upcoming: List<Task>,
    val completed: List<Task>
)

/** Pure scheduling & recurrence rules for Focus Tasks. */
object TaskScheduler {

    fun todayIso(epochDay: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = epochDay * 86_400_000L
        }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun groupTasks(tasks: List<Task>, todayIso: String): GroupedTasks {
        val today = mutableListOf<Task>()
        val upcoming = mutableListOf<Task>()
        val completed = mutableListOf<Task>()
        tasks.forEach { task ->
            when {
                task.done -> completed.add(task)
                task.dueDate.isBlank() || task.dueDate <= todayIso -> today.add(task)
                else -> upcoming.add(task)
            }
        }
        val priorityOrder = { p: String ->
            when (p) {
                TaskPriorities.HIGH -> 0
                TaskPriorities.MEDIUM -> 1
                else -> 2
            }
        }
        today.sortWith(compareBy({ priorityOrder(it.priority) }, { it.dueTime }))
        upcoming.sortWith(compareBy({ it.dueDate }, { priorityOrder(it.priority) }))
        return GroupedTasks(today = today, upcoming = upcoming, completed = completed)
    }

    fun nextDueDateIso(currentDueDateIso: String, recurrence: String, todayIso: String): String? {
        if (recurrence == TaskRecurrence.NONE) return null
        val baseIso = currentDueDateIso.ifBlank { todayIso }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val parsed = runCatching { sdf.parse(baseIso) }.getOrNull() ?: return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = parsed }
        when (recurrence) {
            TaskRecurrence.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
            TaskRecurrence.WEEKLY -> cal.add(Calendar.DAY_OF_YEAR, 7)
            TaskRecurrence.WEEKDAYS -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                    cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                )
            }
            else -> return null
        }
        return sdf.format(cal.time)
    }
}

enum class HabitDayStatus {
    DONE,
    GRACE,
    MISSED
}

data class HabitDayCell(
    val epochDay: Long,
    val status: HabitDayStatus,
    val isToday: Boolean
)

/** Pure habit heatmap and grace-day streak calculations. */
object HabitAnalytics {

    fun last30Heatmap(habit: Habit, anchorDay: Long): List<Boolean> {
        val set = habit.days.toSet()
        return (29 downTo 0).map { offset -> set.contains(anchorDay - offset) }
    }

    fun cells30(habit: Habit, anchorDay: Long): List<HabitDayCell> {
        val set = habit.days.toSet()
        return (29 downTo 0).map { offset ->
            val day = anchorDay - offset
            val status = when {
                set.contains(day) -> HabitDayStatus.DONE
                habit.graceDayEpochDay > 0L && habit.graceDayEpochDay == day -> HabitDayStatus.GRACE
                else -> HabitDayStatus.MISSED
            }
            HabitDayCell(epochDay = day, status = status, isToday = offset == 0)
        }
    }

    fun completionRate30(habit: Habit, anchorDay: Long): Int {
        val completed = last30Heatmap(habit, anchorDay).count { it }
        return Math.round(completed * 100f / 30f)
    }

    /**
     * Counts consecutive completed days ending at [anchorDay] (or yesterday while today is open),
     * bridging a single missed day protected by [Habit.graceDayEpochDay].
     */
    fun streakWithGrace(habit: Habit, anchorDay: Long): Int {
        val days = habit.days.toSet()
        val grace = habit.graceDayEpochDay
        val start = when {
            days.contains(anchorDay) -> anchorDay
            grace == anchorDay -> anchorDay
            days.contains(anchorDay - 1) || grace == anchorDay - 1 -> anchorDay - 1
            else -> return 0
        }
        var cursor = start
        var streak = 0
        while (days.contains(cursor) || (grace > 0L && cursor == grace)) {
            streak += 1
            cursor -= 1
        }
        return streak
    }

    fun canUseGraceToday(habit: Habit, todayDay: Long): Boolean {
        if (habit.days.contains(todayDay)) return false
        if (habit.graceDayEpochDay == todayDay) return false
        // Allow one grace day per 7-day window.
        return habit.graceDayEpochDay <= 0L || (todayDay - habit.graceDayEpochDay) >= 7L
    }

    fun completedThisWeek(habit: Habit, todayDay: Long): Int {
        val set = habit.days.toSet()
        return (0..6).count { offset ->
            val d = todayDay - offset
            set.contains(d) || (habit.graceDayEpochDay > 0L && d == habit.graceDayEpochDay)
        }
    }
}

/** Pure analytics for focus sessions, peak hours, focus score, and goal countdowns. */
object FocusAnalytics {

    fun peakHourMinutes(sessions: List<FocusSessionEntry>): IntArray {
        val bins = IntArray(24)
        sessions.forEach { entry ->
            if (entry.hourOfDay in 0..23 && entry.minutes > 0) {
                bins[entry.hourOfDay] += entry.minutes
            }
        }
        return bins
    }

    fun bestFocusHour(sessions: List<FocusSessionEntry>): Int? {
        val bins = peakHourMinutes(sessions)
        var bestHour = -1
        var bestMinutes = 0
        for (h in 0..23) {
            if (bins[h] > bestMinutes) {
                bestMinutes = bins[h]
                bestHour = h
            }
        }
        return if (bestHour >= 0) bestHour else null
    }

    /**
     * Weighted 0..100 Focus Score combining habits (40%), deep focus vs 60m goal (35%),
     * clean streak momentum (15%), and resisted urges/blocks resilience (10%).
     */
    fun focusScore(
        streakDays: Int,
        habitPercentToday: Int,
        focusMinutesToday: Int,
        urgeVictories: Int
    ): Int {
        val habitPart = habitPercentToday.coerceIn(0, 100) * 0.40f
        val focusPart = (focusMinutesToday.coerceIn(0, 60) * 100f / 60f) * 0.35f
        val streakPart = (streakDays.coerceIn(0, 30) * 100f / 30f) * 0.15f
        val urgePart = (urgeVictories.coerceIn(0, 5) * 100f / 5f) * 0.10f
        return Math.round(habitPart + focusPart + streakPart + urgePart).coerceIn(0, 100)
    }

    fun daysUntilTarget(targetDateIso: String, todayIso: String): Int? {
        if (targetDateIso.isBlank()) return null
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val target = runCatching { sdf.parse(targetDateIso) }.getOrNull() ?: return null
        val today = runCatching { sdf.parse(todayIso) }.getOrNull() ?: return null
        return ((target.time - today.time) / 86_400_000L).toInt()
    }
}

/** Pure helpers for Note tags and metrics. */
object NoteHelpers {
    fun normalizeTags(raw: List<String>): List<String> = raw
        .map { it.trim().lowercase(Locale.ROOT).removePrefix("#").take(24) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(8)

    fun parseTagsCsv(csv: String): List<String> =
        normalizeTags(csv.split(',', '،', ' '))

    fun collectAllTags(notes: List<Note>): List<String> = notes
        .flatMap { it.tags }
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() }
        .distinct()
        .sorted()

    fun wordCount(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).count { it.isNotEmpty() }
    }
}
