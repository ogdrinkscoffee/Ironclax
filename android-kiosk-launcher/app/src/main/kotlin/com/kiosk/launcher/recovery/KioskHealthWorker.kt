package com.kiosk.launcher.recovery

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.sync.CloudSyncManager
import com.kiosk.launcher.ui.KioskLauncherActivity
import java.util.concurrent.TimeUnit

/**
 * 15-minute WorkManager heartbeat and policy health verifier for Samsung One UI / aggressive OEM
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

        runCatching { policy.applyPolicy() }
        runCatching { policy.syncPrivateDnsIfNeeded() }
        runCatching { ScreenLockService.sync(ctx) }
        runCatching { CloudSyncManager.scheduleSyncIfSignedIn(ctx) }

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
            runCatching {
                ctx.startActivity(
                    Intent(ctx, KioskLauncherActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "KioskHealthWorker"
        private const val UNIQUE_WORK_NAME = "ironclax_kiosk_health_worker"

        fun schedule(context: Context) {
            runCatching {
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
            }.onFailure {
                Log.w(TAG, "Failed to schedule KioskHealthWorker: ${it.message}")
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(UNIQUE_WORK_NAME)
            }.onFailure {
                Log.w(TAG, "Failed to cancel KioskHealthWorker: ${it.message}")
            }
        }
    }
}
