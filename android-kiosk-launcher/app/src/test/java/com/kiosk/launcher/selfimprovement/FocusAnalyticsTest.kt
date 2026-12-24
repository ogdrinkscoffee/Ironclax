package com.kiosk.launcher.selfimprovement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FocusAnalyticsTest {

    @Test
    fun taskGroupingSeparatesTodayUpcomingAndCompleted() {
        val tasks = listOf(
            Task("1", "Overdue", TaskPriorities.LOW, "", false, dueDate = "2026-05-01"),
            Task("2", "Due today", TaskPriorities.HIGH, "09:00", false, dueDate = "2026-05-05"),
            Task("3", "Future", TaskPriorities.MEDIUM, "", false, dueDate = "2026-05-09"),
            Task("4", "Done item", TaskPriorities.LOW, "", true, dueDate = "2026-05-05")
        )
        val grouped = TaskScheduler.groupTasks(tasks, "2026-05-05")
        assertEquals(listOf("2", "1"), grouped.today.map { it.id })
        assertEquals(listOf("3"), grouped.upcoming.map { it.id })
        assertEquals(listOf("4"), grouped.completed.map { it.id })
    }

    @Test
    fun recurrenceSkipsWeekendForWeekdaysMode() {
        // 2026-05-08 is a Friday -> next weekday must be Monday 2026-05-11.
        assertEquals("2026-05-11", TaskScheduler.nextDueDateIso("2026-05-08", TaskRecurrence.WEEKDAYS, "2026-05-08"))
        assertEquals("2026-05-09", TaskScheduler.nextDueDateIso("2026-05-08", TaskRecurrence.DAILY, "2026-05-08"))
        assertEquals("2026-05-15", TaskScheduler.nextDueDateIso("2026-05-08", TaskRecurrence.WEEKLY, "2026-05-08"))
        assertNull(TaskScheduler.nextDueDateIso("2026-05-08", TaskRecurrence.NONE, "2026-05-08"))
    }

    @Test
    fun habitGraceDayBridgesStreakAndRespectsWeeklyCooldown() {
        val today = 20_000L
        val habit = Habit(
            id = "h1",
            title = "Read",
            category = HabitCategories.FOCUS,
            days = listOf(today - 3, today - 2, today),
            graceDayEpochDay = today - 1
        )
        assertEquals(4, HabitAnalytics.streakWithGrace(habit, today))
        assertFalse(HabitAnalytics.canUseGraceToday(habit, today))
        assertFalse(HabitAnalytics.canUseGraceToday(habit.copy(days = listOf(today - 3, today - 2)), today))
        assertTrue(HabitAnalytics.canUseGraceToday(habit.copy(days = listOf(today - 10), graceDayEpochDay = today - 8), today))
    }

    @Test
    fun habitCells30MarksDoneGraceAndTodayCorrectly() {
        val today = 20_000L
        val habit = Habit(
            id = "h2",
            title = "Walk",
            category = HabitCategories.HEALTH,
            days = listOf(today),
            graceDayEpochDay = today - 1
        )
        val cells = HabitAnalytics.cells30(habit, today)
        assertEquals(30, cells.size)
        assertEquals(HabitDayStatus.DONE, cells.last().status)
        assertTrue(cells.last().isToday)
        assertEquals(HabitDayStatus.GRACE, cells[28].status)
        assertEquals(HabitDayStatus.MISSED, cells[0].status)
    }

    @Test
    fun focusScoreAndPeakHourStayBounded() {
        val sessions = listOf(
            FocusSessionEntry(day = 100L, hourOfDay = 9, minutes = 50),
            FocusSessionEntry(day = 101L, hourOfDay = 9, minutes = 25),
            FocusSessionEntry(day = 101L, hourOfDay = 15, minutes = 40)
        )
        assertEquals(9, FocusAnalytics.bestFocusHour(sessions))
        assertEquals(75, FocusAnalytics.peakHourMinutes(sessions)[9])
        assertEquals(100, FocusAnalytics.focusScore(30, 100, 90, 8))
        assertEquals(0, FocusAnalytics.focusScore(0, 0, 0, 0))
    }

    @Test
    fun noteHelpersNormalizeTagsAndCountWords() {
        assertEquals(listOf("journal", "focus", "deep"), NoteHelpers.parseTagsCsv("#Journal, focus  DEEP, journal"))
        assertEquals(4, NoteHelpers.wordCount("One  two\nthree\tfour"))
        assertEquals(0, NoteHelpers.wordCount("   "))
    }
}
