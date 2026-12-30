package com.kiosk.launcher.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Activity
import android.os.CountDownTimer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.GuardSuitePolicy
import com.kiosk.launcher.data.AppEntry

/**
 * Mindful friction prompt shown before launching selected distracting apps.
 * Supports: timed wait, breathing circle pause, typed intention reason,
 * quick math challenge, and exact mindfulness phrase verification.
 */
object MindfulInterventionDialog {

    fun prompt(
        activity: Activity,
        entry: AppEntry,
        config: GuardSuitePolicy.InterventionConfig,
        onProceed: () -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * density).toInt(), pad, (8 * density).toInt())
        }

        val subtitle = TextView(activity).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
        }
        container.addView(subtitle)

        var breathView: View? = null
        var breathAnim: ObjectAnimator? = null
        var input: EditText? = null
        var mathAnswer: String? = null
        var phraseTarget: String? = null
        var timer: CountDownTimer? = null

        val seconds = config.seconds.coerceIn(3, 60)

        when (config.style) {
            GuardSuitePolicy.INTERVENTION_BREATHING -> {
                subtitle.text = activity.getString(R.string.guard_iv_breath_desc_fmt, entry.label, seconds)
                breathView = View(activity).apply {
                    background = ContextCompat.getDrawable(activity, R.drawable.bg_tonal_card)
                    val size = (72 * density).toInt()
                    layoutParams = LinearLayout.LayoutParams(size, size).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        topMargin = (18 * density).toInt()
                        bottomMargin = (8 * density).toInt()
                    }
                }
                container.addView(breathView)
                breathAnim = ObjectAnimator.ofPropertyValuesHolder(
                    breathView,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.72f, 1.15f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.72f, 1.15f)
                ).apply {
                    duration = 3200L
                    repeatCount = ObjectAnimator.INFINITE
                    repeatMode = ObjectAnimator.REVERSE
                    start()
                }
            }
            GuardSuitePolicy.INTERVENTION_REASON -> {
                subtitle.text = activity.getString(R.string.guard_iv_reason_desc_fmt, entry.label, config.minReasonChars)
                input = EditText(activity).apply {
                    hint = activity.getString(R.string.guard_iv_reason_hint)
                    setSingleLine(false)
                    minLines = 2
                }
                container.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (12 * density).toInt()
                })
            }
            GuardSuitePolicy.INTERVENTION_MATH -> {
                val ch = GuardSuitePolicy.generateMathChallenge(System.currentTimeMillis() xor entry.packageName.hashCode().toLong())
                mathAnswer = ch.answer
                subtitle.text = activity.getString(R.string.guard_iv_math_desc_fmt, entry.label, ch.prompt)
                input = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                    hint = activity.getString(R.string.guard_iv_math_hint)
                }
                container.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (12 * density).toInt()
                })
            }
            GuardSuitePolicy.INTERVENTION_PHRASE -> {
                val idx = kotlin.math.abs((System.currentTimeMillis() / 1000L).toInt()) % GuardSuitePolicy.CHALLENGE_PHRASES.size
                phraseTarget = GuardSuitePolicy.CHALLENGE_PHRASES[idx]
                subtitle.text = activity.getString(R.string.guard_iv_phrase_desc_fmt, entry.label, phraseTarget)
                input = EditText(activity).apply {
                    hint = activity.getString(R.string.guard_iv_phrase_hint)
                }
                container.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (12 * density).toInt()
                })
            }
            else -> {
                subtitle.text = activity.getString(R.string.guard_iv_timed_desc_fmt, entry.label, seconds)
            }
        }

        val errorText = TextView(activity).apply {
            textSize = 12f
            setTextColor(ContextCompat.getColor(activity, R.color.accent))
            visibility = View.GONE
            setPadding(0, (8 * density).toInt(), 0, 0)
        }
        container.addView(errorText)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.guard_iv_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.guard_iv_open_btn, null)
            .create()

        dialog.setOnDismissListener {
            timer?.cancel()
            breathAnim?.cancel()
        }

        dialog.show()

        val posBtn = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        val isCountdown = config.style == GuardSuitePolicy.INTERVENTION_TIMED ||
            config.style == GuardSuitePolicy.INTERVENTION_BREATHING

        if (isCountdown) {
            posBtn.isEnabled = false
            posBtn.text = activity.getString(R.string.guard_iv_wait_fmt, seconds)
            timer = object : CountDownTimer(seconds * 1000L, 1000L) {
                override fun onTick(millisUntilFinished: Long) {
                    val left = ((millisUntilFinished + 999L) / 1000L).toInt().coerceAtLeast(1)
                    posBtn.text = activity.getString(R.string.guard_iv_wait_fmt, left)
                }

                override fun onFinish() {
                    posBtn.isEnabled = true
                    posBtn.text = activity.getString(R.string.guard_iv_open_btn)
                }
            }.start()
        }

        posBtn.setOnClickListener {
            when (config.style) {
                GuardSuitePolicy.INTERVENTION_REASON -> {
                    val txt = input?.text?.toString()?.trim().orEmpty()
                    if (txt.length < config.minReasonChars) {
                        errorText.visibility = View.VISIBLE
                        errorText.text = activity.getString(R.string.guard_iv_reason_err_fmt, config.minReasonChars)
                        return@setOnClickListener
                    }
                }
                GuardSuitePolicy.INTERVENTION_MATH -> {
                    if (input?.text?.toString()?.trim() != mathAnswer) {
                        errorText.visibility = View.VISIBLE
                        errorText.text = activity.getString(R.string.guard_iv_math_err)
                        return@setOnClickListener
                    }
                }
                GuardSuitePolicy.INTERVENTION_PHRASE -> {
                    if (!input?.text?.toString()?.trim().equals(phraseTarget, ignoreCase = true)) {
                        errorText.visibility = View.VISIBLE
                        errorText.text = activity.getString(R.string.guard_iv_phrase_err)
                        return@setOnClickListener
                    }
                }
            }
            dialog.dismiss()
            onProceed()
        }
    }
}
