package com.kiosk.launcher.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.SelfImprovementActivity

/**
 * Clean streak, habit ratio, and daily focus minutes widget tapping directly into Focus & Growth.
 */
class StreakWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val prefs = KioskPreferences(context)
        val growth = SelfImprovementRepository(context)
        val streak = prefs.streak.coerceAtLeast(0)
        val best = prefs.bestStreak.coerceAtLeast(streak)
        val habitProg = growth.todayHabitProgress()
        val focusMins = growth.todayFocusMinutes()

        val tapIntent = Intent(context, SelfImprovementActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingTap = PendingIntent.getActivity(
            context,
            401,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_streak).apply {
                setTextViewText(R.id.widgetStreakDays, context.getString(R.string.widget_streak_days_fmt, streak))
                setTextViewText(
                    R.id.widgetStreakDetail,
                    context.getString(R.string.widget_streak_best_habits_fmt, best, habitProg.completed, habitProg.total)
                )
                setTextViewText(
                    R.id.widgetFocusSummary,
                    context.getString(R.string.widget_focus_today_fmt, focusMins)
                )
                setOnClickPendingIntent(R.id.streakWidgetRoot, pendingTap)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, StreakWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    val intent = Intent(context, StreakWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            }
        }
    }
}
