package com.kiosk.launcher.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.selfimprovement.FocusReminderScheduler
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.SelfImprovementActivity

/**
 * Posts gentle completion-aware habit reminders (auto-skipping if already done, not due,
 * or during Vacation Pause), custom task reminders, and daily journal notifications
 * without starting any activity from the background.
 */
class FocusReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        ensureChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        when (intent.action) {
            FocusReminderScheduler.ACTION_HABIT_REMINDER -> {
                val habitId = intent.getStringExtra(FocusReminderScheduler.EXTRA_HABIT_ID).orEmpty()
                val repo = SelfImprovementRepository(context)
                val habit = repo.habits().firstOrNull { it.id == habitId } ?: return
                val todayIso = repo.todayIso()
                val settings = repo.habitSettings()
                val shouldSkip = GrowthEngines.shouldSkipHabitReminder(habit, todayIso, settings)
                if (!shouldSkip) {
                    val tapIntent = Intent(context, SelfImprovementActivity::class.java).apply {
                        putExtra(SelfImprovementActivity.EXTRA_INITIAL_TAB, SelfImprovementActivity.TAB_HABITS)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    val pi = PendingIntent.getActivity(
                        context,
                        9500 + (habitId.hashCode() and 0x7FF),
                        tapIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle(context.getString(R.string.focus_notif_habit_title, habit.title))
                        .setContentText(context.getString(R.string.focus_notif_habit_body))
                        .setContentIntent(pi)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .build()
                    runCatching {
                        manager.notify(9600 + (habitId.hashCode() and 0x3FF), notification)
                    }
                }
                if (!habit.archived && FocusReminderScheduler.resolvedReminderSlots(habit).isNotEmpty()) {
                    FocusReminderScheduler.scheduleHabitReminder(context, habit)
                }
            }

            FocusReminderScheduler.ACTION_TASK_REMINDER -> {
                val taskId = intent.getStringExtra(FocusReminderScheduler.EXTRA_TASK_ID).orEmpty()
                val repo = SelfImprovementRepository(context)
                val task = repo.tasks().firstOrNull { it.id == taskId } ?: return
                if (!task.done && !task.archived) {
                    val tapIntent = Intent(context, SelfImprovementActivity::class.java).apply {
                        putExtra(SelfImprovementActivity.EXTRA_INITIAL_TAB, SelfImprovementActivity.TAB_TASKS)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    val pi = PendingIntent.getActivity(
                        context,
                        9750 + (taskId.hashCode() and 0x7FF),
                        tapIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle(task.title)
                        .setContentText(context.getString(R.string.growth_task_reminder_body))
                        .setContentIntent(pi)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .build()
                    runCatching {
                        manager.notify(9800 + (taskId.hashCode() and 0x3FF), notification)
                    }
                }
            }

            FocusReminderScheduler.ACTION_JOURNAL_REMINDER -> {
                val tapIntent = Intent(context, SelfImprovementActivity::class.java).apply {
                    putExtra(SelfImprovementActivity.EXTRA_INITIAL_TAB, SelfImprovementActivity.TAB_NOTES)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val pi = PendingIntent.getActivity(
                    context,
                    9501,
                    tapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(context.getString(R.string.focus_notif_journal_title))
                    .setContentText(context.getString(R.string.focus_notif_journal_body))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                runCatching {
                    manager.notify(9601, notification)
                }
                if (FocusReminderScheduler.isJournalReminderEnabled(context)) {
                    FocusReminderScheduler.scheduleJournalNext(context)
                }
            }
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    context.getString(R.string.focus_notif_channel_reminders),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }

    companion object {
        const val CHANNEL_REMINDERS = "ironclax_focus_reminders"
    }
}
