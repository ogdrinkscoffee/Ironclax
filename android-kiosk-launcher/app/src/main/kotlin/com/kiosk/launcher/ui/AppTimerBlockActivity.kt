package com.kiosk.launcher.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.button.MaterialButton
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.AppTimerEnforcer

/**
 * Calm blocking screen displayed when an allowed app hits its daily limit, shared group budget,
 * session break cooldown, or fails closed due to revoked Usage Access, disabled Accessibility,
 * or detected clock tampering.
 */
class AppTimerBlockActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        AppearanceController.applyTheme(prefs.themeMode)
        setContentView(R.layout.activity_app_timer_block)
        AppearanceController.applyGlobalTheme(this, prefs)

        val root = findViewById<View>(R.id.timerBlockRoot)
        val content = findViewById<View>(R.id.timerBlockContent)
        applyResponsiveMaxWidth(content, R.dimen.launcher_max_content_width)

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
                navigateHome()
            }
        })

        renderFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderFromIntent(intent)
    }

    private fun renderFromIntent(intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val reason = intent.getStringExtra(EXTRA_REASON).orEmpty()
        val usedSec = intent.getIntExtra(EXTRA_USED_SECONDS, 0)
        val limitSec = intent.getIntExtra(EXTRA_LIMIT_SECONDS, 0)
        val breakRemSec = intent.getIntExtra(EXTRA_BREAK_SECONDS, 0)
        val resetAtMs = intent.getLongExtra(EXTRA_RESET_AT_MS, System.currentTimeMillis())
        val groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()

        val titleView = findViewById<TextView>(R.id.timerBlockTitle)
        val appNameView = findViewById<TextView>(R.id.timerBlockAppName)
        val reasonView = findViewById<TextView>(R.id.timerBlockReason)
        val usageView = findViewById<TextView>(R.id.timerBlockUsage)
        val resetView = findViewById<TextView>(R.id.timerBlockReset)
        val fixButton = findViewById<MaterialButton>(R.id.timerBlockFixButton)
        val homeButton = findViewById<MaterialButton>(R.id.timerBlockHomeButton)

        val label = if (pkg.isNotBlank()) AppTimerEnforcer.resolveAppLabel(this, pkg) else getString(R.string.app_name)
        appNameView.text = label

        val resetTimeText = AppTimerEnforcer.formatResetTimeLabel(resetAtMs)
        fixButton.visibility = View.GONE

        when (reason) {
            AppTimerPolicy.REASON_DAILY_LIMIT -> {
                titleView.setText(R.string.app_timer_block_title_daily)
                reasonView.setText(R.string.app_timer_block_desc_daily)
                usageView.text = getString(
                    R.string.app_timer_usage_fmt,
                    AppTimerPolicy.formatRemainingCompact(usedSec),
                    AppTimerPolicy.formatRemainingCompact(limitSec)
                )
                resetView.text = getString(R.string.app_timer_resets_at_fmt, resetTimeText)
            }
            AppTimerPolicy.REASON_GROUP_LIMIT -> {
                titleView.setText(R.string.app_timer_block_title_group)
                reasonView.text = getString(R.string.app_timer_block_desc_group_fmt, groupName.ifBlank { getString(R.string.app_timer_default_group_name) })
                usageView.text = getString(
                    R.string.app_timer_usage_fmt,
                    AppTimerPolicy.formatRemainingCompact(usedSec),
                    AppTimerPolicy.formatRemainingCompact(limitSec)
                )
                resetView.text = getString(R.string.app_timer_resets_at_fmt, resetTimeText)
            }
            AppTimerPolicy.REASON_SESSION_BREAK, AppTimerPolicy.REASON_GROUP_BREAK -> {
                titleView.setText(R.string.app_timer_block_title_break)
                reasonView.text = if (reason == AppTimerPolicy.REASON_GROUP_BREAK && groupName.isNotBlank()) {
                    getString(R.string.app_timer_block_desc_group_break_fmt, groupName)
                } else {
                    getString(R.string.app_timer_block_desc_break)
                }
                usageView.text = getString(
                    R.string.app_timer_break_remaining_fmt,
                    AppTimerPolicy.formatRemainingCompact(breakRemSec)
                )
                resetView.text = getString(R.string.app_timer_resets_at_fmt, resetTimeText)
            }
            AppTimerPolicy.REASON_MISSING_USAGE_STATS -> {
                titleView.setText(R.string.app_timer_block_title_integrity)
                reasonView.setText(R.string.app_timer_block_desc_usage)
                usageView.setText(R.string.app_timer_status_paused_integrity)
                resetView.setText(R.string.app_timer_fix_hint_usage)
                fixButton.visibility = View.VISIBLE
                fixButton.setText(R.string.app_timer_open_usage_settings)
                fixButton.setOnClickListener {
                    runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                }
            }
            AppTimerPolicy.REASON_MISSING_ACCESSIBILITY -> {
                titleView.setText(R.string.app_timer_block_title_integrity)
                reasonView.setText(R.string.app_timer_block_desc_a11y)
                usageView.setText(R.string.app_timer_status_paused_integrity)
                resetView.setText(R.string.app_timer_fix_hint_a11y)
                fixButton.visibility = View.VISIBLE
                fixButton.setText(R.string.app_timer_open_a11y_settings)
                fixButton.setOnClickListener {
                    runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }
            }
            AppTimerPolicy.REASON_CLOCK_TAMPER -> {
                titleView.setText(R.string.app_timer_block_title_tamper)
                reasonView.setText(R.string.app_timer_block_desc_tamper)
                usageView.setText(R.string.app_timer_status_paused_tamper)
                resetView.setText(R.string.app_timer_fix_hint_tamper)
                fixButton.visibility = View.VISIBLE
                fixButton.setText(R.string.app_timer_open_admin)
                fixButton.setOnClickListener {
                    runCatching { startActivity(Intent(this, AdminSettingsActivity::class.java)) }
                }
            }
            else -> {
                titleView.setText(R.string.app_timer_block_title)
                reasonView.setText(R.string.app_timer_block_desc_daily)
                usageView.text = getString(
                    R.string.app_timer_usage_fmt,
                    AppTimerPolicy.formatRemainingCompact(usedSec),
                    AppTimerPolicy.formatRemainingCompact(limitSec)
                )
                resetView.text = getString(R.string.app_timer_resets_at_fmt, resetTimeText)
            }
        }

        homeButton.setOnClickListener { navigateHome() }
    }

    private fun navigateHome() {
        val homeIntent = Intent(this, KioskLauncherActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(homeIntent)
        finish()
    }

    companion object {
        private const val EXTRA_PACKAGE = "timer_pkg"
        private const val EXTRA_REASON = "timer_reason"
        private const val EXTRA_USED_SECONDS = "timer_used_sec"
        private const val EXTRA_LIMIT_SECONDS = "timer_limit_sec"
        private const val EXTRA_BREAK_SECONDS = "timer_break_sec"
        private const val EXTRA_RESET_AT_MS = "timer_reset_ms"
        private const val EXTRA_GROUP_NAME = "timer_group_name"

        fun launch(context: Context, packageName: String, eval: AppTimerPolicy.Evaluation) {
            val isGroup = eval.reason == AppTimerPolicy.REASON_GROUP_LIMIT
            val intent = Intent(context, AppTimerBlockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_REASON, eval.reason)
                putExtra(EXTRA_USED_SECONDS, if (isGroup) eval.groupUsedSeconds else eval.dailyUsedSeconds)
                putExtra(EXTRA_LIMIT_SECONDS, if (isGroup) eval.groupLimitSeconds else eval.dailyLimitSeconds)
                putExtra(EXTRA_BREAK_SECONDS, eval.breakRemainingSeconds)
                putExtra(EXTRA_RESET_AT_MS, eval.resetAtMs)
                putExtra(EXTRA_GROUP_NAME, eval.groupName.orEmpty())
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
