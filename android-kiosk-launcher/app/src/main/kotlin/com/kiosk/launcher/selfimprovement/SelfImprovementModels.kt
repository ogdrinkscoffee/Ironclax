package com.kiosk.launcher.selfimprovement

/** Habit categories shared by the habit tracker and the website workspace. */
object HabitCategories {
    const val RECOVERY = "Recovery"
    const val DISCIPLINE = "Discipline"
    const val FOCUS = "Focus"
    const val HEALTH = "Health"
    val ALL = listOf(RECOVERY, DISCIPLINE, FOCUS, HEALTH)
}

object HabitModes {
    const val BUILD = "build"
    const val QUIT = "quit"
    const val NEUTRAL = "neutral"
    val ALL = listOf(BUILD, QUIT, NEUTRAL)
}

object HabitTargetTypes {
    const val BOOLEAN = "boolean"
    const val NUMERIC = "numeric"
    const val TIMER = "timer"
    val ALL = listOf(BOOLEAN, NUMERIC, TIMER)
}

object HabitTimeOfDay {
    const val MORNING = "morning"
    const val AFTERNOON = "afternoon"
    const val EVENING = "evening"
    const val ANYTIME = "anytime"
    val ALL = listOf(MORNING, AFTERNOON, EVENING, ANYTIME)
}

object HabitScheduleTypes {
    const val DAILY = "daily"
    const val WEEKDAYS = "weekdays"
    const val WEEKLY_COUNT = "weekly_count"
    const val INTERVAL = "interval"
    val ALL = listOf(DAILY, WEEKDAYS, WEEKLY_COUNT, INTERVAL)
}

object HabitLogStatus {
    const val FULL = "full"
    const val MIN = "min"
    const val MISSED = "missed"
    val ALL = listOf(FULL, MIN, MISSED)
}

object HabitMoods {
    const val GREAT = "great"
    const val GOOD = "good"
    const val OKAY = "okay"
    const val LOW = "low"
    const val STRESSED = "stressed"
    val ALL = listOf(GREAT, GOOD, OKAY, LOW, STRESSED)
}

object GoalCategories {
    const val RECOVERY = "Recovery"
    const val FITNESS = "Fitness"
    const val CAREER = "Career & Study"
    const val MINDSET = "Mindset"
    val ALL = listOf(RECOVERY, FITNESS, CAREER, MINDSET)
}

object GoalHorizons {
    const val ANNUAL = "annual"
    const val QUARTERLY = "quarterly"
    const val MONTHLY = "monthly"
    const val SPRINT_90 = "sprint_90"
    val ALL = listOf(ANNUAL, QUARTERLY, MONTHLY, SPRINT_90)
}

object GoalStatuses {
    const val ACTIVE = "active"
    const val PAUSED = "paused"
    const val COMPLETED = "completed"
    const val ARCHIVED = "archived"
    val ALL = listOf(ACTIVE, PAUSED, COMPLETED, ARCHIVED)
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
    const val MONTHLY = "monthly"
    const val INTERVAL = "interval"
    const val AFTER_COMPLETION = "after_completion"
    val ALL = listOf(NONE, DAILY, WEEKDAYS, WEEKLY, MONTHLY, INTERVAL, AFTER_COMPLETION)
}

object TaskEnergyLevels {
    const val NONE = "none"
    const val LOW = "low"
    const val MEDIUM = "medium"
    const val HIGH = "high"
    val ALL = listOf(NONE, LOW, MEDIUM, HIGH)
}

object EisenhowerQuadrants {
    const val AUTO = "auto"
    const val DO = "do"
    const val SCHEDULE = "schedule"
    const val DELEGATE = "delegate"
    const val ELIMINATE = "eliminate"
    val ALL = listOf(AUTO, DO, SCHEDULE, DELEGATE, ELIMINATE)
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

data class HabitLogEntry(
    val date: String,
    val status: String,
    val value: Double? = null,
    val note: String = "",
    val mood: String = "",
    val trigger: String = ""
)

data class HabitRelapseEntry(
    val id: String,
    val date: String,
    val trigger: String,
    val note: String = ""
)

data class HabitStackStep(
    val habitId: String,
    val durationSeconds: Int = 180,
    val order: Int = 0
)

data class HabitStack(
    val id: String,
    val title: String,
    val timeOfDay: String = HabitTimeOfDay.MORNING,
    val steps: List<HabitStackStep> = emptyList()
)

data class HabitSettings(
    val vacationPauseEnabled: Boolean = false,
    val vacationPauseStart: String = "",
    val vacationPauseEnd: String = "",
    val bonusXp: Int = 0,
    val unlockedBadges: List<String> = emptyList()
)

data class SubHabit(
    val id: String,
    val title: String,
    val note: String = "",
    /** Sorted YYYY-MM-DD dates when this subhabit was checked off (bounded to latest 180). */
    val doneDates: List<String> = emptyList(),
    val sortOrder: Int = 0
)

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
    val graceDayEpochDay: Long = 0L,
    // Extended Growth fields (all optional for backward compatibility)
    val mode: String = HabitModes.BUILD,
    val targetType: String = HabitTargetTypes.BOOLEAN,
    val targetValue: Double = 1.0,
    val minTargetValue: Double = 1.0,
    val targetUnit: String = "",
    val timeOfDay: String = HabitTimeOfDay.ANYTIME,
    val scheduleType: String = HabitScheduleTypes.DAILY,
    val scheduleWeekdays: List<Int> = emptyList(),
    val intervalDays: Int = 1,
    val reminderTimes: List<String> = emptyList(),
    val logs: List<HabitLogEntry> = emptyList(),
    val relapseLogs: List<HabitRelapseEntry> = emptyList(),
    val freezeDays: List<String> = emptyList(),
    val subHabits: List<SubHabit> = emptyList(),
    val linkedFocusMinutes: Int = 0,
    val autoCompleteOnFocus: Boolean = false,
    val icon: String = "",
    val accentColor: String = "#0284c7",
    val tags: List<String> = emptyList(),
    val sortOrder: Int = 0,
    val archived: Boolean = false
)

