package com.kiosk.launcher.ui

import android.app.Activity
import android.content.DialogInterface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.MindfulPausePolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository

/**
 * Presents an optional 5s, 10s, or 15s mindful pause before launching habit-forming allowed apps,
 * reminding the user of their recovery intention and preventing unconscious reflex usage.
 */
object MindfulLaunchPauseDialog {

    fun prompt(
        activity: Activity,
        entry: AppEntry,
        pauseSeconds: Int,
        onProceed: () -> Unit
    ) {
        val clampedSecs = MindfulPausePolicy.clamp(pauseSeconds)
        if (clampedSecs <= 0) {
            onProceed()
            return
        }

        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_mindful_launch_pause, null)
        val iconView = view.findViewById<ImageView>(R.id.mindfulAppIcon)
        val labelView = view.findViewById<TextView>(R.id.mindfulAppLabel)
        val whyTextView = view.findViewById<TextView>(R.id.mindfulWhyText)
        val countdownView = view.findViewById<TextView>(R.id.mindfulCountdownText)
        val progressBar = view.findViewById<LinearProgressIndicator>(R.id.mindfulCountdownProgress)

        val prefs = KioskPreferences(activity)
        iconView.setImageDrawable(AppIconRenderer.renderAppIcon(activity, prefs, entry, activity.dp(44)))
        labelView.text = entry.label
        countdownView.applyMonoTypography(bold = true)

        val repo = SelfImprovementRepository(activity)
        val customWhy = repo.whyIStarted.trim()
        whyTextView.text = if (customWhy.isNotEmpty()) {
            customWhy
        } else {
            activity.getString(R.string.mindful_pause_why_default)
        }

        val startTimeMs = SystemClock.uptimeMillis()
        val totalMs = clampedSecs * 1000L
        val handler = Handler(Looper.getMainLooper())
        var timerRunnable: Runnable? = null
        var completed = false

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.mindful_pause_dialog_title))
            .setView(view)
            .setNegativeButton(R.string.cancel) { d, _ ->
                view.hapticReject()
                d.dismiss()
            }
            .setPositiveButton(activity.getString(R.string.mindful_pause_wait_fmt, clampedSecs), null)
            .setCancelable(true)
            .create()

        dialog.setOnDismissListener {
            timerRunnable?.let { handler.removeCallbacks(it) }
        }

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
            val positiveButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            positiveButton.isEnabled = false

            fun updateUi(elapsedMs: Long) {
                val remainingSecs = MindfulPausePolicy.remainingSeconds(elapsedMs, clampedSecs)
                val progress = MindfulPausePolicy.progressPercent(elapsedMs, clampedSecs)
                progressBar.progress = progress

                if (remainingSecs > 0) {
                    countdownView.text = "${remainingSecs}s"
                    positiveButton.text = activity.getString(R.string.mindful_pause_wait_fmt, remainingSecs)
                    positiveButton.isEnabled = false
                } else {
                    completed = true
                    countdownView.text = activity.getString(R.string.mindful_pause_ready)
                    countdownView.hapticLightTap()
                    positiveButton.text = activity.getString(R.string.mindful_pause_open_now)
                    positiveButton.isEnabled = true
                }
            }

            updateUi(0L)

            positiveButton.setOnClickListener {
                if (completed) {
                    view.hapticConfirm()
                    dialog.dismiss()
                    onProceed()
                }
            }

            timerRunnable = object : Runnable {
                override fun run() {
                    if (dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                        val elapsed = SystemClock.uptimeMillis() - startTimeMs
                        view.hapticTick()
                        updateUi(elapsed)
                        if (elapsed < totalMs) {
                            handler.postDelayed(this, 1000L)
                        }
                    }
                }
            }
            handler.postDelayed(timerRunnable!!, 1000L)
        }

        dialog.show()
    }
}
