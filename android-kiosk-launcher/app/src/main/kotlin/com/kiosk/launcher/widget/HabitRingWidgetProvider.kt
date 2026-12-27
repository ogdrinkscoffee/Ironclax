package com.kiosk.launcher.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.HabitLogStatus
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.SelfImprovementActivity
import kotlin.math.roundToInt

/**
 * Compact Habit Progress Ring widget showing today's completion ring,
 * average rolling Loop-style strength, and XP level.
 */
class HabitRingWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val prefs = KioskPreferences(context)
        val repo = SelfImprovementRepository(context)
        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        val habits = repo.habits().filter { !it.archived }
        val doneCount = habits.count {
            val st = GrowthEngines.getHabitDayStatus(it, todayIso)
            st == HabitLogStatus.FULL || st == HabitLogStatus.MIN || st == "freeze"
        }
        val pct = if (habits.isEmpty()) 0 else ((doneCount * 100f) / habits.size).roundToInt().coerceIn(0, 100)
        val avgStrength = if (habits.isEmpty()) 0 else habits.map { GrowthEngines.computeHabitStrength(it, todayIso, settings) }.average().roundToInt()
        val xp = GrowthEngines.computeHabitXpAndBadges(
            habits = repo.habits(),
            cleanStreakDays = prefs.streak,
            focusSessionCount = repo.focusSessions().size,
            settings = settings,
            todayIso = todayIso
        )
        val paused = GrowthEngines.isDateInVacationPause(settings, todayIso)
        val accent = ContextCompat.getColor(context, R.color.lock_accent)
        val ringBitmap = renderRingBitmap(pct, accent)

        val tapIntent = Intent(context, SelfImprovementActivity::class.java).apply {
            putExtra(SelfImprovementActivity.EXTRA_INITIAL_TAB, SelfImprovementActivity.TAB_HABITS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingTap = PendingIntent.getActivity(
            context,
            430,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_habit_ring).apply {
                setImageViewBitmap(R.id.habitRingImage, ringBitmap)
                setTextViewText(R.id.habitRingPercent, "$pct%")
                setTextViewText(R.id.habitRingRatio, "$doneCount/${habits.size} today")
                setTextViewText(
                    R.id.habitRingMeta,
                    if (paused) context.getString(R.string.growth_vacation_paused_short)
                    else "Avg $avgStrength% · Lv ${xp.level}"
                )
                setOnClickPendingIntent(R.id.habitRingWidgetRoot, pendingTap)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun renderRingBitmap(percent: Int, accentColor: Int): Bitmap {
        val size = 180
        val stroke = 18f
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pad = stroke / 2f + 4f
        val rect = RectF(pad, pad, size - pad, size - pad)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = Color.argb(65, 148, 163, 184)
        }
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = stroke
            color = accentColor
        }
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        canvas.drawArc(rect, -90f, (percent.coerceIn(0, 100) * 3.6f), false, arcPaint)
        return bmp
    }

    companion object {
        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, HabitRingWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    val intent = Intent(context, HabitRingWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                    context.sendBroadcast(intent)
                }
            }
        }
    }
}
