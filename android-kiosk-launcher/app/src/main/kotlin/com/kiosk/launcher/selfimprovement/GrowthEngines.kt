package com.kiosk.launcher.selfimprovement

import com.kiosk.launcher.sync.CloudSyncMapper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.pow
import kotlin.math.roundToInt

data class CoverBannerPreset(val id: String, val label: String, val startHex: String, val endHex: String)
data class AccentSwatch(val id: String, val label: String, val hex: String)
data class HabitTimeGroupDef(val id: String, val label: String)

data class HabitBadge(val id: String, val label: String, val description: String, val unlocked: Boolean)
data class HabitXpSummary(
    val totalXp: Int,
    val level: Int,
    val currentLevelXp: Int,
    val nextLevelXp: Int,
    val progressPercent: Int,
    val badges: List<HabitBadge>
)

data class ParsedQuickAdd(
    val title: String,
    val dueDate: String = "",
    val dueTime: String = "",
    val priority: String = "",
    val tags: List<String> = emptyList(),
    val contextTag: String = "",
    val estimatedMinutes: Int = 0,
    val energyLevel: String = ""
)

data class SubtaskProgress(val total: Int, val done: Int, val percent: Int)

data class GoalCompositeProgress(
    val percent: Int,
    val milestonesPercent: Int,
    val subGoalsPercent: Int?,
    val linkedHabitsPercent: Int?,
    val linkedTasksPercent: Int?,
    val focusHoursPercent: Int?
)

data class LinkedTaskRelations(
    val goals: List<Goal>,
    val habits: List<Habit>,
    val notes: List<Note>
)

data class LinkedGoalRelations(
    val habits: List<Habit>,
    val tasks: List<Task>,
    val notes: List<Note>,
    val subGoals: List<Goal>
)

data class RolloverResult(val tasks: List<Task>, val rolledCount: Int)

/**
 * Pure deterministic Growth engines mirroring src/utils/growthEngines.ts
 * so habit strength, streaks, quick-add parsing, recurrence, and goal rollups
 * stay identical across Web and Android.
 */
object GrowthEngines {

    val COVER_BANNER_PRESETS = listOf(
        CoverBannerPreset("sky", "Deep Sky", "#0c4a6e", "#0284c7"),
        CoverBannerPreset("emerald", "Forest", "#064e3b", "#059669"),
        CoverBannerPreset("slate", "Obsidian", "#0f172a", "#334155"),
        CoverBannerPreset("amber", "Dawn", "#78350f", "#d97706"),
        CoverBannerPreset("indigo", "Dusk", "#312e81", "#4f46e5"),
        CoverBannerPreset("rose", "Ember", "#881337", "#e11d48")
    )

    val ACCENT_SWATCHES = listOf(
        AccentSwatch("sky", "Sky", "#0284c7"),
        AccentSwatch("emerald", "Emerald", "#059669"),
        AccentSwatch("indigo", "Indigo", "#4f46e5"),
        AccentSwatch("amber", "Amber", "#d97706"),
        AccentSwatch("rose", "Rose", "#e11d48"),
        AccentSwatch("slate", "Slate", "#475569")
    )

    val HABIT_TIME_GROUPS = listOf(
        HabitTimeGroupDef(HabitTimeOfDay.MORNING, "Morning"),
        HabitTimeGroupDef(HabitTimeOfDay.AFTERNOON, "Afternoon"),
        HabitTimeGroupDef(HabitTimeOfDay.EVENING, "Evening"),
        HabitTimeGroupDef(HabitTimeOfDay.ANYTIME, "Anytime")
    )

