package com.kiosk.launcher.ui

import android.app.Activity
import android.widget.Toast
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.admin.GuardSuitePolicy
import com.kiosk.launcher.usage.AppTimerEnforcer
import com.kiosk.launcher.usage.GuardSuiteEnforcer

/**
 * The one rule for opening an app from either surface.
 *
 * Panic lockdown blocks every app, the allowlist decides what exists at all, an app marked
 * "Require Password" asks for the app access password first, and only then is the launch
 * intent built. The kiosk grid and the lock screen dock both come through here, so the two
 * screens cannot disagree about who needs a password or what is blocked.
 */
object AppLaunchGate {

    fun open(
        activity: Activity,
        entry: AppEntry,
        apps: InstalledAppsRepository,
        onLaunched: () -> Unit = {}
    ) {
        val prefs = KioskPreferences(activity)
        // When the master Kiosk Mode switch is off (or outside scheduled kiosk hours),
        // pause all app launch locks, allowlists, passwords, and mindful pauses.
        if (!prefs.isKioskActiveNow()) {
            launch(activity, entry, apps, onLaunched)
            return
        }
        if (prefs.isPanicLocked()) {
            prefs.recordBlockedEvent()
            toast(activity, activity.getString(R.string.panic_app_blocked))
            return
        }
        if (!prefs.isAllowed(entry.packageName)) {
            GuardSuiteEnforcer.dispatchBlockScreen(
                context = activity,
                packageName = entry.packageName,
                category = GuardSuitePolicy.CAT_APPS_AND_TIMERS,
                reason = activity.getString(R.string.app_not_allowed_fmt, entry.label)
            )
            toast(activity, activity.getString(R.string.app_not_allowed_fmt, entry.label))
            return
        }
        val guardEval = GuardSuiteEnforcer.evaluateAppGate(activity, entry.packageName, recordOpen = false)
        if (!guardEval.allowed) {
            val launchedPopup = GuardSuiteEnforcer.dispatchBlockScreen(
                context = activity,
                packageName = entry.packageName,
                category = guardEval.category,
                reason = guardEval.reason,
                resetLabel = guardEval.resetLabel,
                showPeekOption = guardEval.showPeekOption,
                showEarnedOption = guardEval.showEarnedOption
            )
            if (!launchedPopup) {
                toast(activity, guardEval.reason)
            }
            return
        }
        if (guardEval.graceWarning && guardEval.graceMinutesLeft != null) {
            toast(
                activity,
                activity.getString(R.string.guard_grace_warning_fmt, entry.label, guardEval.graceMinutesLeft)
            )
        }
        val runtime = GuardSuiteEnforcer.rolloverRuntime(prefs)
        val hasTempPass = GuardSuiteEnforcer.hasActiveTemporaryPass(runtime, entry.packageName, System.currentTimeMillis())
        if (!hasTempPass) {
            val timerEval = AppTimerEnforcer.evaluateLaunch(activity, entry.packageName)
            if (timerEval.blocked && !timerEval.exempt) {
                return
            }
        }
        if (prefs.isAppProtected(entry.packageName)) {
            AppAccessPinGate.prompt(activity, entry.label) {
                checkMindfulPauseAndLaunch(activity, entry, apps, prefs, onLaunched)
            }
            return
        }
        checkMindfulPauseAndLaunch(activity, entry, apps, prefs, onLaunched)
    }

    private fun checkMindfulPauseAndLaunch(
        activity: Activity,
        entry: AppEntry,
        apps: InstalledAppsRepository,
        prefs: KioskPreferences,
        onLaunched: () -> Unit
    ) {
        val iv = prefs.shieldSuitePolicy().mindfulInterventions[entry.packageName]
        if (iv != null && iv.style != GuardSuitePolicy.INTERVENTION_NONE) {
            MindfulInterventionDialog.prompt(activity, entry, iv) {
                GuardSuiteEnforcer.evaluateAppGate(activity, entry.packageName, recordOpen = true)
                launch(activity, entry, apps, onLaunched)
            }
            return
        }
        val pauseSeconds = prefs.mindfulPauseSeconds(entry.packageName)
        if (pauseSeconds > 0) {
            MindfulLaunchPauseDialog.prompt(activity, entry, pauseSeconds) {
                GuardSuiteEnforcer.evaluateAppGate(activity, entry.packageName, recordOpen = true)
                launch(activity, entry, apps, onLaunched)
            }
            return
        }
        GuardSuiteEnforcer.evaluateAppGate(activity, entry.packageName, recordOpen = true)
        launch(activity, entry, apps, onLaunched)
    }

    private fun launch(
        activity: Activity,
        entry: AppEntry,
        apps: InstalledAppsRepository,
        onLaunched: () -> Unit
    ) {
        if (!apps.launch(entry.packageName)) {
            toast(activity, activity.getString(R.string.cannot_open_app_fmt, entry.label))
            return
        }
        onLaunched()
    }

    private fun toast(activity: Activity, message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}
