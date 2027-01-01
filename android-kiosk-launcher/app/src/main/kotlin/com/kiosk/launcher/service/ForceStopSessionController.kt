package com.kiosk.launcher.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.kiosk.launcher.admin.ForceStopHelperPolicy
import com.kiosk.launcher.admin.ForceStopHelperPolicy.ForceStopQueue
import com.kiosk.launcher.admin.ForceStopHelperPolicy.Outcome
import com.kiosk.launcher.admin.ForceStopHelperPolicy.Phase
import com.kiosk.launcher.admin.ForceStopHelperPolicy.SessionResult
import com.kiosk.launcher.admin.ForceStopHelperPolicy.Snapshot
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.ui.KioskLauncherActivity

/**
 * In-memory, user-triggered coordinator for Accessibility-assisted Force Stop passes.
 *
 * Safety invariants:
 * - Never persisted to disk (a crash or reboot always starts in IDLE).
 * - Never targets Ironclax itself or System Settings.
 * - Never bypasses Panic Lock.
 * - Enforces a strict per-app deadline ([ForceStopHelperPolicy.PER_APP_TIMEOUT_MS])
 *   so Settings can never remain temporarily exempt after a timeout or OEM mismatch.
 */
object ForceStopSessionController {

    private val lock = Any()
    private val queue = ForceStopQueue()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var progressListener: ((Snapshot) -> Unit)? = null

    @Volatile
    private var finishListener: ((SessionResult) -> Unit)? = null

    private val timeoutRunnable = Runnable { handleTimeoutTick() }
    private val advanceRunnable = Runnable { launchCurrentAppInfo() }

    fun snapshot(): Snapshot = synchronized(lock) { queue.snapshot() }

    fun isActive(): Boolean = synchronized(lock) { queue.snapshot().active }

    fun isTargetSettingsExempt(foregroundPackage: String?, panicLocked: Boolean): Boolean {
        val snap = synchronized(lock) { queue.snapshot() }
        return ForceStopHelperPolicy.isSettingsAppInfoExempt(
            sessionActive = snap.active,
            panicLocked = panicLocked,
            foregroundPackage = foregroundPackage,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            deadlineElapsedMs = snap.deadlineElapsedMs
        )
    }

    fun startSession(
        context: Context,
        packages: List<String>,
        onProgress: (Snapshot) -> Unit = {},
        onFinished: (SessionResult) -> Unit = {}
    ): Boolean {
        val appCtx = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        val started: Boolean
        val initialSnap: Snapshot
        synchronized(lock) {
            started = queue.start(packages, appCtx.packageName, now)
            initialSnap = queue.snapshot()
            if (started) {
                appContextRef = appCtx
                progressListener = onProgress
                finishListener = onFinished
            }
        }
        if (!started) return false

        DiagnosticRingBuffer.recordEvent(
            context = appCtx,
            tag = DiagnosticRingBuffer.TAG_POLICY,
            code = "FORCE_STOP_START",
            message = "count=${initialSnap.totalCount}"
        )
        postProgress(initialSnap)
        scheduleTimeout(ForceStopHelperPolicy.PER_APP_TIMEOUT_MS + 150L)
        launchCurrentAppInfo()
        return true
    }

    fun cancelSession(context: Context? = appContextRef) {
        val result: SessionResult
        val ctx = context?.applicationContext ?: appContextRef
        val wasActive: Boolean
        synchronized(lock) {
            wasActive = queue.snapshot().active
            result = queue.cancel()
        }
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.removeCallbacks(advanceRunnable)
        if (!wasActive) return

        ctx?.let {
            DiagnosticRingBuffer.recordEvent(
                context = it,
                tag = DiagnosticRingBuffer.TAG_POLICY,
                code = "FORCE_STOP_CANCEL",
                message = "stopped=${result.stoppedPackages.size} skipped=${result.skippedPackages.size}"
            )
        }
        deliverFinishedAndReturn(ctx, result)
    }

