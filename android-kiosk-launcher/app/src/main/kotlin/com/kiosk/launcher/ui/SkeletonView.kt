package com.kiosk.launcher.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.PowerModeManager

/**
 * Lightweight theme-aware skeleton placeholder that pulses gently only when visible
 * and stops animating in Low Battery Mode or when the view detaches.
 */
class SkeletonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var pulseAnimator: ObjectAnimator? = null

    init {
        setBackgroundResource(R.drawable.bg_skeleton_bone)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) syncAnimation() else stopAnimation()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow) syncAnimation() else stopAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    private fun syncAnimation() {
        if (visibility != VISIBLE || PowerModeManager.isLowPower(context) || context.isReducedMotionEnabled()) {
            stopAnimation()
            alpha = 0.72f
            return
        }
        if (pulseAnimator?.isRunning == true) return
        pulseAnimator = ObjectAnimator.ofFloat(this, ALPHA, 0.45f, 0.9f).apply {
            duration = 900L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun stopAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
    }

    companion object {
        fun buildTextLines(context: Context, lineCount: Int = 3): LinearLayout {
            val density = context.resources.displayMetrics.density
            val dp = { value: Int -> (value * density).toInt() }
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                for (i in 0 until lineCount) {
                    val widthWeight = if (i == lineCount - 1) 0.65f else 1f
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        weightSum = 1f
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (i > 0) topMargin = dp(8)
                        }
                    }
                    val bone = SkeletonView(context).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(12), widthWeight)
                    }
                    row.addView(bone)
                    if (widthWeight < 1f) {
                        row.addView(
                            View(context).apply {
                                layoutParams = LinearLayout.LayoutParams(0, dp(12), 1f - widthWeight)
                            }
                        )
                    }
                    addView(row)
                }
            }
        }
    }
}
