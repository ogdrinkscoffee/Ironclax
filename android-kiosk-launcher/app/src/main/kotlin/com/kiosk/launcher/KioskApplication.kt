package com.kiosk.launcher

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ComponentCallbacks2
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
import com.kiosk.launcher.data.OfflineAssetManifestVerifier
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import com.kiosk.launcher.recovery.KioskWatchdog
import com.kiosk.launcher.recovery.RecoveryPolicy
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.ui.AppIconRenderer
import com.kiosk.launcher.ui.AppearanceController
import java.util.concurrent.Executors

class KioskApplication : Application() {

    private val visibleActivityTokens = HashSet<Int>()
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private val backgroundIo = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ironclax-app-io").apply { isDaemon = true }
    }
    private val heartbeatTick = object : Runnable {
        override fun run() {
            val nowMs = System.currentTimeMillis()
            backgroundIo.execute {
                try {
                    KioskPreferences(this@KioskApplication).launcherHeartbeatMs = nowMs
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        this@KioskApplication,
                        AppFailure(
                            code = ErrorCode.STORAGE_FAILURE,
                            tag = DiagnosticRingBuffer.TAG_STORAGE,
                            message = "Heartbeat write failed",
                            causeName = e.javaClass.simpleName
                        )
                    )
                }
            }
            heartbeatHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        DiagnosticRingBuffer.init(this)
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

        // Run the one-time Release Friction reset strictly once per device so upgraded
        // installs start at Cooldown (Timer off) with pending locks & partner codes cleared.
        prefs.applyReleaseFrictionResetV1Once()

        if (!prefs.migrateKioskState(homeIsKiosk = policy.isDefaultLauncher).enabled) {
            policy.clearHomeLauncher()
        }
        // Re-apply policy on every cold start; a no-op unless this app is the device owner,
        // and a release pass whenever the kiosk is off or another launcher owns Home.
        policy.applyPolicy()
        com.kiosk.launcher.data.DirectBootPolicyMirror.syncFromPrefs(this, prefs)
        com.kiosk.launcher.recovery.KioskHealthWorker.schedule(this)
        ScreenLockService.sync(this)
        com.kiosk.launcher.sync.CloudSyncManager.syncIfSignedInBackground(this, "app_start")
        OfflineAssetManifestVerifier.verifyAsyncOnce(this)
        registerPackageUpdates()
        registerWatchdogSignals()
        installCrashHandler()
        // Delayed on purpose so a process freshly restarted by the watchdog never overwrites
        // the silence signal before the watchdog finishes deciding.
        heartbeatHandler.postDelayed(heartbeatTick, HEARTBEAT_INTERVAL_MS)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        AppIconRenderer.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        AppIconRenderer.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    private fun registerWatchdogSignals() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                visibleActivityTokens.add(System.identityHashCode(activity))
                val visible = visibleActivityTokens.isNotEmpty()
                backgroundIo.execute {
                    KioskPreferences(this@KioskApplication).kioskUiVisible = visible
                }
            }

            override fun onActivityPaused(activity: Activity) {
                visibleActivityTokens.remove(System.identityHashCode(activity))
                val visible = visibleActivityTokens.isNotEmpty()
                backgroundIo.execute {
                    KioskPreferences(this@KioskApplication).kioskUiVisible = visible
                }
            }

            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                visibleActivityTokens.remove(System.identityHashCode(activity))
                val visible = visibleActivityTokens.isNotEmpty()
                backgroundIo.execute {
                    KioskPreferences(this@KioskApplication).kioskUiVisible = visible
                }
            }
        })
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                DiagnosticRingBuffer.recordError(
                    this,
                    AppFailure(
                        code = ErrorCode.UNEXPECTED,
                        tag = DiagnosticRingBuffer.TAG_CORE,
                        message = "Uncaught exception on ${thread.name}",
                        causeName = throwable.javaClass.simpleName
                    )
                )
                val p = KioskPreferences(this)
                val h = DevicePolicyHelper(this)
                if (RecoveryPolicy.shouldWatch(p.kioskEnabled, h.isDefaultLauncher)) {
                    p.recordProcessCrashForWatchdog()
                    KioskWatchdog.scheduleCrashRetry(this)
                }
            } catch (e: Exception) {
                android.util.Log.e(DiagnosticRingBuffer.TAG_CORE, "UNEXPECTED :: crash handler failure (${e.javaClass.simpleName})")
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
                try {
                    DevicePolicyHelper(appCtx).onPackagesChanged(pkg)
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        appCtx,
                        AppFailure(
                            code = ErrorCode.UNEXPECTED,
                            tag = DiagnosticRingBuffer.TAG_POLICY,
                            message = "onPackagesChanged failed for ${pkg.orEmpty()}",
                            causeName = e.javaClass.simpleName
                        )
                    )
                }
            }
        }
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                this,
                AppFailure(
                    code = ErrorCode.PERMISSION_DENIED,
                    tag = DiagnosticRingBuffer.TAG_CORE,
                    message = "Failed registering package update receiver",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    companion object {
        const val CHANNEL = "kiosk_status"
        const val HEARTBEAT_INTERVAL_MS = 30_000L
    }
}
