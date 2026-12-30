package com.kiosk.launcher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.util.Log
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
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.GuardSuitePolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.AppTimerEnforcer
import com.kiosk.launcher.usage.GuardSuiteEnforcer

/**
 * Configurable Block Popup Screen supporting full-screen calm overlay and floating popup card mode.
 * Displays custom message, personal why-statement, reason/reset/daily block count, breathing countdown,
 * Focus/Notes/Goals redirect button, and optional emergency peek pass or earned-time redemption.
 */
class BlockPopupActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private var breathingTimer: CountDownTimer? = null
    private var homeLocked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        AppearanceController.applyTheme(prefs.themeMode)
        setContentView(R.layout.activity_block_popup)
        AppearanceController.applyGlobalTheme(this, prefs)

        val root = findViewById<View>(R.id.blockPopupRoot)
        val content = findViewById<View>(R.id.blockPopupContent)
        val card = findViewById<View>(R.id.blockPopupCard)
        applyResponsiveMaxWidth(card, R.dimen.launcher_max_content_width)

        val isDark = AppearanceController.isEffectiveDark(this, prefs)
        window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            WindowInsetsControllerCompat(win, win.decorView).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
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

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!homeLocked) navigateHome()
            }
        })

        renderFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderFromIntent(intent)
    }

    override fun onDestroy() {
        breathingTimer?.cancel()
        breathingTimer = null
        super.onDestroy()
    }

    private fun renderFromIntent(intent: Intent) {
        breathingTimer?.cancel()
        val cfg = prefs.blockScreenPolicy()
        val shield = prefs.shieldSuitePolicy()
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val reason = intent.getStringExtra(EXTRA_REASON).orEmpty()
        val resetLabel = intent.getStringExtra(EXTRA_RESET_LABEL).orEmpty()
        val popupCard = intent.getBooleanExtra(EXTRA_POPUP_CARD, cfg.mode == GuardSuitePolicy.MODE_POPUP_CARD)
        val showPeek = intent.getBooleanExtra(EXTRA_SHOW_PEEK, false)
        val showEarn = intent.getBooleanExtra(EXTRA_SHOW_EARN, false)

        val root = findViewById<View>(R.id.blockPopupRoot)
        if (popupCard) {
            root.setBackgroundColor(Color.argb(170, 8, 12, 20))
        }

        val appNameView = findViewById<TextView>(R.id.blockPopupAppName)
        val messageView = findViewById<TextView>(R.id.blockPopupMessage)
        val whyView = findViewById<TextView>(R.id.blockPopupWhy)
        val metaBox = findViewById<View>(R.id.blockPopupMetaBox)
        val reasonView = findViewById<TextView>(R.id.blockPopupReason)
        val resetView = findViewById<TextView>(R.id.blockPopupReset)
        val countView = findViewById<TextView>(R.id.blockPopupDailyCount)
        val countdownView = findViewById<TextView>(R.id.blockPopupCountdown)
        val redirectBtn = findViewById<MaterialButton>(R.id.blockPopupRedirectButton)
        val peekBtn = findViewById<MaterialButton>(R.id.blockPopupPeekButton)
        val earnBtn = findViewById<MaterialButton>(R.id.blockPopupEarnButton)
        val homeBtn = findViewById<MaterialButton>(R.id.blockPopupHomeButton)

        val appLabel = if (pkg.isNotBlank()) AppTimerEnforcer.resolveAppLabel(this, pkg) else getString(R.string.app_name)
        appNameView.text = appLabel
        messageView.text = cfg.customMessage.ifBlank { getString(R.string.block_popup_default_msg) }

        if (cfg.showWhyStatement && cfg.whyStatement.isNotBlank()) {
            whyView.visibility = View.VISIBLE
            whyView.text = getString(R.string.block_popup_why_fmt, cfg.whyStatement)
        } else {
            whyView.visibility = View.GONE
        }

        val showMeta = cfg.showReasonAndReset || cfg.showDailyBlockCount
        metaBox.visibility = if (showMeta) View.VISIBLE else View.GONE
        reasonView.visibility = if (cfg.showReasonAndReset && reason.isNotBlank()) View.VISIBLE else View.GONE
        reasonView.text = reason
        resetView.visibility = if (cfg.showReasonAndReset && resetLabel.isNotBlank()) View.VISIBLE else View.GONE
        resetView.text = getString(R.string.block_popup_reset_fmt, resetLabel)
        countView.visibility = if (cfg.showDailyBlockCount) View.VISIBLE else View.GONE
        countView.text = getString(R.string.block_popup_daily_count_fmt, prefs.todayBlockedEvents())

        when (cfg.redirectTarget) {
            GuardSuitePolicy.REDIRECT_FOCUS -> {
                redirectBtn.visibility = View.VISIBLE
                redirectBtn.setText(R.string.block_popup_redirect_focus)
                redirectBtn.setOnClickListener {
                    startSafe(Intent(this, FocusSessionActivity::class.java))
                    finish()
                }
            }
            GuardSuitePolicy.REDIRECT_NOTES,
            GuardSuitePolicy.REDIRECT_GOALS -> {
                redirectBtn.visibility = View.VISIBLE
                redirectBtn.setText(
                    if (cfg.redirectTarget == GuardSuitePolicy.REDIRECT_NOTES) R.string.block_popup_redirect_notes
                    else R.string.block_popup_redirect_goals
                )
                redirectBtn.setOnClickListener {
                    startSafe(Intent(this, SelfImprovementActivity::class.java))
                    finish()
                }
            }
            else -> redirectBtn.visibility = View.GONE
        }

        val runtime = GuardSuiteEnforcer.rolloverRuntime(prefs)
        if (showPeek && pkg.isNotBlank() && shield.peekPassEnabled && runtime.peekPassesUsedToday < shield.peekPassPerDay) {
            peekBtn.visibility = View.VISIBLE
            peekBtn.text = getString(R.string.block_popup_peek_btn_fmt, shield.peekPassMinutes)
            peekBtn.setOnClickListener {
                if (GuardSuiteEnforcer.redeemPeekPass(this, pkg)) {
                    Toast.makeText(this, getString(R.string.guard_peek_granted_fmt, shield.peekPassMinutes), Toast.LENGTH_SHORT).show()
                    launchPkgAndFinish(pkg)
                }
            }
        } else {
            peekBtn.visibility = View.GONE
        }

        if (showEarn && pkg.isNotBlank() && shield.earnTimeEnabled && runtime.earnedMinutesBalance >= 5) {
            earnBtn.visibility = View.VISIBLE
            earnBtn.text = getString(R.string.block_popup_earn_btn_fmt, runtime.earnedMinutesBalance)
            earnBtn.setOnClickListener {
                if (GuardSuiteEnforcer.redeemEarnedMinutes(this, pkg, 5)) {
                    Toast.makeText(this, R.string.guard_earned_spent_toast, Toast.LENGTH_SHORT).show()
                    launchPkgAndFinish(pkg)
                }
            }
        } else {
            earnBtn.visibility = View.GONE
        }

        val breathSecs = cfg.breathingSeconds.coerceIn(0, 60)
        if (breathSecs > 0) {
            homeLocked = true
            homeBtn.isEnabled = false
            countdownView.visibility = View.VISIBLE
            countdownView.text = getString(R.string.block_popup_breath_fmt, breathSecs)
            breathingTimer = object : CountDownTimer(breathSecs * 1000L, 1000L) {
                override fun onTick(millisUntilFinished: Long) {
                    val left = ((millisUntilFinished + 999L) / 1000L).toInt().coerceAtLeast(1)
                    countdownView.text = getString(R.string.block_popup_breath_fmt, left)
                }

                override fun onFinish() {
                    homeLocked = false
                    homeBtn.isEnabled = true
                    countdownView.visibility = View.GONE
                }
            }.start()
        } else {
            homeLocked = false
            homeBtn.isEnabled = true
            countdownView.visibility = View.GONE
        }

        homeBtn.setOnClickListener { navigateHome() }
    }

    private fun startSafe(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (err: Exception) {
            Log.w(TAG, "Failed launching redirect target: ${err.message}")
        }
    }

    private fun launchPkgAndFinish(pkg: String) {
        try {
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
            }
        } catch (err: Exception) {
            Log.w(TAG, "Failed resuming package $pkg after pass: ${err.message}")
        }
        finish()
    }

    private fun navigateHome() {
        startSafe(Intent(this, KioskLauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    companion object {
        private const val TAG = "BlockPopupActivity"
        private const val EXTRA_PACKAGE = "bp_pkg"
        private const val EXTRA_REASON = "bp_reason"
        private const val EXTRA_RESET_LABEL = "bp_reset"
        private const val EXTRA_POPUP_CARD = "bp_popup_card"
        private const val EXTRA_SHOW_PEEK = "bp_show_peek"
        private const val EXTRA_SHOW_EARN = "bp_show_earn"

        fun launch(
            context: Context,
            packageName: String,
            reason: String,
            resetLabel: String = "",
            popupCardMode: Boolean = false,
            showPeekOption: Boolean = false,
            showEarnedOption: Boolean = false
        ) {
            val intent = Intent(context, BlockPopupActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_REASON, reason)
                putExtra(EXTRA_RESET_LABEL, resetLabel)
                putExtra(EXTRA_POPUP_CARD, popupCardMode)
                putExtra(EXTRA_SHOW_PEEK, showPeekOption)
                putExtra(EXTRA_SHOW_EARN, showEarnedOption)
            }
            try {
                context.startActivity(intent)
            } catch (err: Exception) {
                Log.w(TAG, "Failed launching BlockPopupActivity: ${err.message}")
            }
        }
    }
}
