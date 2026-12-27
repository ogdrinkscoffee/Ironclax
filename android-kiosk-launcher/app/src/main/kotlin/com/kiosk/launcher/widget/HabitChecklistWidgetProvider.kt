package com.kiosk.launcher.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.kiosk.launcher.R
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.HabitLogEntry
import com.kiosk.launcher.selfimprovement.HabitLogStatus
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.SelfImprovementActivity

/**
 * Interactive Home screen Habit Checklist Widget allowing users to check off
 * up to 4 active daily habits directly from the launcher home screen.
 */
class HabitChecklistWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE_HABIT) {
            val habitId = intent.getStringExtra(EXTRA_HABIT_ID).orEmpty()
            if (habitId.isNotEmpty()) {
                val repo = SelfImprovementRepository(context)
                val habit = repo.habits().firstOrNull { it.id == habitId }
                if (habit != null) {
                    val todayIso = repo.todayIso()
                    val cur = GrowthEngines.getHabitDayStatus(habit, todayIso)
                    val next = if (cur == HabitLogStatus.FULL) HabitLogStatus.MISSED else HabitLogStatus.FULL
                    repo.upsertHabitLog(
                        habit.id,
                        HabitLogEntry(date = todayIso, status = next, value = if (next == HabitLogStatus.FULL) habit.targetValue else 0.0)
                    )
                    GrowthWidgets.refreshAll(context)
                    return
                }
            }
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val repo = SelfImprovementRepository(context)
        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        val active = repo.habits()
            .filter { !it.archived }
            .sortedBy { it.sortOrder }
            .take(4)

        val doneCount = active.count {
            val st = GrowthEngines.getHabitDayStatus(it, todayIso)
            st == HabitLogStatus.FULL || st == HabitLogStatus.MIN || st == "freeze"
        }

        val openIntent = Intent(context, SelfImprovementActivity::class.java).apply {
            putExtra(SelfImprovementActivity.EXTRA_INITIAL_TAB, SelfImprovementActivity.TAB_HABITS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPi = PendingIntent.getActivity(
            context,
            410,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rowIds = listOf(
            Triple(R.id.habitWidgetRow0, R.id.habitWidgetCheck0, R.id.habitWidgetTitle0),
            Triple(R.id.habitWidgetRow1, R.id.habitWidgetCheck1, R.id.habitWidgetTitle1),
            Triple(R.id.habitWidgetRow2, R.id.habitWidgetCheck2, R.id.habitWidgetTitle2),
            Triple(R.id.habitWidgetRow3, R.id.habitWidgetCheck3, R.id.habitWidgetTitle3)
        )

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_habit_checklist).apply {
                setTextViewText(R.id.habitWidgetCount, "$doneCount/${active.size}")
                setOnClickPendingIntent(R.id.habitChecklistHeader, openPi)

                rowIds.forEachIndexed { idx, (rowId, checkId, titleId) ->
                    val habit = active.getOrNull(idx)
                    if (habit == null) {
                        setViewVisibility(rowId, View.GONE)
                    } else {
                        val st = GrowthEngines.getHabitDayStatus(habit, todayIso)
                        val isDone = st == HabitLogStatus.FULL || st == HabitLogStatus.MIN
                        val strength = GrowthEngines.computeHabitStrength(habit, todayIso, settings)
                        setViewVisibility(rowId, View.VISIBLE)
                        setTextViewText(
                            checkId,
                            when {
                                st == "freeze" -> "❄"
                                isDone -> "✓"
                                else -> "○"
                            }
                        )
                        setTextViewText(titleId, "${habit.title} · $strength%")

                        val toggleIntent = Intent(context, HabitChecklistWidgetProvider::class.java).apply {
                            action = ACTION_TOGGLE_HABIT
                            putExtra(EXTRA_HABIT_ID, habit.id)
                        }
                        val togglePi = PendingIntent.getBroadcast(
                            context,
                            420 + (habit.id.hashCode() and 0x7FF),
                            toggleIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        setOnClickPendingIntent(rowId, togglePi)
                    }
                }
                setViewVisibility(R.id.habitWidgetEmpty, if (active.isEmpty()) View.VISIBLE else View.GONE)
                if (active.isEmpty()) {
                    setOnClickPendingIntent(R.id.habitWidgetEmpty, openPi)
                }
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    companion object {
        const val ACTION_TOGGLE_HABIT = "com.kiosk.launcher.action.WIDGET_TOGGLE_HABIT"
        const val EXTRA_HABIT_ID = "widget_habit_id"

        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, HabitChecklistWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    val intent = Intent(context, HabitChecklistWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            }
        }
    }
}