    val BUILT_IN_GOAL_BLUEPRINTS = listOf(
        GoalTemplate(
            id = "bp-digital-reset",
            name = "90-Day Digital Reset",
            category = GoalCategories.RECOVERY,
            horizon = GoalHorizons.SPRINT_90,
            whyItMatters = "Reclaim attention, sleep quality, and intentional phone habits.",
            milestoneTitles = listOf("Remove short-form feeds", "7 consecutive morning focus blocks", "30 clean nights phone-free", "90-day reflection note"),
            coverBanner = "preset:sky",
            accentColor = "#0284c7",
            woop = GoalWoop("Complete a 90-day reset", "Calm focus and deep sleep", "Late-night boredom scrolling", "If bored after 21:00, read 10 pages."),
            isBuiltIn = true
        ),
        GoalTemplate(
            id = "bp-fitness-base",
            name = "Consistent Strength & Cardio Base",
            category = GoalCategories.FITNESS,
            horizon = GoalHorizons.QUARTERLY,
            whyItMatters = "Build resilient energy and mood through regular movement.",
            milestoneTitles = listOf("Schedule 3 training days weekly", "Complete 12 workouts", "Complete 24 workouts", "Test baseline endurance"),
            coverBanner = "preset:emerald",
            accentColor = "#059669",
            isBuiltIn = true
        ),
        GoalTemplate(
            id = "bp-deep-learning",
            name = "Master a Core Skill",
            category = GoalCategories.CAREER,
            horizon = GoalHorizons.QUARTERLY,
            whyItMatters = "Convert unfocused browsing time into compounding capability.",
            milestoneTitles = listOf("Select syllabus & resources", "Log 20 deep study hours", "Ship a practical mini-project", "Teach or summarize key insights"),
            coverBanner = "preset:indigo",
            accentColor = "#4f46e5",
            isBuiltIn = true
        ),
        GoalTemplate(
            id = "bp-mindful-journal",
            name = "Daily Reflection Practice",
            category = GoalCategories.MINDSET,
            horizon = GoalHorizons.MONTHLY,
            whyItMatters = "Process triggers early and keep priorities clear.",
            milestoneTitles = listOf("Write 7 daily entries", "Identify top 3 triggers", "Write mid-month review", "Complete 25 entries"),
            coverBanner = "preset:amber",
            accentColor = "#d97706",
            isBuiltIn = true
        )
    )

    // ------------------------------------------------------------- Safety & URLs
    private val SAFE_URL_REGEX = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    private val SAFE_PRESET_REGEX = Regex("^preset:[a-z0-9_-]+$", RegexOption.IGNORE_CASE)

