package com.kiosk.launcher.selfimprovement

import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared JSON serialization helpers for extended Growth entities so
 * SelfImprovementRepository keeps every field backward-compatible and bounded.
 */
internal object GrowthJsonCodec {

    fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it, "").takeIf { s -> s.isNotEmpty() } }
    }

    fun intList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull {
            if (arr.isNull(it)) null else arr.optInt(it, Int.MIN_VALUE).takeIf { n -> n != Int.MIN_VALUE }
        }
    }

    fun jsonStringArray(items: List<String>, maxCount: Int = 50, maxLen: Int = 80): JSONArray {
        val arr = JSONArray()
        items.map { it.trim().take(maxLen) }.filter { it.isNotEmpty() }.distinct().take(maxCount).forEach { arr.put(it) }
        return arr
    }

    fun jsonIntArray(items: List<Int>): JSONArray {
        val arr = JSONArray()
        items.distinct().sorted().forEach { arr.put(it) }
        return arr
    }

    fun habitToJson(h: Habit): JSONObject {
        val daysArr = JSONArray().apply { h.days.distinct().sorted().takeLast(180).forEach { put(it) } }
        val logsArr = JSONArray().apply {
            h.logs.sortedByDescending { it.date }.take(180).forEach { l ->
                val obj = JSONObject()
                    .put("date", l.date)
                    .put("status", l.status)
                    .put("note", l.note.take(240))
                    .put("mood", l.mood.take(20))
                    .put("trigger", l.trigger.take(120))
                if (l.value != null) obj.put("value", l.value)
                put(obj)
            }
        }
        val relapseArr = JSONArray().apply {
            h.relapseLogs.take(40).forEach { r ->
                put(JSONObject().put("id", r.id).put("date", r.date).put("trigger", r.trigger.take(120)).put("note", r.note.take(240)))
            }
        }
        val subHabitsArr = JSONArray().apply {
            h.subHabits.sortedBy { it.sortOrder }.take(20).forEachIndexed { idx, s ->
                val doneArr = JSONArray().apply {
                    s.doneDates.map { it.trim() }.filter { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                        .distinct().sorted().takeLast(180).forEach { put(it) }
                }
                put(
                    JSONObject()
                        .put("id", s.id.trim().take(80))
                        .put("title", s.title.trim().take(120))
                        .put("note", s.note.trim().take(240))
                        .put("doneDates", doneArr)
                        .put("sortOrder", idx)
                )
            }
        }
        return JSONObject()
            .put("id", h.id)
            .put("title", h.title.trim().take(120))
            .put("category", h.category.ifBlank { HabitCategories.RECOVERY })
            .put("days", daysArr)
            .put("weeklyTarget", h.weeklyTarget.coerceIn(1, 7))
            .put("reminderHour", h.reminderHour.coerceIn(-1, 23))
            .put("reminderMinute", h.reminderMinute.coerceIn(0, 59))
            .put("graceDayEpochDay", h.graceDayEpochDay.coerceAtLeast(0L))
            .put("mode", h.mode)
            .put("targetType", h.targetType)
            .put("targetValue", h.targetValue)
            .put("minTargetValue", h.minTargetValue)
            .put("targetUnit", h.targetUnit.take(20))
            .put("timeOfDay", h.timeOfDay)
            .put("scheduleType", h.scheduleType)
            .put("scheduleWeekdays", jsonIntArray(h.scheduleWeekdays))
            .put("intervalDays", h.intervalDays.coerceAtLeast(1))
            .put("reminderTimes", jsonStringArray(h.reminderTimes, 6, 8))
            .put("logs", logsArr)
            .put("relapseLogs", relapseArr)
            .put("freezeDays", jsonStringArray(h.freezeDays, 60, 16))
            .put("subHabits", subHabitsArr)
            .put("linkedFocusMinutes", h.linkedFocusMinutes.coerceIn(0, 240))
            .put("autoCompleteOnFocus", h.autoCompleteOnFocus)
            .put("icon", h.icon.take(4))
            .put("accentColor", h.accentColor.ifBlank { "#0284c7" })
            .put("tags", jsonStringArray(h.tags, 8, 24))
            .put("sortOrder", h.sortOrder)
            .put("archived", h.archived)
    }

    fun habitFromJson(item: JSONObject): Habit {
        val logs = item.optJSONArray("logs")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { l ->
                    HabitLogEntry(
                        date = l.optString("date"),
                        status = l.optString("status", HabitLogStatus.FULL),
                        value = if (l.has("value") && !l.isNull("value")) l.optDouble("value") else null,
                        note = l.optString("note", ""),
                        mood = l.optString("mood", ""),
                        trigger = l.optString("trigger", "")
                    )
                }
            }
        } ?: emptyList()
        val relapses = item.optJSONArray("relapseLogs")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { r ->
                    HabitRelapseEntry(
                        id = r.optString("id"),
                        date = r.optString("date"),
                        trigger = r.optString("trigger"),
                        note = r.optString("note", "")
                    )
                }
            }
        } ?: emptyList()
        val days = item.optJSONArray("days")?.let { array ->
            (0 until array.length()).mapNotNull {
                array.optLong(it, Long.MIN_VALUE).takeIf { d -> d != Long.MIN_VALUE }
            }
        } ?: emptyList()

        val subHabits = item.optJSONArray("subHabits")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { s ->
                    val title = s.optString("title", "").trim()
                    if (title.isEmpty()) return@let null
                    val id = s.optString("id", "sh-$i").trim().ifEmpty { "sh-$i" }.take(80)
                    val doneDates = stringList(s.optJSONArray("doneDates"))
                        .map { it.trim() }
                        .filter { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                        .distinct()
                        .sorted()
                        .takeLast(180)
                    SubHabit(
                        id = id,
                        title = title.take(120),
                        note = s.optString("note", "").trim().take(240),
                        doneDates = doneDates,
                        sortOrder = s.optInt("sortOrder", i)
                    )
                }
            }.sortedBy { it.sortOrder }.take(20)
        } ?: emptyList()

        return Habit(
            id = item.optString("id"),
            title = item.optString("title"),
            category = item.optString("category", HabitCategories.RECOVERY),
            days = days,
            weeklyTarget = item.optInt("weeklyTarget", 7).coerceIn(1, 7),
            reminderHour = item.optInt("reminderHour", -1).coerceIn(-1, 23),
            reminderMinute = item.optInt("reminderMinute", 0).coerceIn(0, 59),
            graceDayEpochDay = item.optLong("graceDayEpochDay", 0L).coerceAtLeast(0L),
            mode = item.optString("mode", HabitModes.BUILD),
            targetType = item.optString("targetType", HabitTargetTypes.BOOLEAN),
            targetValue = item.optDouble("targetValue", 1.0).coerceAtLeast(1.0),
            minTargetValue = item.optDouble("minTargetValue", 1.0).coerceAtLeast(1.0),
            targetUnit = item.optString("targetUnit", ""),
            timeOfDay = item.optString("timeOfDay", HabitTimeOfDay.ANYTIME),
            scheduleType = item.optString("scheduleType", HabitScheduleTypes.DAILY),
            scheduleWeekdays = intList(item.optJSONArray("scheduleWeekdays")),
            intervalDays = item.optInt("intervalDays", 1).coerceAtLeast(1),
            reminderTimes = stringList(item.optJSONArray("reminderTimes")),
            logs = logs,
            relapseLogs = relapses,
            freezeDays = stringList(item.optJSONArray("freezeDays")),
            subHabits = subHabits,
            linkedFocusMinutes = item.optInt("linkedFocusMinutes", 0).coerceAtLeast(0),
            autoCompleteOnFocus = item.optBoolean("autoCompleteOnFocus", false),
            icon = item.optString("icon", ""),
            accentColor = item.optString("accentColor", "#0284c7"),
            tags = stringList(item.optJSONArray("tags")),
            sortOrder = item.optInt("sortOrder", 0),
            archived = item.optBoolean("archived", false)
        )
    }

    fun taskToJson(t: Task): JSONObject {
        val linksArr = JSONArray().apply {
            t.links.filter { GrowthEngines.isSafeHttpUrl(it.url) }.take(12).forEach { lnk ->
                put(JSONObject().put("title", lnk.title.take(80)).put("url", lnk.url.take(500)))
            }
        }
        return JSONObject()
            .put("id", t.id)
            .put("title", t.title.trim().take(160))
            .put("priority", t.priority.ifBlank { TaskPriorities.MEDIUM })
            .put("dueTime", t.dueTime.trim().take(16))
            .put("dueDate", t.dueDate.trim().take(16))
            .put("category", t.category.ifBlank { TaskCategories.GENERAL })
            .put("recurrence", t.recurrence.ifBlank { TaskRecurrence.NONE })
            .put("focusedMinutes", t.focusedMinutes.coerceAtLeast(0))
            .put("done", t.done)
            .put("parentTaskId", t.parentTaskId.take(80))
            .put("blockedByIds", jsonStringArray(t.blockedByIds, 12, 80))
            .put("estimatedMinutes", t.estimatedMinutes.coerceAtLeast(0))
            .put("actualMinutes", t.actualMinutes.coerceAtLeast(0))
            .put("timeBlockStart", t.timeBlockStart.take(8))
            .put("timeBlockEnd", t.timeBlockEnd.take(8))
            .put("startDate", t.startDate.take(16))
            .put("recurrenceRule", t.recurrenceRule.ifBlank { TaskRecurrence.NONE })
            .put("recurrenceIntervalDays", t.recurrenceIntervalDays.coerceAtLeast(1))
            .put("notesHtml", RichNoteHtml.ensureHtml(t.notesHtml).take(6000))
            .put("links", linksArr)
            .put("tags", jsonStringArray(t.tags, 8, 24))
            .put("energyLevel", t.energyLevel.ifBlank { TaskEnergyLevels.NONE })
            .put("contextTag", t.contextTag.take(24))
            .put("isInbox", t.isInbox)
            .put("reminderAtIso", t.reminderAtIso.take(32))
            .put("eisenhowerQuadrant", t.eisenhowerQuadrant.ifBlank { EisenhowerQuadrants.AUTO })
            .put("completedAtIso", t.completedAtIso.take(20))
            .put("archived", t.archived)
            .put("linkedGoalIds", jsonStringArray(t.linkedGoalIds, 10, 80))
            .put("linkedHabitIds", jsonStringArray(t.linkedHabitIds, 10, 80))
            .put("linkedNoteIds", jsonStringArray(t.linkedNoteIds, 10, 80))
            .put("sortOrder", t.sortOrder)
    }

    fun taskFromJson(item: JSONObject): Task {
        val links = item.optJSONArray("links")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { l ->
                    val url = l.optString("url", "")
                    if (GrowthEngines.isSafeHttpUrl(url)) TaskLink(l.optString("title", url), url) else null
                }
            }
        } ?: emptyList()
        val recLegacy = item.optString("recurrence", TaskRecurrence.NONE)
        return Task(
            id = item.optString("id"),
            title = item.optString("title"),
            priority = item.optString("priority", TaskPriorities.MEDIUM),
            dueTime = item.optString("dueTime", ""),
            done = item.optBoolean("done", false),
            dueDate = item.optString("dueDate", ""),
            category = item.optString("category", TaskCategories.GENERAL),
            recurrence = recLegacy,
            focusedMinutes = item.optInt("focusedMinutes", 0).coerceAtLeast(0),
            parentTaskId = item.optString("parentTaskId", ""),
            blockedByIds = stringList(item.optJSONArray("blockedByIds")),
            estimatedMinutes = item.optInt("estimatedMinutes", 0).coerceAtLeast(0),
            actualMinutes = item.optInt("actualMinutes", item.optInt("focusedMinutes", 0)).coerceAtLeast(0),
            timeBlockStart = item.optString("timeBlockStart", ""),
            timeBlockEnd = item.optString("timeBlockEnd", ""),
            startDate = item.optString("startDate", ""),
            recurrenceRule = item.optString("recurrenceRule", recLegacy),
            recurrenceIntervalDays = item.optInt("recurrenceIntervalDays", 1).coerceAtLeast(1),
            notesHtml = item.optString("notesHtml", ""),
            links = links,
            tags = stringList(item.optJSONArray("tags")),
            energyLevel = item.optString("energyLevel", TaskEnergyLevels.NONE),
            contextTag = item.optString("contextTag", ""),
            isInbox = item.optBoolean("isInbox", false),
            reminderAtIso = item.optString("reminderAtIso", ""),
            eisenhowerQuadrant = item.optString("eisenhowerQuadrant", EisenhowerQuadrants.AUTO),
            completedAtIso = item.optString("completedAtIso", ""),
            archived = item.optBoolean("archived", false),
            linkedGoalIds = stringList(item.optJSONArray("linkedGoalIds")),
            linkedHabitIds = stringList(item.optJSONArray("linkedHabitIds")),
            linkedNoteIds = stringList(item.optJSONArray("linkedNoteIds")),
            sortOrder = item.optInt("sortOrder", 0)
        )
    }

    fun goalToJson(g: Goal): JSONObject {
        val msArr = JSONArray().apply {
            g.milestones.take(30).forEach { m ->
                put(
                    JSONObject()
                        .put("id", m.id)
                        .put("title", m.title.trim().take(120))
                        .put("done", m.done)
                        .put("weight", m.weight.coerceIn(1, 10))
                        .put("dueDate", m.dueDate.take(16))
                        .put("kind", m.kind)
                        .put("currentValue", m.currentValue)
                        .put("targetValue", m.targetValue)
                        .put("unit", m.unit.take(20))
                )
            }
        }
        val ciArr = JSONArray().apply {
            g.weeklyCheckIns.take(24).forEach { ci ->
                put(JSONObject().put("date", ci.date).put("confidence", ci.confidence.coerceIn(1, 10)).put("progressPercent", ci.progressPercent.coerceIn(0, 100)).put("note", ci.note.take(240)))
            }
        }
        val actArr = JSONArray().apply {
            g.activityLog.take(40).forEach { a ->
                put(JSONObject().put("atIso", a.atIso).put("summary", a.summary.take(120)))
            }
        }
        val obj = JSONObject()
            .put("id", g.id)
            .put("title", g.title.trim().take(140))
            .put("category", g.category.ifBlank { GoalCategories.RECOVERY })
            .put("targetDate", g.targetDate.trim().take(20))
            .put("why", g.why.trim().take(400))
            .put("milestones", msArr)
            .put("parentGoalId", g.parentGoalId.take(80))
            .put("horizon", g.horizon.ifBlank { GoalHorizons.QUARTERLY })
            .put("status", g.status.ifBlank { GoalStatuses.ACTIVE })
            .put("isNorthStar", g.isNorthStar)
            .put("coverBanner", GrowthEngines.sanitizeCoverBanner(g.coverBanner))
            .put("icon", g.icon.take(4))
            .put("accentColor", g.accentColor.ifBlank { "#0284c7" })
            .put("rewardNote", g.rewardNote.take(240))
            .put("linkedHabitIds", jsonStringArray(g.linkedHabitIds, 12, 80))
            .put("linkedTaskIds", jsonStringArray(g.linkedTaskIds, 20, 80))
            .put("linkedNoteIds", jsonStringArray(g.linkedNoteIds, 12, 80))
            .put("weeklyCheckIns", ciArr)
            .put("activityLog", actArr)
            .put("checkInWeekday", g.checkInWeekday.coerceIn(0, 6))
            .put("sortOrder", g.sortOrder)
        g.woop?.let { w ->
            obj.put("woop", JSONObject().put("wish", w.wish.take(200)).put("outcome", w.outcome.take(200)).put("obstacle", w.obstacle.take(200)).put("ifThenPlan", w.ifThenPlan.take(240)))
        }
        g.autoRollup?.let { ar ->
            obj.put("autoRollup", JSONObject().put("includeLinkedHabits", ar.includeLinkedHabits).put("includeLinkedTasks", ar.includeLinkedTasks).put("targetFocusHours", ar.targetFocusHours.coerceAtLeast(0)))
        }
        return obj
    }

    fun goalFromJson(item: JSONObject): Goal {
        val milestones = item.optJSONArray("milestones")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { ms ->
                    Milestone(
                        id = ms.optString("id"),
                        title = ms.optString("title"),
                        done = ms.optBoolean("done", false),
                        weight = ms.optInt("weight", 1).coerceIn(1, 10),
                        dueDate = ms.optString("dueDate", ""),
                        kind = ms.optString("kind", "checklist"),
                        currentValue = ms.optDouble("currentValue", 0.0),
                        targetValue = ms.optDouble("targetValue", 1.0),
                        unit = ms.optString("unit", "")
                    )
                }
            }
        } ?: emptyList()
        val woopObj = item.optJSONObject("woop")
        val woop = woopObj?.let {
            GoalWoop(it.optString("wish"), it.optString("outcome"), it.optString("obstacle"), it.optString("ifThenPlan"))
        }
        val rollupObj = item.optJSONObject("autoRollup")
        val rollup = rollupObj?.let {
            GoalAutoRollupConfig(it.optBoolean("includeLinkedHabits", true), it.optBoolean("includeLinkedTasks", true), it.optInt("targetFocusHours", 0))
        }
        val checkIns = item.optJSONArray("weeklyCheckIns")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { c ->
                    GoalWeeklyCheckIn(c.optString("date"), c.optInt("confidence", 7), c.optInt("progressPercent", 0), c.optString("note"))
                }
            }
        } ?: emptyList()
        val acts = item.optJSONArray("activityLog")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { a ->
                    GoalActivityEntry(a.optString("atIso"), a.optString("summary"))
                }
            }
        } ?: emptyList()
        return Goal(
            id = item.optString("id"),
            title = item.optString("title"),
            category = item.optString("category", GoalCategories.RECOVERY),
            targetDate = item.optString("targetDate", ""),
            why = item.optString("why", ""),
            milestones = milestones,
            parentGoalId = item.optString("parentGoalId", ""),
            horizon = item.optString("horizon", GoalHorizons.QUARTERLY),
            status = item.optString("status", GoalStatuses.ACTIVE),
            isNorthStar = item.optBoolean("isNorthStar", false),
            coverBanner = GrowthEngines.sanitizeCoverBanner(item.optString("coverBanner", "")),
            icon = item.optString("icon", ""),
            accentColor = item.optString("accentColor", "#0284c7"),
            woop = woop,
            rewardNote = item.optString("rewardNote", ""),
            autoRollup = rollup,
            linkedHabitIds = stringList(item.optJSONArray("linkedHabitIds")),
            linkedTaskIds = stringList(item.optJSONArray("linkedTaskIds")),
            linkedNoteIds = stringList(item.optJSONArray("linkedNoteIds")),
            weeklyCheckIns = checkIns,
            activityLog = acts,
            checkInWeekday = item.optInt("checkInWeekday", 0).coerceIn(0, 6),
            sortOrder = item.optInt("sortOrder", 0)
        )
    }

    fun stackToJson(s: HabitStack): JSONObject {
        val stepsArr = JSONArray().apply {
            s.steps.take(16).forEachIndexed { idx, step ->
                put(JSONObject().put("habitId", step.habitId).put("durationSeconds", step.durationSeconds.coerceIn(10, 7200)).put("order", idx))
            }
        }
        return JSONObject().put("id", s.id).put("title", s.title.take(80)).put("timeOfDay", s.timeOfDay).put("steps", stepsArr)
    }

    fun stackFromJson(obj: JSONObject): HabitStack {
        val steps = obj.optJSONArray("steps")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { st ->
                    HabitStackStep(st.optString("habitId"), st.optInt("durationSeconds", 180), st.optInt("order", i))
                }
            }
        } ?: emptyList()
        return HabitStack(obj.optString("id"), obj.optString("title"), obj.optString("timeOfDay", HabitTimeOfDay.MORNING), steps)
    }

    fun settingsToJson(s: HabitSettings): JSONObject =
        JSONObject()
            .put("vacationPauseEnabled", s.vacationPauseEnabled)
            .put("vacationPauseStart", s.vacationPauseStart.take(16))
            .put("vacationPauseEnd", s.vacationPauseEnd.take(16))
            .put("bonusXp", s.bonusXp.coerceAtLeast(0))
            .put("unlockedBadges", jsonStringArray(s.unlockedBadges, 30, 40))

    fun settingsFromJson(obj: JSONObject?): HabitSettings = if (obj == null) HabitSettings() else HabitSettings(
        vacationPauseEnabled = obj.optBoolean("vacationPauseEnabled", false),
        vacationPauseStart = obj.optString("vacationPauseStart", ""),
        vacationPauseEnd = obj.optString("vacationPauseEnd", ""),
        bonusXp = obj.optInt("bonusXp", 0).coerceAtLeast(0),
        unlockedBadges = stringList(obj.optJSONArray("unlockedBadges"))
    )

    fun filterToJson(f: SmartTaskFilter): JSONObject =
        JSONObject()
            .put("id", f.id)
            .put("name", f.name.take(32))
            .put("criteria", JSONObject()
                .put("query", f.criteria.query.take(80))
                .put("tag", f.criteria.tag.take(24))
                .put("priority", f.criteria.priority)
                .put("energyLevel", f.criteria.energyLevel)
                .put("contextTag", f.criteria.contextTag.take(24))
                .put("status", f.criteria.status)
            )

    fun filterFromJson(obj: JSONObject): SmartTaskFilter {
        val c = obj.optJSONObject("criteria")
        return SmartTaskFilter(
            id = obj.optString("id"),
            name = obj.optString("name"),
            criteria = SmartTaskFilterCriteria(
                query = c?.optString("query", "").orEmpty(),
                tag = c?.optString("tag", "").orEmpty(),
                priority = c?.optString("priority", "").orEmpty(),
                energyLevel = c?.optString("energyLevel", "").orEmpty(),
                contextTag = c?.optString("contextTag", "").orEmpty(),
                status = c?.optString("status", "active").orEmpty()
            )
        )
    }

    fun taskTemplateToJson(t: TaskTemplate): JSONObject =
        JSONObject()
            .put("id", t.id)
            .put("name", t.name.take(40))
            .put("title", t.title.take(140))
            .put("priority", t.priority)
            .put("category", t.category)
            .put("estimatedMinutes", t.estimatedMinutes.coerceAtLeast(0))
            .put("energyLevel", t.energyLevel)
            .put("contextTag", t.contextTag.take(24))
            .put("tags", jsonStringArray(t.tags, 8, 24))
            .put("subtaskTitles", jsonStringArray(t.subtaskTitles, 20, 120))

    fun taskTemplateFromJson(obj: JSONObject): TaskTemplate = TaskTemplate(
        id = obj.optString("id"),
        name = obj.optString("name"),
        title = obj.optString("title"),
        priority = obj.optString("priority", TaskPriorities.MEDIUM),
        category = obj.optString("category", TaskCategories.GENERAL),
        estimatedMinutes = obj.optInt("estimatedMinutes", 0),
        energyLevel = obj.optString("energyLevel", TaskEnergyLevels.NONE),
        contextTag = obj.optString("contextTag", ""),
        tags = stringList(obj.optJSONArray("tags")),
        subtaskTitles = stringList(obj.optJSONArray("subtaskTitles"))
    )

    fun goalTemplateToJson(t: GoalTemplate): JSONObject {
        val obj = JSONObject()
            .put("id", t.id)
            .put("name", t.name.take(80))
            .put("category", t.category)
            .put("horizon", t.horizon)
            .put("whyItMatters", t.whyItMatters.take(300))
            .put("milestoneTitles", jsonStringArray(t.milestoneTitles, 20, 120))
            .put("coverBanner", GrowthEngines.sanitizeCoverBanner(t.coverBanner))
            .put("accentColor", t.accentColor)
        t.woop?.let { w ->
            obj.put("woop", JSONObject().put("wish", w.wish).put("outcome", w.outcome).put("obstacle", w.obstacle).put("ifThenPlan", w.ifThenPlan))
        }
        return obj
    }

    fun goalTemplateFromJson(obj: JSONObject): GoalTemplate {
        val w = obj.optJSONObject("woop")?.let {
            GoalWoop(it.optString("wish"), it.optString("outcome"), it.optString("obstacle"), it.optString("ifThenPlan"))
        }
        return GoalTemplate(
            id = obj.optString("id"),
            name = obj.optString("name"),
            category = obj.optString("category", GoalCategories.RECOVERY),
            horizon = obj.optString("horizon", GoalHorizons.QUARTERLY),
            whyItMatters = obj.optString("whyItMatters", ""),
            milestoneTitles = stringList(obj.optJSONArray("milestoneTitles")),
            coverBanner = GrowthEngines.sanitizeCoverBanner(obj.optString("coverBanner", "")),
            accentColor = obj.optString("accentColor", "#0284c7"),
            woop = w,
            isBuiltIn = false
        )
    }
}