    fun abortForPanic(context: Context? = appContextRef) {
        cancelSession(context)
    }

    fun onTappedForceStop(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val snap: Snapshot
        synchronized(lock) {
            val current = queue.snapshot()
            if (!current.active) return false
            if (current.phase != Phase.OPENING_APP_INFO && current.phase != Phase.TAPPING_FORCE_STOP) {
                return false
            }
            queue.markTappedForceStop(now)
            snap = queue.snapshot()
        }
        scheduleTimeout(ForceStopHelperPolicy.PER_APP_TIMEOUT_MS + 150L)
        postProgress(snap)
        return true
    }

    fun onOutcome(outcome: Outcome) {
        val ctx = appContextRef
        val now = SystemClock.elapsedRealtime()
        val finished: SessionResult?
        val nextSnap: Snapshot
        synchronized(lock) {
            if (!queue.snapshot().active) return
            finished = queue.markOutcomeAndAdvance(outcome, now)
            nextSnap = queue.snapshot()
        }
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.removeCallbacks(advanceRunnable)

        if (finished != null) {
            ctx?.let {
                DiagnosticRingBuffer.recordEvent(
                    context = it,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    code = "FORCE_STOP_DONE",
                    message = "stopped=${finished.stoppedPackages.size} skipped=${finished.skippedPackages.size} failed=${finished.failedPackages.size}"
                )
            }
            deliverFinishedAndReturn(ctx, finished)
        } else {
            postProgress(nextSnap)
            scheduleTimeout(ForceStopHelperPolicy.PER_APP_TIMEOUT_MS + 150L)
            mainHandler.postDelayed(advanceRunnable, ForceStopHelperPolicy.TOTAL_SETTLE_DELAY_MS)
        }
    }

    private fun handleTimeoutTick() {
        val shouldTimeout = synchronized(lock) {
            queue.isTimedOut(SystemClock.elapsedRealtime())
        }
        if (shouldTimeout) {
            onOutcome(Outcome.FAILED_TIMEOUT)
        } else {
            val snap = synchronized(lock) { queue.snapshot() }
            if (snap.active) {
                val remaining = (snap.deadlineElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(100L)
                scheduleTimeout(remaining + 50L)
            }
        }
    }

    private fun scheduleTimeout(delayMs: Long) {
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.postDelayed(timeoutRunnable, delayMs.coerceAtLeast(100L))
    }

    private fun launchCurrentAppInfo() {
        val ctx = appContextRef ?: return
        val pkg = synchronized(lock) { queue.snapshot().currentPackage } ?: return
        val launched = runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_HISTORY
                )
            }
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)

        if (!launched) {
            DiagnosticRingBuffer.recordEvent(
                context = ctx,
                tag = DiagnosticRingBuffer.TAG_POLICY,
                code = "FORCE_STOP_OPEN_ERR",
                message = "pkg=$pkg",
                level = "W"
            )
            onOutcome(Outcome.SKIPPED_MISSING)
        }
    }

    private fun postProgress(snap: Snapshot) {
        val listener = progressListener ?: return
        mainHandler.post { listener(snap) }
    }

    private fun deliverFinishedAndReturn(ctx: Context?, result: SessionResult) {
        val listener = finishListener
        progressListener = null
        finishListener = null
        mainHandler.post {
            if (ctx != null) {
                runCatching {
                    val back = Intent(ctx, KioskLauncherActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    }
                    ctx.startActivity(back)
                }.onFailure { err ->
                    DiagnosticRingBuffer.recordEvent(
                        context = ctx,
                        tag = DiagnosticRingBuffer.TAG_POLICY,
                        code = "FORCE_STOP_RET_ERR",
                        message = "err=${err.javaClass.simpleName}",
                        level = "W"
                    )
                }
            }
            listener?.invoke(result)
        }
    }
}
