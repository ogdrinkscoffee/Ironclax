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
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.SelfImprovementActivity

/**
 * Posts gentle habit and daily journal notifications (never starts an activity
 * from the background) and schedules the next day's reminder automatically.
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
                val today = repo.today()
                val alreadyDone = habit.days.contains(today) || habit.graceDayEpochDay == today
                if (!alreadyDone) {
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
                if (habit.reminderHour in 0..23) {
                    FocusReminderScheduler.scheduleHabitReminder(context, habit)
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
