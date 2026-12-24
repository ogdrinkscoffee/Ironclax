package com.kiosk.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.PowerModeManager
import kotlin.math.min
import kotlin.math.sin

/**
 * Smooth rounded-cap circular progress ring for both the compact Today hero
 * and the full-screen active Focus session screen.
 */
class FocusTimerRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var progress: Float = 0f
    private var ringStrokePx: Float = context.dp(10).toFloat()
    private var trackColor: Int = ContextCompat.getColor(context, R.color.divider)
    private var activeColor: Int = ContextCompat.getColor(context, R.color.accent)
    private var haloColor: Int = ContextCompat.getColor(context, R.color.accent)
    private var breathingPhase: Float = 0f
    private var breathingAnimator: ValueAnimator? = null
    private var shouldBreathe: Boolean = false

    private val rect = RectF()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun setProgress(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        if (progress != clamped) {
            progress = clamped
            invalidate()
        }
    }

    fun setStrokeDp(dpValue: Int) {
        ringStrokePx = context.dp(dpValue).toFloat()
        invalidate()
    }

    fun setRingColors(track: Int, active: Int, halo: Int = active) {
        trackColor = track
        activeColor = active
        haloColor = halo
        invalidate()
    }

    fun setBreathing(enabled: Boolean) {
        shouldBreathe = enabled
        updateBreathingAnimator()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateBreathingAnimator()
    }

    override fun onDetachedFromWindow() {
        breathingAnimator?.cancel()
        breathingAnimator = null
        super.onDetachedFromWindow()
    }

    private fun updateBreathingAnimator() {
        val allowMotion = shouldBreathe &&
            !context.isReducedMotionEnabled() &&
            !PowerModeManager.isLowPower(context)
        if (!allowMotion) {
            breathingAnimator?.cancel()
            breathingAnimator = null
            breathingPhase = 0f
            invalidate()
            return
        }
        if (breathingAnimator != null) return
        breathingAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 6400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                breathingPhase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val inset = ringStrokePx * 1.4f
        val radius = (size / 2f) - inset

        if (shouldBreathe && breathingAnimator != null) {
            val wave = (sin(breathingPhase.toDouble()) + 1.0) * 0.5
            val haloAlpha = (14 + wave * 24).toInt().coerceIn(0, 60)
            haloPaint.color = (haloColor and 0x00FFFFFF) or (haloAlpha shl 24)
            canvas.drawCircle(cx, cy, radius * (0.86f + wave.toFloat() * 0.08f), haloPaint)
        }

        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        trackPaint.strokeWidth = ringStrokePx
        trackPaint.color = trackColor
        canvas.drawOval(rect, trackPaint)

        if (progress > 0.002f) {
            progressPaint.strokeWidth = ringStrokePx
            progressPaint.color = activeColor
            canvas.drawArc(rect, -90f, 360f * progress, false, progressPaint)
        }
    }
}
