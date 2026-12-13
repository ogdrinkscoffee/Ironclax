package com.kiosk.launcher

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskUpdateResetPolicy
import com.kiosk.launcher.admin.KioskUpdateResetter
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.recovery.KioskWatchdog
import com.kiosk.launcher.recovery.RecoveryPolicy
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.ui.AppearanceController

class KioskApplication : Application() {

    private val visibleActivityTokens = HashSet<Int>()
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private val heartbeatTick = object : Runnable {
        override fun run() {
            KioskPreferences(this@KioskApplication).launcherHeartbeatMs = System.currentTimeMillis()
            heartbeatHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Kiosk status", NotificationManager.IMPORTANCE_LOW)
            )
        }
        // Resolve the explicit kiosk state before touching Home. Older builds pinned every
        // device owner and kept no record of consent, so the migration reads Home ownership
        // once: a device already running as Home stays a kiosk until an admin turns it off,
        // while one that never owned Home is released. Home is only touched to drop a pin the
        // state no longer wants; re-pinning here would silently undo an admin who made another
        // launcher Home, which is exactly what the "waiting for Home" state reports.
        val prefs = KioskPreferences(this)
        val policy = DevicePolicyHelper(this)
        val currentVersionCode = KioskUpdateResetter.installedVersionCode(this)

        if (com.kiosk.launcher.admin.KioskEmergencyResetter.shouldPerformEmergencyReset(this, prefs)) {
            com.kiosk.launcher.admin.KioskEmergencyResetter.performReset(this, prefs)
        }

        when (
            KioskUpdateResetPolicy.decide(
                installedVersionCode = currentVersionCode,
                lastAppliedVersionCode = prefs.lastAppliedVersionCode,
                hasExistingPrefs = prefs.hasAnyPersistedState()
            )
        ) {
            KioskUpdateResetPolicy.Action.RECORD_FRESH_INSTALL -> {
                prefs.setLastAppliedVersionCodeNow(currentVersionCode)
                AppearanceController.applyOnAppStart(prefs)
            }
            KioskUpdateResetPolicy.Action.CLEAN_UPDATE_ARTIFACTS_ONLY -> {
                KioskUpdateResetter.applyNonDestructiveUpdate(
                    context = this,
                    prefs = prefs,
                    newVersionCode = currentVersionCode
                )
                AppearanceController.applyOnAppStart(prefs)
            }
            KioskUpdateResetPolicy.Action.NONE -> {
                AppearanceController.applyOnAppStart(prefs)
            }
        }

        if (!prefs.migrateKioskState(homeIsKiosk = policy.isDefaultLauncher).enabled) {
            policy.clearHomeLauncher()
        }
        // Re-apply policy on every cold start; a no-op unless this app is the device owner,
        // and a release pass whenever the kiosk is off or another launcher owns Home.
        policy.applyPolicy()
        com.kiosk.launcher.data.DirectBootPolicyMirror.syncFromPrefs(this, prefs)
        if (!prefs.v205EmergencyResetCompleted) {
            com.kiosk.launcher.recovery.KioskHealthWorker.schedule(this)
            runCatching { com.kiosk.launcher.sync.CloudSyncManager.getInstance(this).startIfSignedIn() }
        }
        ScreenLockService.sync(this)
        registerPackageUpdates()
        registerWatchdogSignals()
        installCrashHandler()
        // Delayed on purpose so a process freshly restarted by the watchdog never overwrites
        // the silence signal before the watchdog finishes deciding.
        heartbeatHandler.postDelayed(heartbeatTick, HEARTBEAT_INTERVAL_MS)
    }

    private fun registerWatchdogSignals() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                visibleActivityTokens.add(System.identityHashCode(activity))
                KioskPreferences(this@KioskApplication).kioskUiVisible = visibleActivityTokens.isNotEmpty()
            }

            override fun onActivityPaused(activity: Activity) {
                visibleActivityTokens.remove(System.identityHashCode(activity))
                KioskPreferences(this@KioskApplication).kioskUiVisible = visibleActivityTokens.isNotEmpty()
            }

            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                visibleActivityTokens.remove(System.identityHashCode(activity))
                KioskPreferences(this@KioskApplication).kioskUiVisible = visibleActivityTokens.isNotEmpty()
            }
        })
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val p = KioskPreferences(this)
                val h = DevicePolicyHelper(this)
                if (RecoveryPolicy.shouldWatch(p.kioskEnabled, h.isDefaultLauncher)) {
                    p.recordProcessCrashForWatchdog()
                    KioskWatchdog.scheduleCrashRetry(this)
                }
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }

    private fun registerPackageUpdates() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val appCtx = context ?: return
                val pkg = intent?.data?.schemeSpecificPart
                runCatching { DevicePolicyHelper(appCtx).onPackagesChanged(pkg) }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    companion object {
        const val CHANNEL = "kiosk_status"
        const val HEARTBEAT_INTERVAL_MS = 30_000L
    }
}
