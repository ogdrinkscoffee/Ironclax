package com.kiosk.launcher.selfimprovement

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.sync.CloudSyncMapper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GrowthEnginesTest {

    @Test
    fun safeUrlAndCoverBannerSanitizationBlockUnsafeSchemes() {
        assertTrue(GrowthEngines.isSafeHttpUrl("https://ironclax-os.freecode.page/guide"))
        assertTrue(GrowthEngines.isSafeHttpUrl("http://example.com"))
        assertFalse(GrowthEngines.isSafeHttpUrl("javascript:alert(1)"))
        assertFalse(GrowthEngines.isSafeHttpUrl("data:image/png;base64,AAAA"))

        assertEquals("preset:emerald", GrowthEngines.sanitizeCoverBanner("preset:emerald"))
        assertEquals("https://example.com/bg.jpg", GrowthEngines.sanitizeCoverBanner("https://example.com/bg.jpg"))
        assertEquals("", GrowthEngines.sanitizeCoverBanner("data:image/svg+xml;base64,abc"))
        assertEquals("", GrowthEngines.sanitizeCoverBanner("javascript:evil()"))
        assertTrue(GrowthEngines.resolveBannerColors("preset:sky") != null)
    }

    @Test
    fun habitStrengthAndStreakHonorVacationPauseAndFreezeDays() {
        val today = "2026-12-20"
        val habit = Habit(
            id = "h1",
            title = "Read",
            category = HabitCategories.FOCUS,
            days = emptyList(),
            mode = HabitModes.BUILD,
            scheduleType = HabitScheduleTypes.DAILY,
            logs = listOf(
                HabitLogEntry("2026-12-16", HabitLogStatus.FULL),
                HabitLogEntry("2026-12-17", HabitLogStatus.MIN),
                HabitLogEntry("2026-12-20", HabitLogStatus.FULL)
            ),
            freezeDays = listOf("2026-12-18")
        )
        val settings = HabitSettings(
            vacationPauseEnabled = true,
            vacationPauseStart = "2026-12-19",
            vacationPauseEnd = "2026-12-19"
        )
        val streak = GrowthEngines.computeHabitStreakWithPauses(habit, today, settings)
        assertEquals(3, streak)
        val strength = GrowthEngines.computeHabitStrength(habit, today, settings)
        assertTrue("Expected positive Loop strength, got $strength", strength > 0)
        assertTrue(GrowthEngines.shouldSkipHabitReminder(habit, today, settings))
    }

    @Test
    fun habitScheduleTypesAndCsvExportWorkDeterministically() {
        val weekdayIso = "2026-12-21" // Monday
        val weekendIso = "2026-12-20" // Sunday
        val wdHabit = Habit(
            id = "h-wd",
            title = "Deep Work",
            category = HabitCategories.FOCUS,
            days = emptyList(),
            scheduleType = HabitScheduleTypes.WEEKDAYS,
            scheduleWeekdays = listOf(1, 2, 3, 4, 5)
        )
        assertTrue(GrowthEngines.isHabitDueOnDate(wdHabit, weekdayIso))
        assertFalse(GrowthEngines.isHabitDueOnDate(wdHabit, weekendIso))

        val csv = GrowthEngines.exportHabitsToCsv(listOf(wdHabit), weekdayIso)
        assertTrue(csv.contains("Title"))
        assertTrue(csv.contains("Deep Work"))
    }

    @Test
    fun quickAddParserAndExtendedRecurrenceProduceExpectedFields() {
        val parsed = GrowthEngines.parseQuickAddTask(
            "Read chapter 4 tomorrow 14:30 !high #reading @desk 45m",
            "2026-12-20"
        )
        assertEquals("2026-12-21", parsed.dueDate)
        assertEquals("14:30", parsed.dueTime)
        assertEquals(TaskPriorities.HIGH, parsed.priority)
        assertTrue(parsed.tags.contains("reading"))
        assertEquals("desk", parsed.contextTag)
        assertEquals(45, parsed.estimatedMinutes)
        assertFalse(parsed.title.contains("#reading"))

        val monthly = Task(
            id = "t1", title = "Pay rent", priority = TaskPriorities.HIGH,
            dueTime = "", done = false, dueDate = "2026-01-31",
            recurrence = TaskRecurrence.MONTHLY
        )
        assertEquals("2026-02-28", GrowthEngines.computeNextTaskRecurrenceDate(monthly, "2026-01-31"))

        val afterDone = monthly.copy(
            recurrence = TaskRecurrence.AFTER_COMPLETION,
            recurrenceIntervalDays = 3
        )
        assertEquals("2026-12-23", GrowthEngines.computeNextTaskRecurrenceDate(afterDone, "2026-12-20"))
    }

    @Test
    fun cycleSafeSubtaskRollupAndGoalCompositeProgressAndPacing() {
        val parent = Task(id = "p", title = "Parent", priority = TaskPriorities.MEDIUM, dueTime = "", done = false, parentTaskId = "c")
        val child = Task(id = "c", title = "Child", priority = TaskPriorities.MEDIUM, dueTime = "", done = true, parentTaskId = "p")
        val prog = GrowthEngines.getSubtaskProgress(listOf(parent, child), "p")
        assertEquals(1, prog.total)
        assertEquals(1, prog.done)

        val goal = Goal(
            id = "g1",
            title = "Ship v4",
            category = GoalCategories.CAREER,
            targetDate = "2026-12-30",
            why = "Finish cleanly",
            milestones = listOf(
                Milestone("m1", "Core", done = true, kind = "checklist"),
                Milestone("m2", "Users", done = false, kind = "key_result", currentValue = 50.0, targetValue = 100.0, unit = "users")
            ),
            autoRollup = GoalAutoRollupConfig(includeLinkedHabits = false, includeLinkedTasks = true, targetFocusHours = 0),
            linkedTaskIds = listOf("t1")
        )
        val task = Task(id = "t1", title = "Launch", priority = TaskPriorities.HIGH, dueTime = "", done = true)
        val comp = GrowthEngines.getGoalCompositeProgress(goal, listOf(goal), emptyList(), listOf(task), emptyList(), "2026-12-20")
        assertEquals(75, comp.milestonesPercent)
        assertEquals(100, comp.linkedTasksPercent)
        assertTrue(comp.percent in 75..100)
        assertTrue(GrowthEngines.computeGoalPacing(goal, comp.percent, "2026-12-20").isNotBlank())

        val jsonExport = GrowthEngines.exportGoalsToJson(listOf(goal))
        assertTrue(jsonExport.contains("Ship v4"))
        val mdExport = GrowthEngines.exportGoalToMarkdown(goal, listOf(goal), emptyList(), listOf(task), emptyList(), "2026-12-20")
        assertTrue(mdExport.contains("# Ship v4"))
    }

    @Test
    fun repositoryAndJsonCodecAndCloudSyncRoundTripExtendedFields() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SelfImprovementRepository(context)
        val habitId = repo.addHabit("Meditate", HabitCategories.RECOVERY, 7, -1, 0)!!
        val habit = repo.habits().first { it.id == habitId }
        repo.saveHabit(
            habit.copy(
                mode = HabitModes.BUILD,
                targetType = HabitTargetTypes.TIMER,
                targetValue = 10.0,
                minTargetValue = 5.0,
                targetUnit = "min",
                timeOfDay = HabitTimeOfDay.MORNING,
                reminderTimes = listOf("07:30", "20:00"),
                autoCompleteOnFocus = true,
                linkedFocusMinutes = 10
            )
        )
        repo.saveHabitStack(HabitStack("s1", "Morning Flow", HabitTimeOfDay.MORNING, listOf(HabitStackStep(habitId, 300, 0))))
        repo.updateHabitSettings(HabitSettings(vacationPauseEnabled = true, vacationPauseStart = "2026-12-24", vacationPauseEnd = "2026-12-26", bonusXp = 50))
        repo.autoRolloverOverdue = true
        repo.saveSmartTaskFilter(SmartTaskFilter("f1", "High Focus", SmartTaskFilterCriteria(priority = TaskPriorities.HIGH)))
        repo.saveTaskTemplate(TaskTemplate("tpl1", "Review", "Weekly review", tags = listOf("weekly")))
        repo.saveGoalTemplate(GoalTemplate("gt1", "Quarter Sprint", milestoneTitles = listOf("Start", "Finish")))
        repo.addGoal("Run 10K", GoalCategories.FITNESS, "2027-02-01", "Health", listOf("5K"))
        val goalId = repo.goals().first { it.title == "Run 10K" }.id
        repo.toggleNorthStarGoal(goalId)

        val reloadedHabit = repo.habits().first { it.id == habitId }
        assertEquals(HabitTargetTypes.TIMER, reloadedHabit.targetType)
        assertEquals(listOf("07:30", "20:00"), reloadedHabit.reminderTimes)
        assertEquals(1, repo.habitStacks().size)
        assertTrue(repo.habitSettings().vacationPauseEnabled)
        assertTrue(repo.autoRolloverOverdue)
        assertEquals(1, repo.smartTaskFilters().size)
        assertEquals(1, repo.taskTemplates().size)
        assertEquals(1, repo.goalTemplates().size)
        assertEquals(listOf(goalId), repo.northStarGoalIds())

        // Verify JSON codec handles unknown/legacy fields cleanly
        val legacyJson = JSONObject().put("id", "leg").put("title", "Legacy").put("days", JSONArray())
        val decoded = GrowthJsonCodec.habitFromJson(legacyJson)
        assertEquals("Legacy", decoded.title)
        assertEquals(HabitModes.BUILD, decoded.mode)

        // Verify CloudSyncMapper produces valid bounded payload
        val payload = CloudSyncMapper.buildSelfImprovementPayload("test-uid", KioskPreferences(context), repo)
        assertTrue(payload.containsKey("habitStacks"))
        assertTrue(payload.containsKey("northStarGoalIds"))
    }
}
