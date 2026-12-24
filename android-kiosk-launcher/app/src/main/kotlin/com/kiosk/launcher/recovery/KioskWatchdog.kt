package com.kiosk.launcher.recovery

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode

/**
 * Keeps the liveness check armed outside the launcher activity.
 *
 * One repeating alarm wakes [KioskWatchdogReceiver], which restores the kiosk when
 * [RecoveryPolicy] says a restore is owed. The alarm is system-held, so it fires even after the
 * launcher process has been killed; that is the whole point of not running the check in-process.
 *
 * Armed from [com.kiosk.launcher.admin.DevicePolicyHelper.applyPolicy], so enabling the kiosk
 * arms it, switching the kiosk off disarms it, and every cold start or boot re-arms it —
 * repeating alarms do not survive a reboot.
 */
object KioskWatchdog {

    /** Relaxed 15-minute non-wakeup floor aligned with KioskHealthWorker to spare Doze battery. */
    const val INTERVAL_MS = 15 * 60_000L

    /** A crash is retried almost immediately; the repeating alarm stays the slower backstop. */
    private const val CRASH_RETRY_MS = 3_000L

    fun sync(context: Context, watch: Boolean) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: run {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.UNEXPECTED,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "AlarmManager unavailable during watchdog sync"
                )
            )
            return
        }
        if (!watch) {
            pendingIntent(context, REPEAT_REQUEST, PendingIntent.FLAG_NO_CREATE)?.let { pending ->
                try {
                    manager.cancel(pending)
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        context,
                        AppFailure(
                            code = ErrorCode.UNEXPECTED,
                            tag = DiagnosticRingBuffer.TAG_POLICY,
                            message = "Watchdog alarm cancel failed",
                            causeName = e.javaClass.simpleName
                        )
                    )
                }
            }
            return
        }
        val pending = pendingIntent(context, REPEAT_REQUEST, PendingIntent.FLAG_UPDATE_CURRENT)
            ?: return
        try {
            manager.setInexactRepeating(
                AlarmManager.RTC,
                System.currentTimeMillis() + INTERVAL_MS,
                INTERVAL_MS,
                pending
            )
        } catch (e: Exception) {
            val code = if (e is SecurityException) ErrorCode.PERMISSION_DENIED else ErrorCode.UNEXPECTED
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = code,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "Watchdog repeating alarm scheduling failed",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    /**
     * Called from the crash handler. The process is dying and cannot start anything, but the alarm
     * outlives it and brings the kiosk back a few seconds later. Its own request code keeps it
     * from replacing the repeating alarm, which scheduling with the same PendingIntent would do.
     */
    fun scheduleCrashRetry(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = pendingIntent(context, RETRY_REQUEST, PendingIntent.FLAG_UPDATE_CURRENT)
            ?: return
        val at = System.currentTimeMillis() + CRASH_RETRY_MS
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        } catch (e: Exception) {
            val code = if (e is SecurityException) ErrorCode.PERMISSION_DENIED else ErrorCode.UNEXPECTED
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = code,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "Watchdog crash retry alarm failed",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    private fun pendingIntent(context: Context, requestCode: Int, flags: Int): PendingIntent? =
        try {
            PendingIntent.getBroadcast(
                context.applicationContext,
                requestCode,
                Intent(context.applicationContext, KioskWatchdogReceiver::class.java),
                flags or PendingIntent.FLAG_IMMUTABLE
            )
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.UNEXPECTED,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "Watchdog PendingIntent creation failed",
                    causeName = e.javaClass.simpleName
                )
            )
            null
        }

    private const val REPEAT_REQUEST = 42
    private const val RETRY_REQUEST = 43
}
