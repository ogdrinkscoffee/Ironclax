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
import kotlin.math.max

/**
 * Compact 24-hour vertical bar chart showing total focused minutes per hour of day,
 * highlighting the user's peak focus hour and supporting tap-to-inspect callbacks.
 */
class PeakHoursBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var hourlyMinutes: List<Int> = List(24) { 0 }
        set(value) {
            field = if (value.size == 24) value else List(24) { idx -> value.getOrElse(idx) { 0 } }
            invalidate()
        }

    var onSelectHour: ((hour: Int, minutes: Int) -> Unit)? = null

    private var selectedHour: Int = -1
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = context.resources.displayMetrics.scaledDensity * 10f
        textAlign = Paint.Align.CENTER
    }
    private var accentColor = ContextCompat.getColor(context, R.color.accent)
    private var normalColor = ContextCompat.getColor(context, R.color.accent_soft)
    private var emptyColor = ContextCompat.getColor(context, R.color.surface_alt)
    private val cornerPx = context.dp(3).toFloat()
    private val rect = RectF()

    fun applyPalette(uiAccent: Int, accentSoft: Int, surfaceAlt: Int, secondaryText: Int) {
        accentColor = uiAccent
        normalColor = accentSoft
        emptyColor = surfaceAlt
        labelPaint.color = secondaryText
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val labelSpace = context.dp(18).toFloat()
        val chartH = (height - paddingTop - paddingBottom - labelSpace).coerceAtLeast(context.dp(24).toFloat())
        val availW = (width - paddingLeft - paddingRight).coerceAtLeast(24).toFloat()
        val step = availW / 24f
        val barW = (step * 0.68f).coerceAtLeast(context.dp(3).toFloat())
        val peakVal = max(1, hourlyMinutes.maxOrNull() ?: 0)
        val peakIdx = if (peakVal > 0 && (hourlyMinutes.maxOrNull() ?: 0) > 0) {
            hourlyMinutes.indexOfFirst { it == peakVal }
        } else -1

        for (h in 0..23) {
            val mins = hourlyMinutes[h]
            val ratio = if (mins <= 0) 0f else (mins.toFloat() / peakVal.toFloat()).coerceIn(0.12f, 1f)
            val barH = if (mins <= 0) context.dp(4).toFloat() else (chartH * ratio).coerceAtLeast(context.dp(6).toFloat())
            val cx = paddingLeft + h * step + step / 2f
            val left = cx - barW / 2f
            val bottom = paddingTop + chartH
            rect.set(left, bottom - barH, left + barW, bottom)

            barPaint.color = when {
                h == selectedHour || h == peakIdx -> accentColor
                mins > 0 -> normalColor
                else -> emptyColor
            }
            canvas.drawRoundRect(rect, cornerPx, cornerPx, barPaint)

            if (h == 0 || h == 6 || h == 12 || h == 18 || h == 23) {
                canvas.drawText(h.toString(), cx, height - paddingBottom.toFloat() - context.dp(2), labelPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val availW = (width - paddingLeft - paddingRight).coerceAtLeast(24).toFloat()
            val hour = (((event.x - paddingLeft) / availW) * 24f).toInt().coerceIn(0, 23)
            selectedHour = hour
            invalidate()
            hapticLightTap()
            onSelectHour?.invoke(hour, hourlyMinutes[hour])
            performClick()
            return true
        }
        return event.action == MotionEvent.ACTION_DOWN
    }

    override fun performClick(): Boolean = super.performClick()
}
