package com.kiosk.launcher.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.SelfImprovementActivity

/**
 * Clean streak, best streak, and urge victories widget tapping directly into Focus & Growth.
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
        val urges = growth.urgeVictories.coerceAtLeast(0)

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
                    context.getString(R.string.widget_streak_detail_fmt, best, urges)
                )
                setOnClickPendingIntent(R.id.streakWidgetRoot, pendingTap)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
