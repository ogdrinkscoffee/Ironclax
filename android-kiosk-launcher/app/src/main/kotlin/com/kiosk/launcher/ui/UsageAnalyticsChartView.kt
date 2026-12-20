package com.kiosk.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.usage.DailyUsagePoint
import com.kiosk.launcher.usage.DailyUsageTracker
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dual-axis 7-day combo chart:
 * - Left Y-axis + vertical rounded bars: daily Screen Time (formatted duration)
 * - Right Y-axis + polyline + circular nodes: daily App Block Events count
 * Supports touch/tap inspection of each day column and adapts to global light/dark palettes.
 */
class UsageAnalyticsChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var points: List<DailyUsagePoint> = emptyList()
        set(value) {
            field = value
            selectedIndex = if (value.isNotEmpty()) value.lastIndex else -1
            invalidate()
        }

    var selectedIndex: Int = -1
        private set

    var onDaySelected: ((DailyUsagePoint?) -> Unit)? = null

    private val density = resources.displayMetrics.density

    private var barColor = ContextCompat.getColor(context, R.color.accent)
    private var lineColor = 0xFFD97706.toInt()
    private var gridColor = ContextCompat.getColor(context, R.color.divider)
    private var labelColor = ContextCompat.getColor(context, R.color.text_secondary)
    private var highlightColor = 0x1A0D9488.toInt()
    private var nodeStrokeColor = ContextCompat.getColor(context, R.color.surface)

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = gridColor
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = highlightColor
        style = Paint.Style.FILL
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = barColor
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        strokeWidth = 2.4f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val nodeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        style = Paint.Style.FILL
    }
    private val nodeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = nodeStrokeColor
        strokeWidth = 1.8f * density
        style = Paint.Style.STROKE
    }
    private val leftLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = labelColor
        textAlign = Paint.Align.RIGHT
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            10f,
            resources.displayMetrics
        )
    }
    private val rightLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        textAlign = Paint.Align.LEFT
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            10f,
            resources.displayMetrics
        )
    }
    private val xLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = labelColor
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            10f,
            resources.displayMetrics
        )
    }

    private var plotLeft = 0f
    private var plotWidth = 0f

    fun applyPalette(
        uiAccent: Int,
        grid: Int,
        secondaryText: Int,
        cardBg: Int,
        isDark: Boolean
    ) {
        barColor = uiAccent
        lineColor = if (isDark) 0xFFF59E0B.toInt() else 0xFFD97706.toInt()
        gridColor = grid
        labelColor = secondaryText
        highlightColor = withAlpha(uiAccent, if (isDark) 0.16f else 0.10f)
        nodeStrokeColor = cardBg

        gridPaint.color = gridColor
        highlightPaint.color = highlightColor
        linePaint.color = lineColor
        nodeFillPaint.color = lineColor
        nodeRingPaint.color = nodeStrokeColor
        leftLabelPaint.color = labelColor
        rightLabelPaint.color = lineColor
        xLabelPaint.color = labelColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val padLeft = 42f * density
        val padRight = 32f * density
        val padTop = 10f * density
        val padBottom = 22f * density

        val chartWidth = width - padLeft - padRight
        val chartHeight = height - padTop - padBottom
        if (chartWidth <= 0f || chartHeight <= 0f) return

        plotLeft = padLeft
        plotWidth = chartWidth

        val data = points
        val hasAnyData = data.any { it.screenTimeSeconds > 0 || it.blockedEvents > 0 }
        if (data.isEmpty() || !hasAnyData) {
            drawEmpty(canvas, padLeft, padTop, chartWidth, chartHeight)
            return
        }

        val maxScreenSecs = max(1800, data.maxOf { it.screenTimeSeconds })
        val topScreenSecs = roundUpScreenAxisSeconds(maxScreenSecs)
        val maxBlocks = max(4, data.maxOf { it.blockedEvents })
        val topBlocks = if (maxBlocks % 2 == 0) maxBlocks else maxBlocks + 1

        // Horizontal grid + dual Y-axis ticks (0, 50%, 100%)
        for (step in 0..2) {
            val fraction = step.toFloat() / 2f
            val y = padTop + chartHeight * (1f - fraction)
            canvas.drawLine(padLeft, y, padLeft + chartWidth, y, gridPaint)

            val leftText = DailyUsageTracker.formatDurationCompact((topScreenSecs * fraction).roundToInt())
            canvas.drawText(leftText, padLeft - 6f * density, y + leftLabelPaint.textSize / 3f, leftLabelPaint)

            val rightVal = (topBlocks * fraction).roundToInt().toString()
            canvas.drawText(rightVal, padLeft + chartWidth + 6f * density, y + rightLabelPaint.textSize / 3f, rightLabelPaint)
        }

        val slotWidth = chartWidth / data.size
        val barWidth = max(6f * density, slotWidth * 0.44f)
        val cornerRadius = minOf(6f * density, barWidth / 2f)
        val baseline = padTop + chartHeight

        // Selected day background band
        if (selectedIndex in data.indices) {
            val selLeft = padLeft + slotWidth * selectedIndex + 2f * density
            val selRight = selLeft + slotWidth - 4f * density
            canvas.drawRoundRect(
                RectF(selLeft, padTop, selRight, baseline),
                8f * density,
                8f * density,
                highlightPaint
            )
        }

        // Bars: Screen Time (left axis)
        data.forEachIndexed { idx, pt ->
            val centerX = padLeft + slotWidth * idx + slotWidth / 2f
            val barAlpha = if (selectedIndex < 0 || selectedIndex == idx) 0.92f else 0.48f
            barPaint.color = withAlpha(barColor, barAlpha)
            if (pt.screenTimeSeconds > 0) {
                val barHeight = max(3f * density, chartHeight * (pt.screenTimeSeconds.toFloat() / topScreenSecs).coerceIn(0f, 1f))
                canvas.drawRoundRect(
                    RectF(centerX - barWidth / 2f, baseline - barHeight, centerX + barWidth / 2f, baseline),
                    cornerRadius,
                    cornerRadius,
                    barPaint
                )
            }
            // X-axis MM-dd label
            canvas.drawText(pt.label, centerX, baseline + xLabelPaint.textSize + 5f * density, xLabelPaint)
        }

        // Line + nodes: App Block Events (right axis)
        val linePath = Path()
        val nodeCenters = ArrayList<Pair<Float, Float>>(data.size)
        data.forEachIndexed { idx, pt ->
            val centerX = padLeft + slotWidth * idx + slotWidth / 2f
            val y = padTop + chartHeight * (1f - (pt.blockedEvents.toFloat() / topBlocks).coerceIn(0f, 1f))
            nodeCenters += centerX to y
            if (idx == 0) linePath.moveTo(centerX, y) else linePath.lineTo(centerX, y)
        }
        canvas.drawPath(linePath, linePaint)

        nodeCenters.forEachIndexed { idx, (cx, cy) ->
            val isSelected = idx == selectedIndex
            val radius = if (isSelected) 5f * density else 3.4f * density
            canvas.drawCircle(cx, cy, radius, nodeFillPaint)
            canvas.drawCircle(cx, cy, radius, nodeRingPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val data = points
        if (data.isEmpty() || plotWidth <= 0f) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val relX = (event.x - plotLeft).coerceIn(0f, plotWidth - 1f)
                val idx = ((relX / plotWidth) * data.size).toInt().coerceIn(0, data.lastIndex)
                if (idx != selectedIndex) {
                    selectedIndex = idx
                    onDaySelected?.invoke(data[idx])
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun drawEmpty(
        canvas: Canvas,
        padLeft: Float,
        padTop: Float,
        chartWidth: Float,
        chartHeight: Float
    ) {
        val baseline = padTop + chartHeight
        canvas.drawLine(padLeft, baseline, padLeft + chartWidth, baseline, gridPaint)
        xLabelPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            context.getString(R.string.usage_chart_empty),
            padLeft + chartWidth / 2f,
            padTop + chartHeight / 2f,
            xLabelPaint
        )
    }

    private fun roundUpScreenAxisSeconds(maxSeconds: Int): Int {
        val mins = ceil(maxSeconds / 60.0).toInt().coerceAtLeast(30)
        val step = when {
            mins <= 60 -> 30
            mins <= 240 -> 60
            else -> 120
        }
        val roundedMins = ((mins + step - 1) / step) * step
        return (roundedMins * 60).coerceAtLeast(1800)
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        (alpha.coerceIn(0f, 1f) * 255).roundToInt().shl(24) or (color and 0x00FFFFFF)
}
