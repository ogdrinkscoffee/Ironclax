package com.kiosk.launcher.recovery

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.ui.KioskLauncherActivity
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager heartbeat and policy health verifier for Samsung One UI / aggressive OEM
 * battery managers that throttle exact alarms.
 */
class KioskHealthWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val ctx = applicationContext
        val prefs = KioskPreferences(ctx)
        val policy = DevicePolicyHelper(ctx)

        runStep(ctx, "applyPolicy") { policy.applyPolicy() }
        runStep(ctx, "syncPrivateDns") { policy.syncPrivateDnsIfNeeded() }
        runStep(ctx, "syncScreenLockService") { ScreenLockService.sync(ctx) }
        runStep(ctx, "cloudSync") {
            com.kiosk.launcher.sync.CloudSyncManager.syncIfSignedInBackground(ctx, "health_worker")
        }

        val action = RecoveryPolicy.decide(
            kioskEnabled = prefs.kioskEnabled,
            isDefaultLauncher = policy.isDefaultLauncher,
            kioskUiVisible = prefs.kioskUiVisible,
            lastHeartbeatMs = prefs.launcherHeartbeatMs,
            nowMs = System.currentTimeMillis(),
            adminWindowOpen = prefs.isAdminTemporarilyUnlocked(),
            installingUpdate = prefs.isInstallingUpdate()
        )
        if (action == RecoveryPolicy.Action.RESTORE) {
            prefs.logPolicy("HealthWorker restored launcher after OEM sleep")
            runStep(ctx, "restoreLauncher") {
                ctx.startActivity(
                    Intent(ctx, KioskLauncherActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }
        }
        return Result.success()
    }

    private fun runStep(context: Context, label: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            val code = if (e is SecurityException) ErrorCode.PERMISSION_DENIED else ErrorCode.UNEXPECTED
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = code,
                    tag = DiagnosticRingBuffer.TAG_POLICY,
                    message = "HealthWorker step failed: $label",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "ironclax_kiosk_health_worker"

        fun schedule(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<KioskHealthWorker>(30, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        UNIQUE_WORK_NAME,
                        ExistingPeriodicWorkPolicy.UPDATE,
                        request
                    )
            } catch (e: Exception) {
                DiagnosticRingBuffer.recordError(
                    context,
                    AppFailure(
                        code = ErrorCode.UNEXPECTED,
                        tag = DiagnosticRingBuffer.TAG_POLICY,
                        message = "Failed to schedule KioskHealthWorker",
                        causeName = e.javaClass.simpleName
                    )
                )
            }
        }

        fun cancel(context: Context) {
            try {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(UNIQUE_WORK_NAME)
            } catch (e: Exception) {
                DiagnosticRingBuffer.recordError(
                    context,
                    AppFailure(
                        code = ErrorCode.UNEXPECTED,
                        tag = DiagnosticRingBuffer.TAG_POLICY,
                        message = "Failed to cancel KioskHealthWorker",
                        causeName = e.javaClass.simpleName
                    )
                )
            }
        }
    }
}
