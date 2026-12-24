package com.kiosk.launcher.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.CountDownTimer
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository

/**
 * 60-second mindful urge-reset intervention displayed when AccessibilityGuard intercepts
 * a blocked keyword, unsupported distraction feed, or short-form video feed.
 */
class UrgeResetOverlayActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var growthRepo: SelfImprovementRepository

    private lateinit var reasonText: TextView
    private lateinit var countdownText: TextView
    private lateinit var breathingCue: TextView
    private lateinit var timerProgress: CircularProgressIndicator
    private lateinit var breathingHalo: View
    private lateinit var streakSummary: TextView
    private lateinit var whyStartedText: TextView
    private lateinit var victoryButton: MaterialButton
    private lateinit var returnHomeButton: MaterialButton

    private var timer: CountDownTimer? = null
    private var haloAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_urge_reset_overlay)

        prefs = KioskPreferences(this)
        growthRepo = SelfImprovementRepository(this)

        val root = findViewById<View>(R.id.urgeRoot)
        val content = findViewById<View>(R.id.urgeContent)
        applyResponsiveMaxWidth(content, R.dimen.launcher_max_content_width)

        val theme = LockScreenConfig.LockTheme.fromId(prefs.lockTheme)
        val accent = LockScreenConfig.LockAccent.fromId(prefs.lockAccent)
        val accentColor = accent.colorArgb
        val onAccentColor = LockScreenConfig.contrastingInkFor(accentColor)

        window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.statusBarColor = Color.TRANSPARENT
            win.navigationBarColor = Color.TRANSPARENT
            WindowInsetsControllerCompat(win, win.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
        val baseStart = content.paddingStart
        val baseTop = content.paddingTop
        val baseEnd = content.paddingEnd
        val baseBottom = content.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPaddingRelative(
                baseStart + bars.left,
                baseTop + bars.top,
                baseEnd + bars.right,
                baseBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)

        val amoledLayer = prefs.amoledEnabled && AppearanceController.isEffectiveDark(this, prefs)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (amoledLayer) {
                intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF050505.toInt())
            } else {
                intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
            }
        )

        val eyebrow = findViewById<TextView>(R.id.urgeResetEyebrow)
        reasonText = findViewById(R.id.urgeResetReason)
        countdownText = findViewById(R.id.urgeCountdownText)
        breathingCue = findViewById(R.id.urgeBreathingCue)
        timerProgress = findViewById(R.id.urgeTimerProgress)
        breathingHalo = findViewById(R.id.urgeBreathingHalo)
        streakSummary = findViewById(R.id.urgeStreakSummary)
        whyStartedText = findViewById(R.id.urgeWhyStartedText)
        victoryButton = findViewById(R.id.urgeVictoryButton)
        returnHomeButton = findViewById(R.id.urgeReturnHomeButton)

        eyebrow.setTextColor(accentColor)
        breathingCue.setTextColor(accentColor)
        streakSummary.setTextColor(accentColor)
        timerProgress.setIndicatorColor(accentColor)
        victoryButton.backgroundTintList = ColorStateList.valueOf(accentColor)
        victoryButton.setTextColor(onAccentColor)
        returnHomeButton.backgroundTintList = ColorStateList.valueOf(0x1EFFFFFF)
        returnHomeButton.setTextColor(Color.WHITE)
        returnHomeButton.strokeWidth = dp(1)
        returnHomeButton.strokeColor = ColorStateList.valueOf(0x40FFFFFF)

        val triggerReason = intent.getStringExtra(EXTRA_REASON)?.takeIf { it.isNotBlank() }
            ?: getString(R.string.urge_reset_default_reason)
        reasonText.text = getString(R.string.urge_reset_reason_fmt, triggerReason)

        val streakDays = prefs.streak.coerceAtLeast(0)
        val victories = growthRepo.urgeVictories.coerceAtLeast(0)
        streakSummary.text = getString(R.string.urge_reset_streak_fmt, streakDays, victories)

        val why = growthRepo.whyIStarted.trim()
        whyStartedText.text = why.ifEmpty { getString(R.string.mindful_pause_why_default) }

        breathingHalo.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                AppThemePalette.withAlpha(accentColor, 0x66),
                AppThemePalette.withAlpha(accentColor, 0x00)
            )
        ).apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(84).toFloat()
        }

        victoryButton.setOnClickListener {
            it.hapticConfirm()
            growthRepo.logUrgeVictory()
            prefs.appendAuditEvent("urge_victory", "Chose recovery after $triggerReason")
            Toast.makeText(
                this,
                getString(R.string.urge_reset_victory_toast_fmt, growthRepo.urgeVictories),
                Toast.LENGTH_SHORT
            ).show()
            navigateHome()
        }

        returnHomeButton.setOnClickListener {
            navigateHome()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                navigateHome()
            }
        })

        AppearanceController.applyButtonStyle(content, prefs.buttonStyle)
        startBreathingAnimation()
        startSixtySecondTimer()
        val entranceViews = listOfNotNull<View>(
            findViewById(R.id.urgeResetEyebrow),
            findViewById(R.id.urgeResetTitle),
            reasonText,
            timerProgress,
            streakSummary,
            whyStartedText,
            victoryButton,
            returnHomeButton
        )
        reasonText.post { animateEntrance3D(entranceViews, baseDelayMs = 36L) }
    }

    private fun startBreathingAnimation() {
        if (isReducedMotionEnabled() || com.kiosk.launcher.admin.PowerModeManager.isLowPower(this)) {
            breathingHalo.alpha = 0.2f
            return
        }
        haloAnimator = ObjectAnimator.ofPropertyValuesHolder(
            breathingHalo,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.88f, 1.06f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.88f, 1.06f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.14f, 0.34f)
        ).apply {
            duration = 4000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun startSixtySecondTimer() {
        timer?.cancel()
        timerProgress.max = COUNTDOWN_SECONDS
        timerProgress.progress = COUNTDOWN_SECONDS
        countdownText.text = getString(R.string.urge_reset_seconds_fmt, COUNTDOWN_SECONDS)

        timer = object : CountDownTimer(COUNTDOWN_SECONDS * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = ((millisUntilFinished + 999L) / 1000L).toInt().coerceIn(0, COUNTDOWN_SECONDS)
                countdownText.text = getString(R.string.urge_reset_seconds_fmt, secs)
                timerProgress.progress = secs
                val phase = (COUNTDOWN_SECONDS - secs) % 14
                breathingCue.setText(
                    when {
                        phase < 4 -> R.string.urge_reset_breathe_in
                        phase < 8 -> R.string.urge_reset_breathe_hold
                        else -> R.string.urge_reset_breathe_out
                    }
                )
            }

            override fun onFinish() {
                countdownText.text = getString(R.string.urge_reset_seconds_fmt, 0)
                timerProgress.progress = 0
                breathingCue.setText(R.string.urge_reset_breathe_complete)
            }
        }.start()
    }

    private fun navigateHome() {
        val homeIntent = Intent(this, KioskLauncherActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(homeIntent)
        finish()
    }

    override fun onDestroy() {
        timer?.cancel()
        haloAnimator?.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_REASON = "urge_trigger_reason"
        private const val COUNTDOWN_SECONDS = 60

        fun launch(context: Context, reason: String) {
            val intent = Intent(context, UrgeResetOverlayActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_REASON, reason)
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
