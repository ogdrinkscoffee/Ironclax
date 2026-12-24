package com.kiosk.launcher.selfimprovement

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.receiver.FocusReminderReceiver
import java.util.Calendar

/**
 * Schedules gentle habit check-in and daily journal reflection reminders using
 * [AlarmManager.setAndAllowWhileIdle] so it works reliably on Android 7–16 without
 * demanding exact-alarm privileges.
 */
object FocusReminderScheduler {

    const val ACTION_HABIT_REMINDER = "com.kiosk.launcher.action.HABIT_REMINDER"
    const val ACTION_JOURNAL_REMINDER = "com.kiosk.launcher.action.JOURNAL_REMINDER"
    const val EXTRA_HABIT_ID = "habit_id"
    const val EXTRA_HABIT_TITLE = "habit_title"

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

    fun scheduleHabitReminder(context: Context, habit: Habit) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = habitPendingIntent(context, habit.id, habit.title)
        if (habit.reminderHour !in 0..23) {
            am.cancel(pi)
            return
        }
        val triggerAt = nextTriggerMs(habit.reminderHour, habit.reminderMinute)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    fun cancelHabitReminder(context: Context, habitId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(habitPendingIntent(context, habitId, ""))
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
            if (habit.reminderHour in 0..23) {
                scheduleHabitReminder(context, habit)
            }
        }
        if (isJournalReminderEnabled(context)) {
            scheduleJournalNext(context)
        }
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

    private fun habitPendingIntent(context: Context, habitId: String, title: String): PendingIntent {
        val intent = Intent(context, FocusReminderReceiver::class.java).apply {
            action = ACTION_HABIT_REMINDER
            putExtra(EXTRA_HABIT_ID, habitId)
            putExtra(EXTRA_HABIT_TITLE, title)
        }
        val reqCode = 9300 + (habitId.hashCode() and 0x7FFF) % 1000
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