    fun isSafeHttpUrl(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > 500) return false
        return SAFE_URL_REGEX.matches(trimmed)
    }

    fun sanitizeCoverBanner(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (SAFE_PRESET_REGEX.matches(trimmed)) {
            val id = trimmed.removePrefix("preset:").lowercase(Locale.ROOT)
            return if (COVER_BANNER_PRESETS.any { it.id == id }) "preset:$id" else ""
        }
        if (trimmed.startsWith("https://", ignoreCase = true) && isSafeHttpUrl(trimmed)) {
            return trimmed
        }
        return ""
    }

    fun resolveBannerColors(coverBanner: String?): Pair<String, String>? {
        val safe = sanitizeCoverBanner(coverBanner)
        if (!safe.startsWith("preset:")) return null
        val id = safe.removePrefix("preset:")
        val preset = COVER_BANNER_PRESETS.firstOrNull { it.id == id } ?: return null
        return preset.startHex to preset.endHex
    }

    // ------------------------------------------------------------- Date helpers
    private fun utcDateFormat(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }

    fun addDaysIso(iso: String, deltaDays: Int): String {
        val sdf = utcDateFormat()
        val parsed = runCatching { sdf.parse(iso) }.getOrNull() ?: return iso
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = parsed
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return sdf.format(cal.time)
    }

    fun diffDaysIso(fromIso: String, toIso: String): Int {
        val sdf = utcDateFormat()
        val a = runCatching { sdf.parse(fromIso) }.getOrNull() ?: return 0
        val b = runCatching { sdf.parse(toIso) }.getOrNull() ?: return 0
        return ((b.time - a.time) / 86_400_000L).toInt()
    }

    /** 0 = Sunday .. 6 = Saturday. */
    fun weekdayIndexOfIso(iso: String): Int {
        val sdf = utcDateFormat()
        val parsed = runCatching { sdf.parse(iso) }.getOrNull() ?: return 0
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = parsed }
        return cal.get(Calendar.DAY_OF_WEEK) - 1
    }

    // ------------------------------------------------------------- Habits Engine
    fun getHabitLogForDate(habit: Habit, dateIso: String): HabitLogEntry? =
        habit.logs.firstOrNull { it.date == dateIso }

    fun getHabitDayStatus(habit: Habit, dateIso: String): String {
        if (habit.freezeDays.contains(dateIso)) return "freeze"
        val epoch = CloudSyncMapper.isoToEpochDay(dateIso)
        if (epoch != null && habit.graceDayEpochDay > 0L && habit.graceDayEpochDay == epoch) return "freeze"
        val log = getHabitLogForDate(habit, dateIso)
        if (log != null) return log.status
        if (epoch != null && habit.days.contains(epoch)) return HabitLogStatus.FULL
        return "none"
    }

    fun isDateInVacationPause(settings: HabitSettings?, dateIso: String): Boolean {
        if (settings == null || !settings.vacationPauseEnabled) return false
        val start = settings.vacationPauseStart.trim()
        val end = settings.vacationPauseEnd.trim()
        if (start.isNotEmpty() && dateIso < start) return false
        if (end.isNotEmpty() && dateIso > end) return false
        return true
    }

    fun isHabitDueOnDate(habit: Habit, dateIso: String): Boolean {
        if (habit.archived) return false
        return when (habit.scheduleType) {
            HabitScheduleTypes.WEEKDAYS -> {
                val days = habit.scheduleWeekdays.ifEmpty { listOf(1, 2, 3, 4, 5) }
                days.contains(weekdayIndexOfIso(dateIso))
            }
            HabitScheduleTypes.INTERVAL -> {
                val step = habit.intervalDays.coerceAtLeast(1)
                if (step <= 1) return true
                val first = habit.logs.minOfOrNull { it.date }
                    ?: habit.days.minOrNull()?.let(CloudSyncMapper::epochDayToIso)
                    ?: return true
                val diff = diffDaysIso(first, dateIso)
                diff >= 0 && (diff % step == 0)
            }
            else -> true
        }
    }

    /** Loop-style exponential moving average habit strength (0..100). */
    fun computeHabitStrength(habit: Habit, todayIso: String, settings: HabitSettings? = null): Int {
        val windowDays = 60
        val decay = 0.5.pow(1.0 / 13.0)
        var score = 0.0
        for (i in (windowDays - 1) downTo 0) {
            val d = addDaysIso(todayIso, -i)
            val status = getHabitDayStatus(habit, d)
            if (isDateInVacationPause(settings, d) || status == "freeze") continue
            if (!isHabitDueOnDate(habit, d) && status == "none") continue
            val value = when (status) {
                HabitLogStatus.FULL -> 1.0
                HabitLogStatus.MIN -> 0.55
                else -> 0.0
            }
            score = score * decay + value * (1.0 - decay)
        }
        return (score * 100.0).roundToInt().coerceIn(0, 100)
    }

    fun computeHabitStreakWithPauses(habit: Habit, todayIso: String, settings: HabitSettings? = null): Int {
        var streak = 0
        var offset = 0
        while (offset < 400) {
            val d = addDaysIso(todayIso, -offset)
            val status = getHabitDayStatus(habit, d)
            if (status == HabitLogStatus.FULL || status == HabitLogStatus.MIN) {
                streak += 1
            } else if (isDateInVacationPause(settings, d) || status == "freeze") {
                // Preserves streak without inflating count.
            } else if (!isHabitDueOnDate(habit, d)) {
                // Scheduled rest day preserves streak.
            } else if (offset == 0 && status == "none") {
                // Today is still open.
            } else {
                break
            }
            offset += 1
        }
        return streak
    }

    fun shouldSkipHabitReminder(habit: Habit, todayIso: String, settings: HabitSettings? = null): Boolean {
        if (habit.archived) return true
        if (isDateInVacationPause(settings, todayIso)) return true
        if (!isHabitDueOnDate(habit, todayIso)) return true
        val status = getHabitDayStatus(habit, todayIso)
        return status == HabitLogStatus.FULL || status == HabitLogStatus.MIN || status == "freeze"
    }

    fun computeHabitXpAndBadges(
        habits: List<Habit>,
        cleanStreakDays: Int,
        focusSessionCount: Int,
        settings: HabitSettings?,
        todayIso: String
    ): HabitXpSummary {
        var xp = (settings?.bonusXp ?: 0).coerceAtLeast(0)
        var totalCheckIns = 0
        var maxStrength = 0
        var maxStreak = 0
        var quitCleanDays = 0

        habits.forEach { h ->
            val counted = mutableSetOf<String>()
            h.days.forEach { ep ->
                val iso = CloudSyncMapper.epochDayToIso(ep)
                if (iso.isNotEmpty()) counted.add(iso)
            }
            h.logs.forEach { l ->
                if (l.status == HabitLogStatus.FULL) {
                    counted.add(l.date)
                    xp += 12
                    if (h.mode == HabitModes.QUIT) quitCleanDays += 1
                } else if (l.status == HabitLogStatus.MIN) {
                    counted.add(l.date)
                    xp += 6
                }
            }
            val unlogged = counted.size - h.logs.count { it.status == HabitLogStatus.FULL || it.status == HabitLogStatus.MIN }
            if (unlogged > 0) xp += unlogged * 10
            totalCheckIns += counted.size
            maxStrength = maxOf(maxStrength, computeHabitStrength(h, todayIso, settings))
            maxStreak = maxOf(maxStreak, computeHabitStreakWithPauses(h, todayIso, settings))
        }

        val level = (1 + (xp / 150)).coerceAtLeast(1)
        val currentLevelXp = xp % 150
        val nextLevelXp = 150
        val progressPercent = ((currentLevelXp * 100f) / nextLevelXp).roundToInt().coerceIn(0, 100)

        val badges = listOf(
            HabitBadge("first_step", "First Step", "Complete your first habit check-in.", totalCheckIns >= 1),
            HabitBadge("streak_7", "7-Day Rhythm", "Hold a 7-day habit or clean streak.", maxStreak >= 7 || cleanStreakDays >= 7),
            HabitBadge("streak_30", "30-Day Anchor", "Hold a 30-day streak.", maxStreak >= 30 || cleanStreakDays >= 30),
            HabitBadge("strength_80", "Solid Core", "Reach 80% strength on any habit.", maxStrength >= 80),
            HabitBadge("focus_10", "Deep Builder", "Log 10 focus sessions.", focusSessionCount >= 10),
            HabitBadge("quit_14", "Self-Mastery", "Log 14 clean days on a quit habit.", quitCleanDays >= 14)
        )
        return HabitXpSummary(xp, level, currentLevelXp, nextLevelXp, progressPercent, badges)
    }

    fun exportHabitsToCsv(habits: List<Habit>, todayIso: String, settings: HabitSettings? = null): String {
        val sb = StringBuilder()
        sb.appendLine("id,title,category,mode,timeOfDay,targetType,targetValue,targetUnit,streak,strengthPct,date,status,value,mood,trigger,note")
        habits.forEach { h ->
            val streak = computeHabitStreakWithPauses(h, todayIso, settings)
            val strength = computeHabitStrength(h, todayIso, settings)
            val entries = if (h.logs.isNotEmpty()) h.logs else h.days.map {
                HabitLogEntry(date = CloudSyncMapper.epochDayToIso(it), status = HabitLogStatus.FULL)
            }
            if (entries.isEmpty()) {
                sb.appendLine(csvRow(h.id, h.title, h.category, h.mode, h.timeOfDay, h.targetType, h.targetValue.toString(), h.targetUnit, streak.toString(), strength.toString(), "", "", "", "", "", ""))
            } else {
                entries.forEach { l ->
                    sb.appendLine(csvRow(h.id, h.title, h.category, h.mode, h.timeOfDay, h.targetType, h.targetValue.toString(), h.targetUnit, streak.toString(), strength.toString(), l.date, l.status, l.value?.toString() ?: "", l.mood, l.trigger, l.note))
                }
            }
        }
        return sb.toString()
    }

    private fun csvRow(vararg cols: String): String =
        cols.joinToString(",") { raw ->
            val escaped = raw.replace("\"", "\"\"").replace("\n", " ")
            "\"$escaped\""
        }

    // ------------------------------------------------------------- Tasks Engine
    fun parseQuickAddTask(raw: String, todayIso: String): ParsedQuickAdd {
        var text = raw.trim()
        if (text.isEmpty()) return ParsedQuickAdd("")
        val tags = mutableListOf<String>()
        var contextTag = ""
        var priority = ""
        var dueDate = ""
        var dueTime = ""
        var estimatedMinutes = 0
        var energyLevel = ""

        Regex("#([a-zA-Z0-9_-]{1,24})").findAll(text).forEach {
            val tag = it.groupValues[1].lowercase(Locale.ROOT)
            if (!tags.contains(tag) && tags.size < 8) tags.add(tag)
        }
        text = text.replace(Regex("#[a-zA-Z0-9_-]{1,24}"), " ")

        Regex("@([a-zA-Z0-9_-]{1,24})").find(text)?.let {
            contextTag = "@${it.groupValues[1].lowercase(Locale.ROOT)}"
            text = text.replaceFirst(it.value, " ")
        }

        Regex("!(high|medium|med|low)", RegexOption.IGNORE_CASE).find(text)?.let {
            priority = when (it.groupValues[1].lowercase(Locale.ROOT)) {
                "high" -> TaskPriorities.HIGH
                "low" -> TaskPriorities.LOW
                else -> TaskPriorities.MEDIUM
            }
            text = text.replaceFirst(it.value, " ")
        }

        Regex("\\^(high|medium|med|low)", RegexOption.IGNORE_CASE).find(text)?.let {
            energyLevel = when (it.groupValues[1].lowercase(Locale.ROOT)) {
                "high" -> TaskEnergyLevels.HIGH
                "low" -> TaskEnergyLevels.LOW
                else -> TaskEnergyLevels.MEDIUM
            }
            text = text.replaceFirst(it.value, " ")
        }

        Regex("~(\\d{1,3})m", RegexOption.IGNORE_CASE).find(text)?.let {
            estimatedMinutes = it.groupValues[1].toIntOrNull()?.coerceIn(1, 480) ?: 0
            text = text.replaceFirst(it.value, " ")
        }

        Regex("\\b(\\d{1,2}:\\d{2})\\b").find(text)?.let {
            dueTime = it.groupValues[1].padStart(5, '0')
            text = text.replaceFirst(it.value, " ")
        }

        val lower = text.lowercase(Locale.ROOT)
        when {
            Regex("\\b(today)\\b").containsMatchIn(lower) -> {
                dueDate = todayIso
                text = text.replace(Regex("\\btoday\\b", RegexOption.IGNORE_CASE), " ")
            }
            Regex("\\b(tomorrow|tmr)\\b").containsMatchIn(lower) -> {
                dueDate = addDaysIso(todayIso, 1)
                text = text.replace(Regex("\\b(tomorrow|tmr)\\b", RegexOption.IGNORE_CASE), " ")
            }
            Regex("\\bnext week\\b").containsMatchIn(lower) -> {
                dueDate = addDaysIso(todayIso, 7)
                text = text.replace(Regex("\\bnext week\\b", RegexOption.IGNORE_CASE), " ")
            }
            else -> {
                Regex("\\b(\\d{4}-\\d{2}-\\d{2})\\b").find(text)?.let {
                    dueDate = it.groupValues[1]
                    text = text.replaceFirst(it.value, " ")
                }
            }
        }

        return ParsedQuickAdd(
            title = text.replace(Regex("\\s+"), " ").trim().take(160),
            dueDate = dueDate,
            dueTime = dueTime,
            priority = priority,
            tags = tags,
            contextTag = contextTag,
            estimatedMinutes = estimatedMinutes,
            energyLevel = energyLevel
        )
    }

    fun computeNextTaskRecurrenceDate(
        rule: String,
        currentDueDate: String,
        todayIso: String,
        intervalDays: Int = 1
    ): String? {
        if (rule.isBlank() || rule == TaskRecurrence.NONE) return null
        val base = if (rule == TaskRecurrence.AFTER_COMPLETION) todayIso else currentDueDate.ifBlank { todayIso }
        val step = intervalDays.coerceAtLeast(1)
        return when (rule) {
            TaskRecurrence.DAILY -> addDaysIso(base, 1)
            TaskRecurrence.WEEKDAYS -> {
                var next = addDaysIso(base, 1)
                var guard = 0
                while ((weekdayIndexOfIso(next) == 0 || weekdayIndexOfIso(next) == 6) && guard < 7) {
                    next = addDaysIso(next, 1)
                    guard += 1
                }
                next
            }
            TaskRecurrence.WEEKLY -> addDaysIso(base, 7)
            TaskRecurrence.MONTHLY -> {
                val sdf = utcDateFormat()
                val parsed = runCatching { sdf.parse(base) }.getOrNull() ?: return null
                val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                    time = parsed
                    add(Calendar.MONTH, 1)
                }
                sdf.format(cal.time)
            }
            TaskRecurrence.INTERVAL, TaskRecurrence.AFTER_COMPLETION -> addDaysIso(base, step)
            else -> null
        }
    }

    fun getChildTasks(tasks: List<Task>, parentId: String): List<Task> =
        tasks.filter { it.parentTaskId == parentId }

    fun getSubtaskProgress(tasks: List<Task>, parentId: String, visited: MutableSet<String> = mutableSetOf()): SubtaskProgress {
        if (!visited.add(parentId)) return SubtaskProgress(0, 0, 0)
        val children = getChildTasks(tasks, parentId)
        if (children.isEmpty()) return SubtaskProgress(0, 0, 0)
        var total = 0
        var done = 0
        children.forEach { child ->
            total += 1
            if (child.done) done += 1
            val nested = getSubtaskProgress(tasks, child.id, visited)
            total += nested.total
            done += nested.done
        }
        val pct = if (total == 0) 0 else ((done * 100f) / total).roundToInt().coerceIn(0, 100)
        return SubtaskProgress(total, done, pct)
    }

    fun getUnresolvedBlockers(task: Task, allTasks: List<Task>): List<Task> {
        if (task.blockedByIds.isEmpty()) return emptyList()
        val byId = allTasks.associateBy { it.id }
        return task.blockedByIds.mapNotNull { byId[it] }.filter { !it.done }
    }

    fun resolveEisenhowerQuadrant(task: Task, todayIso: String): String {
        if (task.eisenhowerQuadrant != EisenhowerQuadrants.AUTO && task.eisenhowerQuadrant.isNotBlank()) {
            return task.eisenhowerQuadrant
        }
        val important = task.priority == TaskPriorities.HIGH
        val urgent = task.dueDate.isNotEmpty() && task.dueDate <= addDaysIso(todayIso, 1)
        return when {
            important && urgent -> EisenhowerQuadrants.DO
            important -> EisenhowerQuadrants.SCHEDULE
            urgent -> EisenhowerQuadrants.DELEGATE
            else -> EisenhowerQuadrants.ELIMINATE
        }
    }

    fun evaluateSmartTaskFilter(tasks: List<Task>, criteria: SmartTaskFilterCriteria): List<Task> {
        val q = criteria.query.trim().lowercase(Locale.ROOT)
        return tasks.filter { t ->
            val statusOk = when (criteria.status) {
                "completed" -> t.done || t.archived
                "inbox" -> t.isInbox && !t.done && !t.archived
                "all" -> true
                else -> !t.done && !t.archived
            }
            if (!statusOk) return@filter false
            if (criteria.priority.isNotEmpty() && t.priority != criteria.priority) return@filter false
            if (criteria.energyLevel.isNotEmpty() && t.energyLevel != criteria.energyLevel) return@filter false
            if (criteria.contextTag.isNotEmpty() && !t.contextTag.equals(criteria.contextTag, ignoreCase = true)) return@filter false
            if (criteria.tag.isNotEmpty() && t.tags.none { it.equals(criteria.tag, ignoreCase = true) }) return@filter false
            if (q.isNotEmpty()) {
                val hay = "${t.title} ${t.category} ${t.tags.joinToString(" ")} ${t.contextTag}".lowercase(Locale.ROOT)
                if (!hay.contains(q)) return@filter false
            }
            true
        }
    }

    fun applyAutoRolloverOverdue(tasks: List<Task>, todayIso: String): RolloverResult {
        var rolled = 0
        val updated = tasks.map { t ->
            if (!t.done && !t.archived && t.dueDate.isNotEmpty() && t.dueDate < todayIso) {
                rolled += 1
                t.copy(dueDate = todayIso)
            } else t
        }
        return RolloverResult(updated, rolled)
    }

    // ------------------------------------------------------------- Goals Engine
    fun getMilestoneProgressRatio(m: Milestone): Double =
        if (m.kind == "key_result" && m.targetValue > 0.0) {
            (m.currentValue / m.targetValue).coerceIn(0.0, 1.0)
        } else {
            if (m.done) 1.0 else 0.0
        }

    fun getGoalCompositeProgress(
        goal: Goal,
        allGoals: List<Goal>,
        habits: List<Habit>,
        tasks: List<Task>,
        focusSessions: List<FocusSessionEntry>,
        todayIso: String,
        settings: HabitSettings? = null,
        visited: MutableSet<String> = mutableSetOf()
    ): GoalCompositeProgress {
        if (!visited.add(goal.id)) return GoalCompositeProgress(0, 0, null, null, null, null)

        val msPct = goal.progressPercent
        val components = mutableListOf<Double>()
        if (goal.milestones.isNotEmpty()) components.add(msPct.toDouble())

        val subGoals = allGoals.filter { it.parentGoalId == goal.id }
        val subGoalsPct = if (subGoals.isNotEmpty()) {
            val avg = subGoals.map { getGoalCompositeProgress(it, allGoals, habits, tasks, focusSessions, todayIso, settings, visited).percent }.average()
            avg.roundToInt().also { components.add(it.toDouble()) }
        } else null

        val includeHabits = goal.autoRollup?.includeLinkedHabits ?: true
        val linkedHabits = habits.filter { goal.linkedHabitIds.contains(it.id) }
        val habitsPct = if (includeHabits && linkedHabits.isNotEmpty()) {
            val avg = linkedHabits.map { computeHabitStrength(it, todayIso, settings) }.average()
            avg.roundToInt().also { components.add(it.toDouble()) }
        } else null

        val includeTasks = goal.autoRollup?.includeLinkedTasks ?: true
        val linkedTasks = tasks.filter { goal.linkedTaskIds.contains(it.id) || it.linkedGoalIds.contains(goal.id) }
        val tasksPct = if (includeTasks && linkedTasks.isNotEmpty()) {
            val pct = (linkedTasks.count { it.done } * 100f / linkedTasks.size).roundToInt()
            pct.also { components.add(it.toDouble()) }
        } else null

        val targetHrs = goal.autoRollup?.targetFocusHours ?: 0
        val focusPct = if (targetHrs > 0) {
            val mins = focusSessions.sumOf { it.minutes }
            ((mins * 100f) / (targetHrs * 60f)).roundToInt().coerceIn(0, 100).also { components.add(it.toDouble()) }
        } else null

        val total = if (components.isEmpty()) msPct else components.average().roundToInt().coerceIn(0, 100)
        return GoalCompositeProgress(total, msPct, subGoalsPct, habitsPct, tasksPct, focusPct)
    }

    fun computeGoalPacing(goal: Goal, progressPercent: Int, todayIso: String): String {
        if (goal.status == GoalStatuses.COMPLETED || progressPercent >= 100) return "Completed"
        if (goal.status == GoalStatuses.PAUSED) return "Paused"
        if (goal.status == GoalStatuses.ARCHIVED) return "Archived"
        if (goal.targetDate.isBlank() || goal.targetDate.equals("Ongoing", ignoreCase = true)) {
            return if (progressPercent >= 25) "On Track" else "Behind"
        }
        val daysLeft = diffDaysIso(todayIso, goal.targetDate)
        return when {
            daysLeft < 0 -> "At Risk"
            daysLeft <= 14 && progressPercent < 70 -> "At Risk"
            daysLeft <= 30 && progressPercent < 45 -> "Behind"
            else -> "On Track"
        }
    }

    fun exportGoalToMarkdown(
        goal: Goal,
        allGoals: List<Goal>,
        habits: List<Habit>,
        tasks: List<Task>,
        focusSessions: List<FocusSessionEntry>,
        todayIso: String
    ): String {
        val prog = getGoalCompositeProgress(goal, allGoals, habits, tasks, focusSessions, todayIso)
        val pacing = computeGoalPacing(goal, prog.percent, todayIso)
        val sb = StringBuilder()
        sb.appendLine("# ${goal.title}")
        sb.appendLine("- **Category:** ${goal.category}")
        sb.appendLine("- **Horizon:** ${goal.horizon}")
        sb.appendLine("- **Status:** ${goal.status} ($pacing · ${prog.percent}%)")
        sb.appendLine("- **Target:** ${goal.targetDate.ifBlank { "Ongoing" }}")
        if (goal.why.isNotBlank()) {
            sb.appendLine("\n## Why It Matters\n${goal.why}")
        }
        goal.woop?.let { w ->
            if (w.wish.isNotBlank() || w.outcome.isNotBlank() || w.obstacle.isNotBlank() || w.ifThenPlan.isNotBlank()) {
                sb.appendLine("\n## WOOP Plan")
                if (w.wish.isNotBlank()) sb.appendLine("- **Wish:** ${w.wish}")
                if (w.outcome.isNotBlank()) sb.appendLine("- **Outcome:** ${w.outcome}")
                if (w.obstacle.isNotBlank()) sb.appendLine("- **Obstacle:** ${w.obstacle}")
                if (w.ifThenPlan.isNotBlank()) sb.appendLine("- **If-Then:** ${w.ifThenPlan}")
            }
        }
        if (goal.milestones.isNotEmpty()) {
            sb.appendLine("\n## Milestones & Key Results")
            goal.milestones.forEach { m ->
                val mark = if (m.done) "x" else " "
                val extra = if (m.kind == "key_result") " (${m.currentValue}/${m.targetValue} ${m.unit})" else ""
                sb.appendLine("- [$mark] ${m.title}$extra")
            }
        }
        return sb.toString()
    }

    fun exportGoalsToJson(goals: List<Goal>): String {
        val arr = JSONArray()
        goals.forEach { g ->
            val ms = JSONArray()
            g.milestones.forEach { m ->
                ms.put(JSONObject().put("id", m.id).put("title", m.title).put("done", m.done).put("weight", m.weight).put("kind", m.kind).put("currentValue", m.currentValue).put("targetValue", m.targetValue).put("unit", m.unit))
            }
            arr.put(JSONObject().put("id", g.id).put("title", g.title).put("category", g.category).put("horizon", g.horizon).put("status", g.status).put("targetDate", g.targetDate).put("progressPercent", g.progressPercent).put("milestones", ms))
        }
        return arr.toString(2)
    }

    // ------------------------------------------------------------- Bidirectional Relations
    fun getLinkedRelationsForTask(task: Task, goals: List<Goal>, habits: List<Habit>, notes: List<Note>): LinkedTaskRelations {
        val linkedGoals = goals.filter { task.linkedGoalIds.contains(it.id) || it.linkedTaskIds.contains(task.id) }
        val linkedHabits = habits.filter { task.linkedHabitIds.contains(it.id) }
        val linkedNotes = notes.filter { task.linkedNoteIds.contains(it.id) }
        return LinkedTaskRelations(linkedGoals, linkedHabits, linkedNotes)
    }

    fun getLinkedRelationsForGoal(goal: Goal, allGoals: List<Goal>, habits: List<Habit>, tasks: List<Task>, notes: List<Note>): LinkedGoalRelations {
        val linkedHabits = habits.filter { goal.linkedHabitIds.contains(it.id) }
        val linkedTasks = tasks.filter { goal.linkedTaskIds.contains(it.id) || it.linkedGoalIds.contains(goal.id) }
        val linkedNotes = notes.filter { goal.linkedNoteIds.contains(it.id) }
        val subGoals = allGoals.filter { it.parentGoalId == goal.id }
        return LinkedGoalRelations(linkedHabits, linkedTasks, linkedNotes, subGoals)
    }
}
