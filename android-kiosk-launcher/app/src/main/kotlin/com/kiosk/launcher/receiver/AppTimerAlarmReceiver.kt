package com.kiosk.launcher.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.AppTimerEnforcer

/**
 * Handles custom reset-hour rollovers, session break cooldown expirations, and
 * immediate re-suspension when a timed app is updated or reinstalled.
 */
class AppTimerAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            ACTION_RESET_BOUNDARY -> {
                runCatching { AppTimerEnforcer.reconcileAndEnforce(context, "reset_boundary") }
                    .onFailure { Log.e(TAG, "Failed reconciling app timers on reset boundary", it) }
            }
            ACTION_BREAK_EXPIRED -> {
                runCatching { AppTimerEnforcer.reconcileAndEnforce(context, "break_expired") }
                    .onFailure { Log.e(TAG, "Failed reconciling app timers on break expiry", it) }
            }
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REPLACED -> {
                val prefs = KioskPreferences(context)
                val pkg = intent.data?.schemeSpecificPart ?: return
                if (action == Intent.ACTION_PACKAGE_ADDED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                    runCatching {
                        com.kiosk.launcher.usage.GuardSuiteEnforcer.quarantineNewPackageIfEnabled(context, pkg)
                    }.onFailure { Log.e(TAG, "Failed quarantining newly installed package $pkg", it) }
                }
                if (!prefs.appTimerPolicy().integrity.resuspendOnUpdateAndBoot) return
                runCatching {
                    AppTimerEnforcer.reconcileAndEnforce(context, "package_changed:$pkg")
                }.onFailure { Log.e(TAG, "Failed re-suspending timed package $pkg after update", it) }
            }
        }
    }

    companion object {
        private const val TAG = "AppTimerAlarmReceiver"
        const val ACTION_RESET_BOUNDARY = "com.kiosk.launcher.action.APP_TIMER_RESET_BOUNDARY"
        const val ACTION_BREAK_EXPIRED = "com.kiosk.launcher.action.APP_TIMER_BREAK_EXPIRED"
    }
}
