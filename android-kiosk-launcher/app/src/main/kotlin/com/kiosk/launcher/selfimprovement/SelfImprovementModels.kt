package com.kiosk.launcher.selfimprovement

/** Habit categories shared by the habit tracker and the website workspace. */
object HabitCategories {
    const val RECOVERY = "Recovery"
    const val DISCIPLINE = "Discipline"
    const val FOCUS = "Focus"
    const val HEALTH = "Health"
    val ALL = listOf(RECOVERY, DISCIPLINE, FOCUS, HEALTH)
}

object GoalCategories {
    const val RECOVERY = "Recovery"
    const val FITNESS = "Fitness"
    const val CAREER = "Career & Study"
    const val MINDSET = "Mindset"
    val ALL = listOf(RECOVERY, FITNESS, CAREER, MINDSET)
}

object TaskPriorities {
    const val HIGH = "High"
    const val MEDIUM = "Medium"
    const val LOW = "Low"
    val ALL = listOf(HIGH, MEDIUM, LOW)
}

object TaskCategories {
    const val GENERAL = "General"
    const val RECOVERY = "Recovery"
    const val WORK = "Work"
    const val HEALTH = "Health"
    const val LEARNING = "Learning"
    val ALL = listOf(GENERAL, RECOVERY, WORK, HEALTH, LEARNING)
}

object TaskRecurrence {
    const val NONE = "none"
    const val DAILY = "daily"
    const val WEEKDAYS = "weekdays"
    const val WEEKLY = "weekly"
    val ALL = listOf(NONE, DAILY, WEEKDAYS, WEEKLY)
}

object TaskFilters {
    const val ALL = "all"
    const val ACTIVE = "active"
    const val COMPLETED = "completed"
}

object Notebooks {
    const val DIARY = "Diary"
    const val GOALS = "Goals & Vision"
    const val URGE = "Urge Reflection"
    const val NOTES = "Notes"
    val ALL = listOf(DIARY, GOALS, URGE, NOTES)
}

object FocusModes {
    const val PRESET = "preset"
    const val POMODORO = "pomodoro"
    const val FLOWTIME = "flowtime"
    val ALL = listOf(PRESET, POMODORO, FLOWTIME)
}

object FocusPhases {
    const val FOCUS = "focus"
    const val BREAK = "break"
}

object AmbientSounds {
    const val OFF = "off"
    const val RAIN = "rain"
    const val BROWN = "brown"
    const val WHITE = "white"
    val ALL = listOf(OFF, RAIN, BROWN, WHITE)
}

data class Habit(
    val id: String,
    val title: String,
    val category: String,
    /** Local calendar epoch days this habit was completed. */
    val days: List<Long>,
    val weeklyTarget: Int = 7,
    /** 0..23 when scheduled, or -1 when reminders are off. */
    val reminderHour: Int = -1,
    val reminderMinute: Int = 0,
    /** Local epoch day protected by a weekly grace/freeze day (0 if unused). */
    val graceDayEpochDay: Long = 0L
)

data class Task(
    val id: String,
    val title: String,
    val priority: String,
    val dueTime: String,
    val done: Boolean,
    /** ISO local date (YYYY-MM-DD), empty when unscheduled (shown in Today). */
    val dueDate: String = "",
    val category: String = TaskCategories.GENERAL,
    val recurrence: String = TaskRecurrence.NONE,
    val focusedMinutes: Int = 0
)

data class Milestone(val id: String, val title: String, val done: Boolean)

data class Goal(
    val id: String,
    val title: String,
    val category: String,
    val targetDate: String,
    val why: String,
    val milestones: List<Milestone>
) {
    val progressPercent: Int
        get() = if (milestones.isEmpty()) 0
        else Math.round(milestones.count { it.done } * 100f / milestones.size)
}

data class Note(
    val id: String,
    val title: String,
    val body: String,
    val notebook: String,
    val pinned: Boolean,
    val updatedDay: Long,
    val tags: List<String> = emptyList(),
    val fontFamily: String = RichNoteHtml.FONT_SANS,
    val fontSize: String = RichNoteHtml.SIZE_BASE
)

data class FocusSessionEntry(
    val day: Long,
    val hourOfDay: Int,
    val minutes: Int,
    val mode: String = FocusModes.PRESET,
    val linkedTaskId: String = "",
    val atMs: Long = 0L
)

/** One day of the 30-day progress charts. */
data class DayProgress(
    val day: Long,
    val cleanStreakDay: Int,
    val habitPercent: Int
)

data class HabitProgress(val completed: Int, val total: Int)

object RecoveryMilestones {
    val ALL = listOf(1, 3, 7, 14, 30, 90)

    fun unlockedFor(bestStreak: Int): List<Int> = ALL.filter { bestStreak >= it }
}

data class SlipLog(
    val id: String,
    val atMs: Long,
    val trigger: String,
    val reflection: String,
    val previousStreakDays: Int
)
