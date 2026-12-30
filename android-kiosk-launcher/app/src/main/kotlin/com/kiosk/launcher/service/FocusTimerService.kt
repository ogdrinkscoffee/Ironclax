package com.kiosk.launcher.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.ActiveFocusSession
import com.kiosk.launcher.selfimprovement.AmbientNoiseEngine
import com.kiosk.launcher.selfimprovement.AmbientSounds
import com.kiosk.launcher.selfimprovement.FocusModes
import com.kiosk.launcher.selfimprovement.FocusPhases
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.ui.FocusSessionActivity
import com.kiosk.launcher.widget.StreakWidgetProvider

/**
 * Foreground service driving active Focus sessions (Preset countdown, Pomodoro cycles,
 * and Flowtime stopwatch) with an ongoing silent notification, optional kiosk Focus Lock,
 * offline ambient noise synthesis, and automatic session logging.
 */
class FocusTimerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var ambientEngine: AmbientNoiseEngine? = null
    private var foregroundStarted = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            val prefs = KioskPreferences(this@FocusTimerService)
            val session = ActiveFocusSession.load(prefs)
            if (session == null) {
                releaseAmbientAndDetoxIfOwned(prefs)
                stopForegroundAndSelf()
                return
            }

            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()

            if (session.isFinished(nowElapsed, nowWall)) {
                handlePhaseFinished(prefs, session, nowElapsed, nowWall)
                return
            }

            syncAmbient(session)
            updateNotification(session, nowElapsed, nowWall)
            broadcastStateChanged()

            if (session.running) {
                handler.postDelayed(this, TICK_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ambientEngine = AmbientNoiseEngine(this)
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = KioskPreferences(this)
        when (intent?.action) {
            ACTION_START -> {
                val session = ActiveFocusSession.load(prefs)
                if (session == null) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                startForegroundWith(buildOngoingNotification(session, SystemClock.elapsedRealtime(), System.currentTimeMillis()))
                syncDetoxLock(prefs, session, SystemClock.elapsedRealtime(), System.currentTimeMillis())
                syncAmbient(session)
                broadcastStateChanged()
                scheduleTick(session)
                return START_STICKY
            }

            ACTION_TOGGLE_PAUSE -> {
                val current = ActiveFocusSession.load(prefs)
                if (current == null) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                val updated = if (current.running) {
                    current.paused(nowElapsed, nowWall)
                } else {
                    current.resumed(nowElapsed, nowWall)
                }
                ActiveFocusSession.save(prefs, updated)
                startForegroundWith(buildOngoingNotification(updated, nowElapsed, nowWall))
                syncDetoxLock(prefs, updated, nowElapsed, nowWall)
                syncAmbient(updated)
                broadcastStateChanged()
                scheduleTick(updated)
                return START_STICKY
            }

            ACTION_SET_AMBIENT -> {
                val sound = intent.getStringExtra(EXTRA_AMBIENT_SOUND) ?: AmbientSounds.OFF
                val current = ActiveFocusSession.load(prefs) ?: run {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                val updated = current.copy(ambientSound = sound)
                ActiveFocusSession.save(prefs, updated)
                syncAmbient(updated)
                broadcastStateChanged()
                return START_STICKY
            }

            ACTION_COMPLETE -> {
                val current = ActiveFocusSession.load(prefs)
                if (current != null) {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val nowWall = System.currentTimeMillis()
                    if (current.phase == FocusPhases.FOCUS && current.elapsedMs(nowElapsed, nowWall) >= 30_000L) {
                        val minutes = current.completedWholeMinutes(nowElapsed, nowWall)
                        SelfImprovementRepository(this).recordFocusSession(
                            minutes = minutes,
                            mode = current.mode,
                            linkedTaskId = current.linkedTaskId
                        )
                        com.kiosk.launcher.usage.GuardSuiteEnforcer.creditFocusEarnedMinutes(this, minutes)
                        postCompletionNotification(minutes, current.intention)
                    }
                }
                ActiveFocusSession.save(prefs, null)
                releaseAmbientAndDetoxIfOwned(prefs)
                StreakWidgetProvider.refreshAll(this)
                broadcastStateChanged()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            ACTION_CANCEL -> {
                ActiveFocusSession.save(prefs, null)
                releaseAmbientAndDetoxIfOwned(prefs)
                broadcastStateChanged()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            else -> {
                val session = ActiveFocusSession.load(prefs)
                if (session == null) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                startForegroundWith(buildOngoingNotification(session, SystemClock.elapsedRealtime(), System.currentTimeMillis()))
                syncAmbient(session)
                scheduleTick(session)
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        ambientEngine?.stop()
        ambientEngine = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handlePhaseFinished(
        prefs: KioskPreferences,
        session: ActiveFocusSession,
        nowElapsed: Long,
        nowWall: Long
    ) {
        val repo = SelfImprovementRepository(this)
        if (session.phase == FocusPhases.FOCUS) {
            val mins = (session.totalMs / 60_000L).toInt().coerceAtLeast(1)
            repo.recordFocusSession(
                minutes = mins,
                mode = session.mode,
                linkedTaskId = session.linkedTaskId
            )
            com.kiosk.launcher.usage.GuardSuiteEnforcer.creditFocusEarnedMinutes(this, mins)
            StreakWidgetProvider.refreshAll(this)
            if (session.isPomodoro) {
                val next = session.advancePomodoroPhase(nowElapsed, nowWall)
                ActiveFocusSession.save(prefs, next)
                releaseDetoxIfOwned(prefs)
                syncAmbient(next)
                postPhaseNotification(
                    title = getString(R.string.focus_notif_break_title),
                    body = getString(R.string.focus_notif_break_body, next.breakMinutesConfigured)
                )
                updateNotification(next, nowElapsed, nowWall)
                broadcastStateChanged()
                scheduleTick(next)
                return
            }
            postCompletionNotification(mins, session.intention)
            ActiveFocusSession.save(prefs, null)
            releaseAmbientAndDetoxIfOwned(prefs)
            broadcastStateChanged()
            stopForegroundAndSelf()
        } else {
            // Break finished in Pomodoro: start the next focus round.
            val next = session.advancePomodoroPhase(nowElapsed, nowWall)
            ActiveFocusSession.save(prefs, next)
            syncDetoxLock(prefs, next, nowElapsed, nowWall)
            syncAmbient(next)
            postPhaseNotification(
                title = getString(R.string.focus_notif_focus_again_title),
                body = getString(R.string.focus_notif_focus_again_body, next.focusMinutesConfigured)
            )
            updateNotification(next, nowElapsed, nowWall)
            broadcastStateChanged()
            scheduleTick(next)
        }
    }

    private fun scheduleTick(session: ActiveFocusSession) {
        handler.removeCallbacks(tickRunnable)
        if (session.running) {
            handler.postDelayed(tickRunnable, TICK_MS)
        }
    }

    private fun syncAmbient(session: ActiveFocusSession) {
        val engine = ambientEngine ?: return
        if (session.running && session.phase == FocusPhases.FOCUS && session.ambientSound != AmbientSounds.OFF) {
            engine.play(session.ambientSound)
        } else {
            engine.stop()
        }
    }

    private fun syncDetoxLock(
        prefs: KioskPreferences,
        session: ActiveFocusSession,
        nowElapsed: Long,
        nowWall: Long
    ) {
        if (session.lockApps && session.running && session.phase == FocusPhases.FOCUS) {
            val mins = if (session.isFlowtime) {
                120
            } else {
                ((session.remainingMs(nowElapsed, nowWall) + 59_999L) / 60_000L).toInt().coerceIn(5, 240)
            }
            prefs.startDigitalDetox(mins, nowWall)
            prefs.putRaw(KEY_DETOX_BY_FOCUS, "true")
            runCatching { DevicePolicyHelper(this).applyPolicy() }
        } else {
            releaseDetoxIfOwned(prefs)
        }
    }

    private fun releaseDetoxIfOwned(prefs: KioskPreferences) {
        if (prefs.raw(KEY_DETOX_BY_FOCUS) == "true") {
            prefs.putRaw(KEY_DETOX_BY_FOCUS, "false")
            prefs.clearDigitalDetox()
            runCatching { DevicePolicyHelper(this).applyPolicy() }
        }
    }

    private fun releaseAmbientAndDetoxIfOwned(prefs: KioskPreferences) {
        ambientEngine?.stop()
        releaseDetoxIfOwned(prefs)
    }

    private fun startForegroundWith(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun updateNotification(session: ActiveFocusSession, nowElapsed: Long, nowWall: Long) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildOngoingNotification(session, nowElapsed, nowWall))
        }
    }

    private fun stopForegroundAndSelf() {
        handler.removeCallbacks(tickRunnable)
        if (foregroundStarted) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foregroundStarted = false
        }
        stopSelf()
    }

    private fun buildOngoingNotification(
        session: ActiveFocusSession,
        nowElapsed: Long,
        nowWall: Long
    ): Notification {
        val openIntent = Intent(this, FocusSessionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this,
            9100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, FocusTimerService::class.java).apply {
            action = ACTION_TOGGLE_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            9101,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FocusTimerService::class.java).apply {
            action = ACTION_COMPLETE
        }
        val stopPending = PendingIntent.getService(
            this,
            9102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val clockMs = if (session.isFlowtime) {
            session.elapsedMs(nowElapsed, nowWall)
        } else {
            session.remainingMs(nowElapsed, nowWall)
        }
        val clockText = ActiveFocusSession.formatClock(clockMs)
        val phaseLabel = when {
            !session.running -> getString(R.string.focus_notif_paused)
            session.phase == FocusPhases.BREAK -> getString(R.string.focus_notif_break_short)
            session.mode == FocusModes.FLOWTIME -> getString(R.string.focus_mode_flowtime)
            else -> getString(R.string.focus_notif_focusing)
        }
        val title = "$phaseLabel  $clockText"
        val body = session.intention.ifBlank {
            if (session.lockApps) getString(R.string.focus_notif_apps_locked)
            else getString(R.string.focus_notif_tap_to_open)
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(
                0,
                getString(if (session.running) R.string.focus_btn_pause else R.string.focus_btn_resume),
                togglePending
            )
            .addAction(0, getString(R.string.focus_btn_finish), stopPending)

        if (!session.isFlowtime) {
            val pct = (session.progressFraction(nowElapsed, nowWall) * 100f).toInt().coerceIn(0, 100)
            builder.setProgress(100, pct, false)
        }
        return builder.build()
    }

    private fun postCompletionNotification(minutes: Int, intention: String) {
        val body = if (intention.isNotBlank()) {
            getString(R.string.focus_notif_done_body_task, minutes, intention)
        } else {
            getString(R.string.focus_notif_done_body, minutes)
        }
        postPhaseNotification(getString(R.string.focus_notif_done_title), body)
    }

    private fun postPhaseNotification(title: String, body: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val openIntent = Intent(this, FocusSessionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this,
            9105,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(DONE_NOTIFICATION_ID, notification) }
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ONGOING,
                    getString(R.string.focus_notif_channel_timer),
                    NotificationManager.IMPORTANCE_LOW
                ).apply { setShowBadge(false) }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    getString(R.string.focus_notif_channel_alerts),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }

    private fun broadcastStateChanged() {
        sendBroadcast(Intent(ACTION_FOCUS_STATE_CHANGED).setPackage(packageName))
    }

    companion object {
        const val CHANNEL_ONGOING = "ironclax_focus_timer"
        const val CHANNEL_ALERTS = "ironclax_focus_alerts"
        const val NOTIFICATION_ID = 4201
        private const val DONE_NOTIFICATION_ID = 4202
        private const val TICK_MS = 1000L
        private const val KEY_DETOX_BY_FOCUS = "focus_session_owns_detox"

        const val ACTION_START = "com.kiosk.launcher.action.FOCUS_START"
        const val ACTION_TOGGLE_PAUSE = "com.kiosk.launcher.action.FOCUS_TOGGLE_PAUSE"
        const val ACTION_SET_AMBIENT = "com.kiosk.launcher.action.FOCUS_SET_AMBIENT"
        const val ACTION_COMPLETE = "com.kiosk.launcher.action.FOCUS_COMPLETE"
        const val ACTION_CANCEL = "com.kiosk.launcher.action.FOCUS_CANCEL"
        const val ACTION_FOCUS_STATE_CHANGED = "com.kiosk.launcher.action.FOCUS_STATE_CHANGED"
        const val EXTRA_AMBIENT_SOUND = "ambient_sound"

        fun startSession(context: Context, session: ActiveFocusSession) {
            ActiveFocusSession.save(KioskPreferences(context), session)
            val intent = Intent(context, FocusTimerService::class.java).apply { action = ACTION_START }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun togglePause(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply { action = ACTION_TOGGLE_PAUSE }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun setAmbientSound(context: Context, sound: String) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_SET_AMBIENT
                putExtra(EXTRA_AMBIENT_SOUND, sound)
            }
            runCatching { context.startService(intent) }
        }

        fun completeAndStop(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply { action = ACTION_COMPLETE }
            runCatching { context.startService(intent) }
        }

        fun cancelAndStop(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply { action = ACTION_CANCEL }
            runCatching { context.startService(intent) }
        }
    }
}
