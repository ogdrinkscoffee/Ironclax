package com.kiosk.launcher.ui

import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import com.kiosk.launcher.R

/**
 * Smooth numerical count-up animator for recovery streak days and focus time statistics.
 * Uses a 1000ms deceleration curve for calming, positive momentum.
 */
object NumberAnimators {
    const val DEFAULT_DURATION_MS = 1000L
    private val DECELERATE = DecelerateInterpolator(1.6f)

    /**
     * Smoothly counts up from [fromValue] to [targetValue] over [durationMs]
     * using a deceleration curve. Cancels and replaces any ongoing animator on this view.
     */
    fun animateCountUp(
        textView: TextView,
        targetValue: Int,
        durationMs: Long = DEFAULT_DURATION_MS,
        fromValue: Int = 0,
        formatter: (Int) -> String = { it.toString() }
    ) {
        // Cancel any active animation attached to this view
        (textView.getTag(R.id.tag_count_up_animator) as? ValueAnimator)?.cancel()
        textView.setTag(R.id.tag_count_up_animator, null)

        if (targetValue <= 0 && fromValue <= 0) {
            textView.text = formatter(0)
            return
        }

        val start = fromValue.coerceAtLeast(0)
        if (start == targetValue) {
            textView.text = formatter(targetValue)
            return
        }

        val animator = ValueAnimator.ofInt(start, targetValue).apply {
            duration = durationMs
            interpolator = DECELERATE
            addUpdateListener { anim ->
                val current = anim.animatedValue as? Int ?: targetValue
                textView.text = formatter(current)
            }
        }
        textView.setTag(R.id.tag_count_up_animator, animator)
        animator.start()
    }
}

/**
 * Extension helper to animate count-up directly on any TextView.
 */
fun TextView.animateCountUp(
    targetValue: Int,
    durationMs: Long = NumberAnimators.DEFAULT_DURATION_MS,
    fromValue: Int = 0,
    formatter: (Int) -> String = { it.toString() }
) {
    NumberAnimators.animateCountUp(this, targetValue, durationMs, fromValue, formatter)
}
