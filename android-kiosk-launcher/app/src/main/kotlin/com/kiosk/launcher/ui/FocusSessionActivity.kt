package com.kiosk.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.ActiveFocusSession
import com.kiosk.launcher.selfimprovement.AmbientSounds
import com.kiosk.launcher.selfimprovement.FocusModes
import com.kiosk.launcher.selfimprovement.FocusPhases
import com.kiosk.launcher.service.FocusTimerService

/**
 * Full-screen tranquil Focus session view displaying the live circular ring,
 * breathing halo, intention/linked task, Focus Lock badge, synthesized ambient sound
 * controls, and Strict Mode 10-second breathing exit protection.
 */
class FocusSessionActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var ring: FocusTimerRingView
    private lateinit var clockText: TextView
    private lateinit var phaseLabel: TextView
    private lateinit var cycleLabel: TextView
    private lateinit var stateHint: TextView
    private lateinit var intentionText: TextView
    private lateinit var lockBadge: View
    private lateinit var strictNote: View
    private lateinit var ambientGroup: ChipGroup
    private lateinit var pauseResumeBtn: MaterialButton

    private val uiHandler = Handler(Looper.getMainLooper())
    private var strictTimer: CountDownTimer? = null
    private var strictDialog: AlertDialog? = null
    private var ignoreAmbientCallback = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            render()
        }
    }

    private val uiTicker = object : Runnable {
        override fun run() {
            render()
            uiHandler.postDelayed(this, 500L)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppScaleContextWrapper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_focus_session)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = findViewById<View>(R.id.focusSessionRoot)
        applyEdgeToEdge(root, root)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        prefs = KioskPreferences(this)
        val palette = AppearanceController.palette(this, prefs)
        ring = findViewById(R.id.fsRing)
        clockText = findViewById(R.id.fsClock)
        phaseLabel = findViewById(R.id.fsPhaseLabel)
        cycleLabel = findViewById(R.id.fsCycleLabel)
        stateHint = findViewById(R.id.fsStateHint)
        intentionText = findViewById(R.id.fsIntention)
        lockBadge = findViewById(R.id.fsLockBadge)
        strictNote = findViewById(R.id.fsStrictNote)
        ambientGroup = findViewById(R.id.fsAmbientGroup)
        pauseResumeBtn = findViewById(R.id.fsPauseResumeBtn)

        ring.setStrokeDp(12)
        ring.setRingColors(
            track = palette.cardStroke,
            active = palette.uiAccent,
            halo = palette.uiAccent
        )
        clockText.applyMonoTypography(bold = false)

        findViewById<View>(R.id.fsMinimizeBtn).setOnClickListener {
            it.hapticLightTap()
            finish()
        }
        pauseResumeBtn.setOnClickListener {
            it.hapticConfirm()
            FocusTimerService.togglePause(this)
        }
        findViewById<View>(R.id.fsCompleteBtn).setOnClickListener {
            it.hapticConfirm()
            confirmComplete()
        }
        findViewById<View>(R.id.fsCancelBtn).setOnClickListener {
            it.hapticTick()
            handleCancelAttempt()
        }

        ambientGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (ignoreAmbientCallback) return@setOnCheckedStateChangeListener
            val sound = when (checkedIds.firstOrNull()) {
                R.id.fsSoundRain -> AmbientSounds.RAIN
                R.id.fsSoundBrown -> AmbientSounds.BROWN
                R.id.fsSoundWhite -> AmbientSounds.WHITE
                else -> AmbientSounds.OFF
            }
            ambientGroup.hapticTick()
            FocusTimerService.setAmbientSound(this, sound)
        }

        findViewById<View>(R.id.fsAmbientScroll)?.let { scroll ->
            var startX = 0f
            var startY = 0f
            scroll.setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = ev.x
                        startY = ev.y
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = abs(ev.x - startX)
                        val dy = abs(ev.y - startY)
                        if (dy > dx * 1.4f && dy > 16f) {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        } else if (dx > 8f) {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val session = ActiveFocusSession.load(prefs)
                if (session != null && session.shouldRequireStrictExit(SystemClock.elapsedRealtime(), System.currentTimeMillis())) {
                    handleCancelAttempt()
                } else {
                    finish()
                }
            }
        })

        render()
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            stateReceiver,
            IntentFilter(FocusTimerService.ACTION_FOCUS_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        uiHandler.post(uiTicker)
    }

    override fun onStop() {
        runCatching { unregisterReceiver(stateReceiver) }
        uiHandler.removeCallbacks(uiTicker)
        super.onStop()
    }

    override fun onDestroy() {
        strictTimer?.cancel()
        strictTimer = null
        strictDialog?.dismiss()
        strictDialog = null
        super.onDestroy()
    }

    private fun render() {
        val session = ActiveFocusSession.load(prefs)
        if (session == null) {
            finish()
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val displayMs = if (session.isFlowtime) {
            session.elapsedMs(nowElapsed, nowWall)
        } else {
            session.remainingMs(nowElapsed, nowWall)
        }

        clockText.text = ActiveFocusSession.formatClock(displayMs)
        ring.setProgress(session.progressFraction(nowElapsed, nowWall))
        ring.setBreathing(session.running)

        phaseLabel.text = when {
            session.phase == FocusPhases.BREAK -> getString(R.string.focus_phase_break)
            session.mode == FocusModes.FLOWTIME -> getString(R.string.focus_mode_flowtime)
            session.mode == FocusModes.POMODORO -> getString(R.string.focus_phase_pomodoro)
            else -> getString(R.string.focus_phase_focus)
        }
        if (session.isPomodoro) {
            cycleLabel.visibility = View.VISIBLE
            cycleLabel.text = getString(R.string.focus_cycle_fmt, session.pomodoroCycle)
        } else {
            cycleLabel.visibility = View.GONE
        }

        stateHint.text = getString(
            when {
                !session.running -> R.string.focus_notif_paused
                session.phase == FocusPhases.BREAK -> R.string.focus_state_rest
                session.isFlowtime -> R.string.focus_state_elapsed
                else -> R.string.focus_state_remaining
            }
        )
        intentionText.text = session.intention.ifBlank { getString(R.string.focus_default_intention) }
        lockBadge.visibility = if (session.lockApps && session.running) View.VISIBLE else View.GONE
        strictNote.visibility = if (session.strictMode) View.VISIBLE else View.GONE

        pauseResumeBtn.text = getString(
            if (session.running) R.string.focus_btn_pause else R.string.focus_btn_resume
        )

        val expectedChipId = when (session.ambientSound) {
            AmbientSounds.RAIN -> R.id.fsSoundRain
            AmbientSounds.BROWN -> R.id.fsSoundBrown
            AmbientSounds.WHITE -> R.id.fsSoundWhite
            else -> R.id.fsSoundOff
        }
        if (ambientGroup.checkedChipId != expectedChipId) {
            ignoreAmbientCallback = true
            ambientGroup.check(expectedChipId)
            ignoreAmbientCallback = false
        }
    }

    private fun confirmComplete() {
        val session = ActiveFocusSession.load(prefs) ?: return
        val elapsed = session.elapsedMs(SystemClock.elapsedRealtime(), System.currentTimeMillis())
        if (elapsed < 30_000L && session.phase == FocusPhases.FOCUS) {
            Toast.makeText(this, R.string.focus_too_short_toast, Toast.LENGTH_SHORT).show()
            FocusTimerService.cancelAndStop(this)
            finish()
            return
        }
        FocusTimerService.completeAndStop(this)
        Toast.makeText(this, R.string.focus_session_logged_toast, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun handleCancelAttempt() {
        val session = ActiveFocusSession.load(prefs) ?: return
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        if (!session.shouldRequireStrictExit(nowElapsed, nowWall)) {
            val d = MaterialAlertDialogBuilder(this)
                .setTitle(R.string.focus_cancel_dialog_title)
                .setMessage(R.string.focus_cancel_dialog_body)
                .setNegativeButton(R.string.focus_keep_going, null)
                .setPositiveButton(R.string.focus_btn_cancel) { _, _ ->
                    FocusTimerService.cancelAndStop(this)
                    finish()
                }
                .create()
            d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
            d.show()
            return
        }

        // Strict Mode: 10-second breathing pause before enabling the exit button.
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.focus_strict_dialog_title)
            .setMessage(getString(R.string.focus_strict_countdown_fmt, 10))
            .setNegativeButton(R.string.focus_keep_going) { _, _ -> strictTimer?.cancel() }
            .setPositiveButton(R.string.focus_btn_cancel) { _, _ ->
                strictTimer?.cancel()
                FocusTimerService.cancelAndStop(this)
                finish()
            }
            .setOnDismissListener {
                strictTimer?.cancel()
                strictDialog = null
            }
            .create()
        strictDialog = dialog
        dialog.setOnShowListener { AppearanceController.applyToDialog(dialog, prefs) }
        dialog.show()

        val exitBtn = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
        exitBtn.isEnabled = false
        strictTimer?.cancel()
        strictTimer = object : CountDownTimer(10_000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secs = ((millisUntilFinished + 999L) / 1000L).toInt().coerceAtLeast(1)
                dialog.setMessage(getString(R.string.focus_strict_countdown_fmt, secs))
            }

            override fun onFinish() {
                dialog.setMessage(getString(R.string.focus_strict_ready_msg))
                exitBtn.isEnabled = true
            }
        }.start()
    }
}
