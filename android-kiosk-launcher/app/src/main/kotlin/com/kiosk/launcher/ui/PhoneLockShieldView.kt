package com.kiosk.launcher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.kiosk.launcher.admin.PowerModeManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Compact animated Phone + Lock Shield badge matching the web HeroSecurityCanvas aesthetic.
 * Automatically pauses when detached, hidden, backgrounded, under reduced motion, or in
 * Low Battery Mode. Zero per-frame allocations inside [onDraw].
 */
class PhoneLockShieldView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A1220.toInt()
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33FFFFFF
        style = Paint.Style.STROKE
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val radarFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2638BDF8
        style = Paint.Style.FILL
    }
    private val radarEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x9938BDF8.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x7A7DD3FC
        style = Paint.Style.STROKE
    }
    private val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xD938BDF8.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val minorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x6194A3B8
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val innerArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAD38BDF8.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val satHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x4738BDF8
        style = Paint.Style.FILL
    }
    private val satCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF5E0F2FE.toInt()
        style = Paint.Style.FILL
    }
    private val shieldFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE6111C33.toInt()
        style = Paint.Style.FILL
    }
    private val shieldStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC7DD3FC.toInt()
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val phoneFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF091326.toInt()
        style = Paint.Style.FILL
    }
    private val phoneStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xD993C5FD.toInt()
        style = Paint.Style.STROKE
    }
    private val lockShacklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE0F2FE.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val lockBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF38BDF8.toInt()
        style = Paint.Style.FILL
    }
    private val keyholePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A1220.toInt()
        style = Paint.Style.FILL
    }

    private val frameRect = RectF()
    private val radarRect = RectF()
    private val innerArcRect = RectF()
    private val phoneRect = RectF()
    private val lockBodyRect = RectF()
    private val shackleRect = RectF()
    private val shieldPath = Path()
    private val tickStartsX = FloatArray(12)
    private val tickStartsY = FloatArray(12)
    private val tickEndsX = FloatArray(12)
    private val tickEndsY = FloatArray(12)
    private val satX = FloatArray(3)
    private val satY = FloatArray(3)

    private var cx = 0f
    private var cy = 0f
    private var baseR = 0f
    private var cornerR = 0f
    private var dotR = 2f
    private var phoneCornerR = 2f
    private var lockCornerR = 1.5f
    private var bobAmplitude = 0f
    private var radarLeadingX = 0f
    private var radarLeadingY = 0f

    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val minSide = min(w, h).toFloat()
        cx = w * 0.5f
        cy = h * 0.5f
        baseR = minSide * 0.36f
        cornerR = minSide * 0.22f
        bobAmplitude = baseR * 0.06f

        val pad = minSide * 0.03f
        frameRect.set(pad, pad, w - pad, h - pad)

        borderPaint.strokeWidth = (minSide * 0.028f).coerceAtLeast(1f)
        radarEdgePaint.strokeWidth = (minSide * 0.026f).coerceAtLeast(1f)
        outerRingPaint.strokeWidth = (minSide * 0.03f).coerceAtLeast(1.1f)
        outerRingPaint.pathEffect = DashPathEffect(
            floatArrayOf((minSide * 0.08f).coerceAtLeast(3f), (minSide * 0.11f).coerceAtLeast(4f)),
            0f
        )
        majorTickPaint.strokeWidth = (minSide * 0.035f).coerceAtLeast(1.2f)
        minorTickPaint.strokeWidth = (minSide * 0.02f).coerceAtLeast(0.8f)
        innerArcPaint.strokeWidth = (minSide * 0.04f).coerceAtLeast(1.4f)
        shieldStrokePaint.strokeWidth = (minSide * 0.032f).coerceAtLeast(1.1f)
        phoneStrokePaint.strokeWidth = (minSide * 0.026f).coerceAtLeast(0.9f)
        lockShacklePaint.strokeWidth = (minSide * 0.032f).coerceAtLeast(1.1f)

        glowPaint.shader = RadialGradient(
            cx,
            cy,
            (baseR * 1.45f).coerceAtLeast(1f),
            intArrayOf(0x3838BDF8, 0x120EA5E9, 0x000A1220),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        val radarR = baseR * 1.12f
        radarRect.set(-radarR, -radarR, radarR, radarR)
        val leadAngle = 0.25
        radarLeadingX = (cos(leadAngle) * radarR).toFloat()
        radarLeadingY = (sin(leadAngle) * radarR).toFloat()

        val innerR = baseR * 0.88f
        innerArcRect.set(-innerR, -innerR, innerR, innerR)

        for (i in 0 until 12) {
            val angle = (i.toDouble() / 12.0) * PI * 2.0
            val rIn = baseR * if (i % 3 == 0) 1.02f else 1.07f
            val rOut = baseR * 1.18f
            val ca = cos(angle).toFloat()
            val sa = sin(angle).toFloat()
            tickStartsX[i] = ca * rIn
            tickStartsY[i] = sa * rIn
            tickEndsX[i] = ca * rOut
            tickEndsY[i] = sa * rOut
        }

        dotR = (minSide * 0.038f).coerceIn(1.4f, 3.4f)
        for (n in 0 until 3) {
            val angle = (n.toDouble() * PI * 2.0) / 3.0 + 0.45
            satX[n] = (cos(angle) * innerR).toFloat()
            satY[n] = (sin(angle) * innerR).toFloat()
        }

        // Shield silhouette centered at (0, 0)
        val sw = baseR * 0.62f
        val sh = baseR * 0.72f
        shieldPath.reset()
        shieldPath.moveTo(0f, -sh)
        shieldPath.lineTo(sw, -sh * 0.62f)
        shieldPath.quadTo(sw * 0.96f, sh * 0.36f, 0f, sh)
        shieldPath.quadTo(-sw * 0.96f, sh * 0.36f, -sw, -sh * 0.62f)
        shieldPath.close()

        // Centered smartphone silhouette
        val pw = baseR * 0.32f
        val ph = baseR * 0.50f
        phoneRect.set(-pw, -ph, pw, ph)
        phoneCornerR = (pw * 0.28f).coerceAtLeast(1.5f)

        // Centered padlock inside phone screen
        val lw = pw * 0.58f
        val lhTop = -ph * 0.04f
        val lhBottom = ph * 0.42f
        lockBodyRect.set(-lw, lhTop, lw, lhBottom)
        lockCornerR = (lw * 0.28f).coerceAtLeast(1.2f)

        val sr = lw * 0.62f
        shackleRect.set(-sr, lhTop - sr * 1.45f, sr, lhTop + sr * 0.55f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        // Dark vault background card + rim
        canvas.drawRoundRect(frameRect, cornerR, cornerR, bgPaint)
        canvas.drawRoundRect(frameRect, cornerR, cornerR, borderPaint)

        // Soft radial glow
        canvas.drawCircle(cx, cy, baseR * 1.42f, glowPaint)

        val animating = animator?.isStarted == true
        val cwAngle = if (animating) phase * 360f else 0f
        val outerAngle = if (animating) phase * 240f else 0f
        val ccwAngle = if (animating) -phase * 300f else 0f
        val bobY = if (animating) (sin(phase * 2.0 * PI) * bobAmplitude).toFloat() else 0f

        // 1) Luminous scanning radar arc (CW)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(cwAngle)
        canvas.drawArc(radarRect, -32f, 46f, true, radarFillPaint)
        canvas.drawLine(0f, 0f, radarLeadingX, radarLeadingY, radarEdgePaint)
        canvas.restore()

        // 2) Outer dashed telemetry ring + 12 perimeter ticks (CW)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(outerAngle)
        canvas.drawCircle(0f, 0f, baseR * 1.14f, outerRingPaint)
        for (i in 0 until 12) {
            canvas.drawLine(
                tickStartsX[i],
                tickStartsY[i],
                tickEndsX[i],
                tickEndsY[i],
                if (i % 3 == 0) majorTickPaint else minorTickPaint
            )
        }
        canvas.restore()

        // 3) Inner segmented lock arcs + orbiting defense satellites (CCW)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(ccwAngle)
        for (s in 0 until 3) {
            canvas.drawArc(innerArcRect, s * 120f, 58f, false, innerArcPaint)
        }
        for (n in 0 until 3) {
            canvas.drawCircle(satX[n], satY[n], dotR * 2.05f, satHaloPaint)
            canvas.drawCircle(satX[n], satY[n], dotR, satCorePaint)
        }
        canvas.restore()

        // 4) Ambient floating Shield + Phone + Padlock emblem
        canvas.save()
        canvas.translate(cx, cy + bobY)
        canvas.drawPath(shieldPath, shieldFillPaint)
        canvas.drawPath(shieldPath, shieldStrokePaint)
        canvas.drawRoundRect(phoneRect, phoneCornerR, phoneCornerR, phoneFillPaint)
        canvas.drawRoundRect(phoneRect, phoneCornerR, phoneCornerR, phoneStrokePaint)
        canvas.drawArc(shackleRect, 180f, 180f, false, lockShacklePaint)
        canvas.drawRoundRect(lockBodyRect, lockCornerR, lockCornerR, lockBodyPaint)
        canvas.drawCircle(0f, (lockBodyRect.top + lockBodyRect.bottom) * 0.5f, dotR * 0.65f, keyholePaint)
        canvas.restore()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshAnimationState()
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        refreshAnimationState()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        refreshAnimationState()
    }

    fun refreshAnimationState() {
        val canAnimate = isAttachedToWindow &&
            windowVisibility == VISIBLE &&
            isShown &&
            !context.isReducedMotionEnabled() &&
            !PowerModeManager.isLowPower(context)

        if (canAnimate) {
            startAnimator()
        } else {
            stopAnimator()
            if (phase != 0f) {
                phase = 0f
            }
            invalidate()
        }
    }

    private fun startAnimator() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 8000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                phase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }
}
