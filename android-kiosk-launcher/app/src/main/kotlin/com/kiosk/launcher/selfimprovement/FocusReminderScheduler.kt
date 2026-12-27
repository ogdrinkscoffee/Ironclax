package com.kiosk.launcher.selfimprovement

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.receiver.FocusReminderReceiver
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Schedules gentle multi-time habit check-in reminders (auto-skipping if already done
 * or during Vacation Pause), custom task reminders, and daily journal reflection reminders
 * using [AlarmManager.setAndAllowWhileIdle] so it works reliably on Android 7–16 without
 * demanding exact-alarm privileges.
 */
object FocusReminderScheduler {

    const val ACTION_HABIT_REMINDER = "com.kiosk.launcher.action.HABIT_REMINDER"
    const val ACTION_TASK_REMINDER = "com.kiosk.launcher.action.TASK_REMINDER"
    const val ACTION_JOURNAL_REMINDER = "com.kiosk.launcher.action.JOURNAL_REMINDER"
    const val EXTRA_HABIT_ID = "habit_id"
    const val EXTRA_HABIT_TITLE = "habit_title"
    const val EXTRA_HABIT_SLOT_TIME = "habit_slot_time"
    const val EXTRA_TASK_ID = "task_id"

    private const val KEY_JOURNAL_ENABLED = "journal_reminder_enabled"
    private const val KEY_JOURNAL_HOUR = "journal_reminder_hour"
    private const val KEY_JOURNAL_MINUTE = "journal_reminder_minute"
    private const val REQ_JOURNAL = 9201

    fun isJournalReminderEnabled(context: Context): Boolean =
        KioskPreferences(context).raw(KEY_JOURNAL_ENABLED) == "true"

    fun journalReminderHour(context: Context): Int =
        KioskPreferences(context).raw(KEY_JOURNAL_HOUR)?.toIntOrNull()?.coerceIn(0, 23) ?: 21

    fun journalReminderMinute(context: Context): Int =
        KioskPreferences(context).raw(KEY_JOURNAL_MINUTE)?.toIntOrNull()?.coerceIn(0, 59) ?: 0

    fun setJournalReminder(context: Context, enabled: Boolean, hour: Int = 21, minute: Int = 0) {
        val prefs = KioskPreferences(context)
        prefs.putRaw(KEY_JOURNAL_ENABLED, enabled.toString())
        prefs.putRaw(KEY_JOURNAL_HOUR, hour.coerceIn(0, 23).toString())
        prefs.putRaw(KEY_JOURNAL_MINUTE, minute.coerceIn(0, 59).toString())
        if (enabled) {
            scheduleJournalNext(context, hour, minute)
        } else {
            cancelJournalReminder(context)
        }
    }

    /** Schedules either the multi-time list (`reminderTimes`) or the legacy single `reminderHour`/`reminderMinute`. */
    fun scheduleHabitReminder(context: Context, habit: Habit) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val slots = resolvedReminderSlots(habit)
        // Cancel legacy single alarm if empty
        if (slots.isEmpty() || habit.archived) {
            am.cancel(habitPendingIntent(context, habit.id, habit.title, ""))
            return
        }
        val nextSlot = nextSlotTriggerMs(slots) ?: return
        val pi = habitPendingIntent(context, habit.id, habit.title, nextSlot.first)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextSlot.second, pi)
        }
    }

    fun cancelHabitReminder(context: Context, habitId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(habitPendingIntent(context, habitId, "", ""))
    }

    fun scheduleTaskReminder(context: Context, task: Task) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = taskPendingIntent(context, task.id)
        if (task.done || task.archived || task.reminderAtIso.isBlank()) {
            am.cancel(pi)
            return
        }
        val triggerMs = parseReminderIsoMs(task.reminderAtIso) ?: run {
            am.cancel(pi)
            return
        }
        if (triggerMs <= System.currentTimeMillis() + 5_000L) {
            am.cancel(pi)
            return
        }
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
    }

    fun cancelTaskReminder(context: Context, taskId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(taskPendingIntent(context, taskId))
    }

    fun scheduleJournalNext(context: Context, hour: Int = journalReminderHour(context), minute: Int = journalReminderMinute(context)) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = journalPendingIntent(context)
        val triggerAt = nextTriggerMs(hour, minute)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    fun cancelJournalReminder(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(journalPendingIntent(context))
    }

    fun rescheduleAll(context: Context) {
        val repo = SelfImprovementRepository(context)
        repo.habits().forEach { habit ->
            if (!habit.archived && resolvedReminderSlots(habit).isNotEmpty()) {
                scheduleHabitReminder(context, habit)
            }
        }
        repo.tasks().forEach { task ->
            if (!task.done && !task.archived && task.reminderAtIso.isNotBlank()) {
                scheduleTaskReminder(context, task)
            }
        }
        if (isJournalReminderEnabled(context)) {
            scheduleJournalNext(context)
        }
    }

    internal fun resolvedReminderSlots(habit: Habit): List<String> {
        val parsed = habit.reminderTimes
            .map { it.trim() }
            .filter { Regex("^\\d{1,2}:\\d{2}$").matches(it) }
            .distinct()
            .sorted()
        if (parsed.isNotEmpty()) return parsed
        if (habit.reminderHour in 0..23) {
            return listOf(String.format(Locale.US, "%02d:%02d", habit.reminderHour, habit.reminderMinute.coerceIn(0, 59)))
        }
        return emptyList()
    }

    internal fun nextSlotTriggerMs(slots: List<String>, nowMs: Long = System.currentTimeMillis()): Pair<String, Long>? {
        var bestSlot: String? = null
        var bestMs = Long.MAX_VALUE
        slots.forEach { slot ->
            val parts = slot.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: return@forEach
            val ms = nextTriggerMs(hour, minute, nowMs)
            if (ms < bestMs) {
                bestMs = ms
                bestSlot = slot
            }
        }
        return if (bestSlot != null) bestSlot!! to bestMs else null
    }

    internal fun nextTriggerMs(hour: Int, minute: Int, nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    internal fun parseReminderIsoMs(raw: String): Long? {
        val trimmed = raw.trim().take(16).replace('T', ' ')
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { isLenient = false }
        return runCatching { sdf.parse(trimmed)?.time }.getOrNull()
    }

    private fun habitPendingIntent(context: Context, habitId: String, title: String, slot: String): PendingIntent {
        val intent = Intent(context, FocusReminderReceiver::class.java).apply {
            action = ACTION_HABIT_REMINDER
            putExtra(EXTRA_HABIT_ID, habitId)
            putExtra(EXTRA_HABIT_TITLE, title)
            putExtra(EXTRA_HABIT_SLOT_TIME, slot)
        }
        val reqCode = 9300 + (habitId.hashCode() and 0x7FFF) % 1000
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun taskPendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, FocusReminderReceiver::class.java).apply {
            action = ACTION_TASK_REMINDER
            putExtra(EXTRA_TASK_ID, taskId)
        }
        val reqCode = 9700 + (taskId.hashCode() and 0x7FFF) % 1000
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun journalPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, FocusReminderReceiver::class.java).apply {
            action = ACTION_JOURNAL_REMINDER
        }
        return PendingIntent.getBroadcast(
            context,
            REQ_JOURNAL,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
