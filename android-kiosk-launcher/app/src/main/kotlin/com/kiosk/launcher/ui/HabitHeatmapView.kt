package com.kiosk.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.selfimprovement.HabitDayCell
import com.kiosk.launcher.selfimprovement.HabitDayStatus

/**
 * Interactive 30-day habit heatmap (6 columns x 5 rows, or 10 x 3 on wide screens).
 * Tapping any square invokes [onToggleDay] so users can backfill missed days directly.
 */
class HabitHeatmapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var cells: List<HabitDayCell> = emptyList()
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    var onToggleDay: ((Long) -> Unit)? = null

    private var cols = 10
    private var rows = 3
    private val cellRects = mutableListOf<Pair<RectF, Long>>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val todayStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(2).toFloat()
        color = ContextCompat.getColor(context, R.color.accent)
    }

    private var colorDone = ContextCompat.getColor(context, R.color.accent)
    private val colorGrace = ContextCompat.getColor(context, R.color.warning)
    private var colorMissed = ContextCompat.getColor(context, R.color.surface_alt)
    private val cornerPx = context.dp(6).toFloat()
    private val gapPx = context.dp(5).toFloat()

    fun applyPalette(uiAccent: Int, surfaceAlt: Int) {
        colorDone = uiAccent
        colorMissed = surfaceAlt
        todayStroke.color = uiAccent
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        cols = if (w >= context.dp(340)) 10 else 6
        rows = if (cells.isEmpty()) 3 else ((cells.size + cols - 1) / cols).coerceAtLeast(1)
        val availableW = (w - paddingLeft - paddingRight - gapPx * (cols - 1)).coerceAtLeast(1f)
        val cellSize = (availableW / cols).coerceIn(context.dp(18).toFloat(), context.dp(30).toFloat())
        val desiredH = (rows * cellSize + (rows - 1) * gapPx + paddingTop + paddingBottom).toInt()
        setMeasuredDimension(w, resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        cellRects.clear()
        if (cells.isEmpty()) return
        val availableW = (width - paddingLeft - paddingRight - gapPx * (cols - 1)).coerceAtLeast(1f)
        val cellSize = (availableW / cols).coerceIn(context.dp(18).toFloat(), context.dp(30).toFloat())
        val totalGridW = cols * cellSize + (cols - 1) * gapPx
        val startX = paddingLeft + ((width - paddingLeft - paddingRight) - totalGridW).coerceAtLeast(0f) / 2f
        val startY = paddingTop.toFloat()

        cells.forEachIndexed { index, cell ->
            val r = index / cols
            val c = index % cols
            val left = startX + c * (cellSize + gapPx)
            val top = startY + r * (cellSize + gapPx)
            val rect = RectF(left, top, left + cellSize, top + cellSize)
            cellRects.add(rect to cell.epochDay)

            paint.color = when (cell.status) {
                HabitDayStatus.DONE -> colorDone
                HabitDayStatus.GRACE -> colorGrace
                HabitDayStatus.MISSED -> colorMissed
            }
            canvas.drawRoundRect(rect, cornerPx, cornerPx, paint)
            if (cell.isToday) {
                canvas.drawRoundRect(rect, cornerPx, cornerPx, todayStroke)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP && onToggleDay != null) {
            val x = event.x
            val y = event.y
            val hit = cellRects.firstOrNull { (rect, _) -> rect.contains(x, y) }
            if (hit != null) {
                hapticLightTap()
                onToggleDay?.invoke(hit.second)
                performClick()
                return true
            }
            return false
        }
        return event.action == MotionEvent.ACTION_DOWN
    }

    override fun performClick(): Boolean = super.performClick()
}