data class TaskLink(
    val title: String,
    val url: String
)

data class SmartTaskFilterCriteria(
    val query: String = "",
    val tag: String = "",
    val priority: String = "",
    val energyLevel: String = "",
    val contextTag: String = "",
    val status: String = "active"
)

data class SmartTaskFilter(
    val id: String,
    val name: String,
    val criteria: SmartTaskFilterCriteria = SmartTaskFilterCriteria()
)

data class TaskTemplate(
    val id: String,
    val name: String,
    val title: String,
    val priority: String = TaskPriorities.MEDIUM,
    val category: String = TaskCategories.GENERAL,
    val estimatedMinutes: Int = 0,
    val energyLevel: String = TaskEnergyLevels.NONE,
    val contextTag: String = "",
    val tags: List<String> = emptyList(),
    val subtaskTitles: List<String> = emptyList()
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
    val focusedMinutes: Int = 0,
    // Extended Growth fields
    val parentTaskId: String = "",
    val blockedByIds: List<String> = emptyList(),
    val estimatedMinutes: Int = 0,
    val actualMinutes: Int = 0,
    val timeBlockStart: String = "",
    val timeBlockEnd: String = "",
    val startDate: String = "",
    val recurrenceRule: String = TaskRecurrence.NONE,
    val recurrenceIntervalDays: Int = 1,
    val notesHtml: String = "",
    val links: List<TaskLink> = emptyList(),
    val tags: List<String> = emptyList(),
    val energyLevel: String = TaskEnergyLevels.NONE,
    val contextTag: String = "",
    val isInbox: Boolean = false,
    val reminderAtIso: String = "",
    val eisenhowerQuadrant: String = EisenhowerQuadrants.AUTO,
    val completedAtIso: String = "",
    val archived: Boolean = false,
    val linkedGoalIds: List<String> = emptyList(),
    val linkedHabitIds: List<String> = emptyList(),
    val linkedNoteIds: List<String> = emptyList(),
    val sortOrder: Int = 0
)

data class Milestone(
    val id: String,
    val title: String,
    val done: Boolean,
    val weight: Int = 1,
    val dueDate: String = "",
    val kind: String = "checklist",
    val currentValue: Double = 0.0,
    val targetValue: Double = 1.0,
    val unit: String = ""
)

data class GoalWoop(
    val wish: String = "",
    val outcome: String = "",
    val obstacle: String = "",
    val ifThenPlan: String = ""
)

data class GoalWeeklyCheckIn(
    val date: String,
    val confidence: Int = 7,
    val progressPercent: Int = 0,
    val note: String = ""
)

data class GoalActivityEntry(
    val atIso: String,
    val summary: String
)

data class GoalAutoRollupConfig(
    val includeLinkedHabits: Boolean = true,
    val includeLinkedTasks: Boolean = true,
    val targetFocusHours: Int = 0
)

data class GoalTemplate(
    val id: String,
    val name: String,
    val category: String = GoalCategories.RECOVERY,
    val horizon: String = GoalHorizons.QUARTERLY,
    val whyItMatters: String = "",
    val milestoneTitles: List<String> = emptyList(),
    val coverBanner: String = "preset:sky",
    val accentColor: String = "#0284c7",
    val woop: GoalWoop? = null,
    val isBuiltIn: Boolean = false
)

data class Goal(
    val id: String,
    val title: String,
    val category: String,
    val targetDate: String,
    val why: String,
    val milestones: List<Milestone>,
    // Extended Growth fields
    val parentGoalId: String = "",
    val horizon: String = GoalHorizons.QUARTERLY,
    val status: String = GoalStatuses.ACTIVE,
    val isNorthStar: Boolean = false,
    val coverBanner: String = "",
    val icon: String = "",
    val accentColor: String = "#0284c7",
    val woop: GoalWoop? = null,
    val rewardNote: String = "",
    val autoRollup: GoalAutoRollupConfig? = null,
    val linkedHabitIds: List<String> = emptyList(),
    val linkedTaskIds: List<String> = emptyList(),
    val linkedNoteIds: List<String> = emptyList(),
    val weeklyCheckIns: List<GoalWeeklyCheckIn> = emptyList(),
    val activityLog: List<GoalActivityEntry> = emptyList(),
    val checkInWeekday: Int = 0,
    val sortOrder: Int = 0
) {
    val progressPercent: Int
        get() {
            if (milestones.isEmpty()) return 0
            val totalWeight = milestones.sumOf { it.weight.coerceAtLeast(1) }
            val earned = milestones.sumOf { m ->
                val ratio = if (m.kind == "key_result" && m.targetValue > 0.0) {
                    (m.currentValue / m.targetValue).coerceIn(0.0, 1.0)
                } else {
                    if (m.done) 1.0 else 0.0
                }
                ratio * m.weight.coerceAtLeast(1)
            }
            return Math.round((earned / totalWeight) * 100.0).toInt().coerceIn(0, 100)
        }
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
