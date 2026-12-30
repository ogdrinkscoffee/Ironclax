package com.kiosk.launcher.usage

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.MonotonicClockGuard
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.receiver.AppTimerAlarmReceiver
import com.kiosk.launcher.service.KioskGuardAccessibilityService
import com.kiosk.launcher.ui.AppTimerBlockActivity
import java.text.DateFormat
import java.util.Date

/**
 * Coordinates Allowed App Timer enforcement, integrity checks, UsageStats reconciliation,
 * suspension state (kept strictly separate from unsupported-browser suspensions),
 * pre-expiry warning notifications (5m / 1m), and boundary alarms.
 */
object AppTimerEnforcer {

    private const val TAG = "AppTimerEnforcer"
    private const val CHANNEL_ID = "app_timer_alerts"
    private const val REQ_ALARM_RESET = 7101
    private const val REQ_ALARM_BREAK = 7102
    private const val MAX_TICK_DELTA_SECONDS = 300

    fun isAccessibilityGuardEnabled(context: Context): Boolean {
        return try {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            if (enabledServices.isBlank()) return false
            val target = ComponentName(context, KioskGuardAccessibilityService::class.java)
            enabledServices.split(':').any { raw ->
                val cn = ComponentName.unflattenFromString(raw.trim())
                cn != null && cn.packageName == target.packageName && cn.className == target.className
            }
        } catch (err: Exception) {
            Log.w(TAG, "Failed checking accessibility guard state: ${err.message}")
            false
        }
    }

    fun exemptPackages(context: Context, helper: DevicePolicyHelper): Set<String> {
        val out = LinkedHashSet<String>()
        out.add(context.packageName)
        runCatching { out.addAll(helper.callingPackages()) }
            .onFailure { Log.w(TAG, "Failed resolving callingPackages: ${it.message}") }
        runCatching { out.addAll(helper.essentialSystemPackages()) }
            .onFailure { Log.w(TAG, "Failed resolving essentialSystemPackages: ${it.message}") }
        return out
    }

    fun reconcileAndEnforce(
        context: Context,
        reason: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val prefs = KioskPreferences(context)
        val helper = DevicePolicyHelper(context)
        val config = prefs.appTimerPolicy()
        val timedPackages = AppTimerPolicy.allTimedPackages(config)

        val kioskInactiveOrNotHome = !prefs.isKioskActiveNow(nowMs) || !helper.isDefaultLauncher
        if (kioskInactiveOrNotHome || timedPackages.isEmpty()) {
            val existingTimer = prefs.timerSuspendedPackages()
            val existingGuard = if (kioskInactiveOrNotHome) prefs.guardSuspendedPackages() else emptySet()
            val toRelease = if (kioskInactiveOrNotHome) {
                existingTimer + existingGuard
            } else {
                existingTimer - prefs.guardSuspendedPackages()
            }
            if (toRelease.isNotEmpty() && helper.isDeviceOwner) {
                helper.setTimerSuspendedPackages(toRelease, false)
            }
            if (existingTimer.isNotEmpty()) {
                prefs.setTimerSuspendedPackages(emptySet())
            }
            if (kioskInactiveOrNotHome && existingGuard.isNotEmpty()) {
                prefs.setGuardSuspendedPackages(emptySet())
            }
            cancelBoundaryAlarms(context)
            return
        }

        val clockResult = MonotonicClockGuard.checkAndRecord(prefs, nowMs)
        var runtime = AppTimerPolicy.rolloverIfNeeded(prefs.appTimerRuntime(nowMs), nowMs, config.resetHour)
        if (clockResult.tamperDetected && !prefs.isAdminTemporarilyUnlocked()) {
            runtime = runtime.copy(clockTamperActive = true)
            prefs.appendAuditEvent(
                type = "app_timer_clock_tamper",
                detail = "App timers failed closed after backwards clock jump (${clockResult.driftMs / 1000L}s)"
            )
        } else if (runtime.clockTamperActive && prefs.isAdminTemporarilyUnlocked()) {
            runtime = runtime.copy(clockTamperActive = false)
        }

        val usageGranted = DailyUsageTracker.isUsageStatsGranted(context)
        val accessibilityGranted = isAccessibilityGuardEnabled(context)

        if (config.integrity.failClosedWithoutUsageStats && !usageGranted) {
            recordTamperOnceForReason(prefs, "app_timer_missing_usage", "Usage Access revoked while app timers are active ($reason)")
        }
        if (config.integrity.failClosedWithoutAccessibility && !accessibilityGranted) {
            recordTamperOnceForReason(prefs, "app_timer_missing_a11y", "Accessibility Guard disabled while app timers are active ($reason)")
        }

        if (usageGranted) {
            val usageToday = DailyUsageTracker.queryTodayPackageUsageSeconds(context, nowMs)
            val mergedDaily = runtime.dailyUsageSeconds.toMutableMap()
            for (pkg in timedPackages) {
                val systemSecs = (usageToday[pkg] ?: 0L).coerceIn(0L, 86_400L).toInt()
                val existing = mergedDaily[pkg] ?: 0
                if (systemSecs > existing) {
                    mergedDaily[pkg] = systemSecs
                }
            }
            runtime = runtime.copy(dailyUsageSeconds = mergedDaily)
        }

        val clearedBreaks = runtime.breakUntilWallMs.filterValues { it > nowMs }
        val clearedGroupBreaks = runtime.groupBreakUntilWallMs.filterValues { it > nowMs }
        runtime = runtime.copy(
            breakUntilWallMs = clearedBreaks,
            groupBreakUntilWallMs = clearedGroupBreaks
        )

        val exempt = exemptPackages(context, helper)
        val shouldSuspend = LinkedHashSet<String>()
        val evaluations = linkedMapOf<String, AppTimerPolicy.Evaluation>()
        for (pkg in timedPackages) {
            val eval = AppTimerPolicy.evaluate(
                config = config,
                runtime = runtime,
                packageName = pkg,
                nowMs = nowMs,
                exemptPackages = exempt,
                usageStatsGranted = usageGranted,
                accessibilityEnabled = accessibilityGranted
            )
            evaluations[pkg] = eval
            if (eval.shouldSuspend && pkg !in exempt) {
                shouldSuspend.add(pkg)
            }
        }

        prefs.saveAppTimerRuntime(runtime)
        applySuspensionDiff(helper, prefs, shouldSuspend, exempt)

        for ((pkg, eval) in evaluations) {
            if (!eval.blocked && eval.warningLevel != AppTimerPolicy.WARNING_NONE) {
                runtime = maybeEmitWarning(context, prefs, config, runtime, pkg, eval, nowMs)
            }
        }
        prefs.saveAppTimerRuntime(runtime)
        scheduleBoundaryAlarms(context, config, runtime, nowMs)
    }

    fun evaluateLaunch(
        context: Context,
        packageName: String,
        nowMs: Long = System.currentTimeMillis()
    ): AppTimerPolicy.Evaluation {
        val prefs = KioskPreferences(context)
        val helper = DevicePolicyHelper(context)
        val config = prefs.appTimerPolicy()
        val runtime = AppTimerPolicy.rolloverIfNeeded(prefs.appTimerRuntime(nowMs), nowMs, config.resetHour)
        val exempt = exemptPackages(context, helper)
        val eval = AppTimerPolicy.evaluate(
            config = config,
            runtime = runtime,
            packageName = packageName,
            nowMs = nowMs,
            exemptPackages = exempt,
            usageStatsGranted = DailyUsageTracker.isUsageStatsGranted(context),
            accessibilityEnabled = isAccessibilityGuardEnabled(context)
        )
        if (eval.blocked && prefs.isKioskActiveNow(nowMs) && !prefs.isAdminTemporarilyUnlocked() && !eval.exempt) {
            prefs.recordBlockedEvent()
            prefs.appendAuditEvent("app_timer_blocked", "Blocked launch of $packageName (${eval.reason})")
            if (helper.isDeviceOwner) {
                val next = prefs.timerSuspendedPackages().toMutableSet().apply { add(packageName) }
                helper.setTimerSuspendedPackages(setOf(packageName), true)
                prefs.setTimerSuspendedPackages(next)
            }
            AppTimerBlockActivity.launch(context, packageName, eval)
        }
        return eval
    }

    fun handleForegroundPackage(
        context: Context,
        packageName: String,
        nowMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        val prefs = KioskPreferences(context)
        val config = prefs.appTimerPolicy()
        if (!AppTimerPolicy.isPackageTimed(config, packageName)) {
            prefs.lastTimerTickPackage = ""
            prefs.lastTimerTickElapsedMs = nowElapsedMs
            return false
        }
        if (!prefs.isKioskActiveNow(nowMs) || prefs.isAdminTemporarilyUnlocked()) {
            return false
        }
        val helper = DevicePolicyHelper(context)
        val exempt = exemptPackages(context, helper)
        if (packageName in exempt) return false

        val lastPkg = prefs.lastTimerTickPackage
        val lastElapsed = prefs.lastTimerTickElapsedMs
        val deltaSec = if (lastPkg == packageName && lastElapsed > 0L && nowElapsedMs > lastElapsed) {
            ((nowElapsedMs - lastElapsed) / 1000L).toInt().coerceIn(0, MAX_TICK_DELTA_SECONDS)
        } else {
            0
        }
        prefs.lastTimerTickPackage = packageName
        prefs.lastTimerTickElapsedMs = nowElapsedMs

        var runtime = AppTimerPolicy.rolloverIfNeeded(prefs.appTimerRuntime(nowMs), nowMs, config.resetHour)
        val clockResult = MonotonicClockGuard.checkAndRecord(prefs, nowMs)
        if (clockResult.tamperDetected) {
            runtime = runtime.copy(clockTamperActive = true)
            prefs.appendAuditEvent(
                type = "app_timer_clock_tamper",
                detail = "Backwards clock shift detected during active use of $packageName"
            )
        }

        if (deltaSec > 0) {
            val daily = runtime.dailyUsageSeconds.toMutableMap()
            daily[packageName] = ((daily[packageName] ?: 0) + deltaSec).coerceAtMost(86_400)

            val session = runtime.sessionUsageSeconds.toMutableMap()
            session[packageName] = ((session[packageName] ?: 0) + deltaSec).coerceAtMost(86_400)

            val gSession = runtime.groupSessionUsageSeconds.toMutableMap()
            val breaks = runtime.breakUntilWallMs.toMutableMap()
            val gBreaks = runtime.groupBreakUntilWallMs.toMutableMap()

            val rule = config.rules[packageName]
            if (rule != null && rule.hasActiveConstraint() && rule.sessionCapMinutes > 0) {
                val capSec = rule.sessionCapMinutes * 60
                if ((session[packageName] ?: 0) >= capSec) {
                    val cooldownMins = rule.breakCooldownMinutes.takeIf { it > 0 } ?: 1
                    breaks[packageName] = nowMs + cooldownMins * 60_000L
                    session[packageName] = 0
                }
            }

            for (g in AppTimerPolicy.groupsForPackage(config, packageName)) {
                gSession[g.id] = ((gSession[g.id] ?: 0) + deltaSec).coerceAtMost(86_400)
                if (g.sessionCapMinutes > 0 && (gSession[g.id] ?: 0) >= g.sessionCapMinutes * 60) {
                    val cooldownMins = g.breakCooldownMinutes.takeIf { it > 0 } ?: 1
                    gBreaks[g.id] = nowMs + cooldownMins * 60_000L
                    gSession[g.id] = 0
                }
            }

            runtime = runtime.copy(
                dailyUsageSeconds = daily,
                sessionUsageSeconds = session,
                groupSessionUsageSeconds = gSession,
                breakUntilWallMs = breaks,
                groupBreakUntilWallMs = gBreaks
            )
        }

        val eval = AppTimerPolicy.evaluate(
            config = config,
            runtime = runtime,
            packageName = packageName,
            nowMs = nowMs,
            exemptPackages = exempt,
            usageStatsGranted = DailyUsageTracker.isUsageStatsGranted(context),
            accessibilityEnabled = true
        )

        if (!eval.blocked && eval.warningLevel != AppTimerPolicy.WARNING_NONE) {
            runtime = maybeEmitWarning(context, prefs, config, runtime, packageName, eval, nowMs)
        }
        prefs.saveAppTimerRuntime(runtime)

        if (eval.blocked) {
            prefs.recordBlockedEvent()
            prefs.appendAuditEvent("app_timer_blocked", "Enforced timer limit for $packageName (${eval.reason})")
            if (helper.isDeviceOwner) {
                val toSuspend = LinkedHashSet<String>()
                toSuspend.add(packageName)
                if (eval.reason == AppTimerPolicy.REASON_GROUP_LIMIT || eval.reason == AppTimerPolicy.REASON_GROUP_BREAK) {
                    val grp = config.groups.firstOrNull { it.id == eval.groupId }
                    if (grp != null) {
                        toSuspend.addAll(grp.packages.filter { it !in exempt })
                    }
                }
                helper.setTimerSuspendedPackages(toSuspend, true)
                prefs.setTimerSuspendedPackages(prefs.timerSuspendedPackages() + toSuspend)
            }
            scheduleBoundaryAlarms(context, config, runtime, nowMs)
            AppTimerBlockActivity.launch(context, packageName, eval)
            return true
        }
        return false
    }

    fun clearClockTamperLock(context: Context) {
        val prefs = KioskPreferences(context)
        val runtime = prefs.appTimerRuntime().copy(clockTamperActive = false)
        prefs.saveAppTimerRuntime(runtime)
        prefs.appendAuditEvent("app_timer_tamper_cleared", "Admin cleared app timer clock-tamper lock")
        reconcileAndEnforce(context, "tamper_cleared")
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() } ?: packageName
        } catch (err: PackageManager.NameNotFoundException) {
            Log.d(TAG, "App label missing for $packageName: ${err.message}")
            packageName
        } catch (err: Exception) {
            Log.w(TAG, "Failed resolving label for $packageName: ${err.message}")
            packageName
        }
    }

    fun formatResetTimeLabel(epochMs: Long): String {
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))
    }

    fun scheduleBoundaryAlarms(
        context: Context,
        config: AppTimerPolicy.PolicyConfig,
        runtime: AppTimerPolicy.RuntimeState,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val resetAtMs = AppTimerPolicy.computeNextResetEpochMs(nowMs, config.resetHour)
        scheduleOneAlarm(context, am, REQ_ALARM_RESET, AppTimerAlarmReceiver.ACTION_RESET_BOUNDARY, resetAtMs)

        val nextBreakMs = (runtime.breakUntilWallMs.values + runtime.groupBreakUntilWallMs.values)
            .filter { it > nowMs }
            .minOrNull()
        if (nextBreakMs != null) {
            scheduleOneAlarm(context, am, REQ_ALARM_BREAK, AppTimerAlarmReceiver.ACTION_BREAK_EXPIRED, nextBreakMs)
        } else {
            cancelOneAlarm(context, am, REQ_ALARM_BREAK, AppTimerAlarmReceiver.ACTION_BREAK_EXPIRED)
        }
    }

    fun cancelBoundaryAlarms(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        cancelOneAlarm(context, am, REQ_ALARM_RESET, AppTimerAlarmReceiver.ACTION_RESET_BOUNDARY)
        cancelOneAlarm(context, am, REQ_ALARM_BREAK, AppTimerAlarmReceiver.ACTION_BREAK_EXPIRED)
    }

    private fun scheduleOneAlarm(
        context: Context,
        am: AlarmManager,
        requestCode: Int,
        action: String,
        triggerAtMs: Long
    ) {
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AppTimerAlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (err: SecurityException) {
            Log.w(TAG, "Exact alarm denied for $action, using inexact: ${err.message}")
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    private fun cancelOneAlarm(
        context: Context,
        am: AlarmManager,
        requestCode: Int,
        action: String
    ) {
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AppTimerAlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    private fun applySuspensionDiff(
        helper: DevicePolicyHelper,
        prefs: KioskPreferences,
        desiredSuspended: Set<String>,
        exempt: Set<String>
    ) {
        val safeDesired = desiredSuspended.filter { it !in exempt }.toSet()
        val prev = prefs.timerSuspendedPackages()
        val guardHeld = prefs.guardSuspendedPackages()
        val toSuspend = safeDesired - prev
        val toUnsuspend = (prev - safeDesired) - guardHeld
        if (helper.isDeviceOwner) {
            if (toSuspend.isNotEmpty()) helper.setTimerSuspendedPackages(toSuspend, true)
            if (toUnsuspend.isNotEmpty()) helper.setTimerSuspendedPackages(toUnsuspend, false)
        }
        if (safeDesired != prev) {
            prefs.setTimerSuspendedPackages(safeDesired)
            Log.i(TAG, "Updated timer suspensions: +${toSuspend.size} -${toUnsuspend.size} (total=${safeDesired.size})")
        }
    }

    private fun maybeEmitWarning(
        context: Context,
        prefs: KioskPreferences,
        config: AppTimerPolicy.PolicyConfig,
        runtime: AppTimerPolicy.RuntimeState,
        packageName: String,
        eval: AppTimerPolicy.Evaluation,
        nowMs: Long
    ): AppTimerPolicy.RuntimeState {
        val rule = config.rules[packageName]
        val is1m = eval.warningLevel == AppTimerPolicy.WARNING_1M
        val allowed = if (is1m) rule?.warnAt1Min ?: true else rule?.warnAt5Min ?: true
        if (!allowed) return runtime

        val key = "${AppTimerPolicy.computeTimerDayKey(nowMs, config.resetHour)}:$packageName:${eval.warningLevel}"
        val sentSet = if (is1m) runtime.warningsSent1m else runtime.warningsSent5m
        if (key in sentSet) return runtime

        val label = resolveAppLabel(context, packageName)
        val minutesLeft = if (is1m) 1 else 5
        postWarningNotification(context, packageName, label, minutesLeft)
        prefs.appendAuditEvent("app_timer_warning", "Warned $label with ${minutesLeft}m remaining")

        return if (is1m) {
            runtime.copy(warningsSent1m = runtime.warningsSent1m + key)
        } else {
            runtime.copy(warningsSent5m = runtime.warningsSent5m + key)
        }
    }

    private fun postWarningNotification(context: Context, packageName: String, appLabel: String, minutesLeft: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.app_timer_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.app_timer_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
        val title = context.getString(R.string.app_timer_warning_title_fmt, appLabel, minutesLeft)
        val body = context.getString(R.string.app_timer_warning_body)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(packageName.hashCode() xor minutesLeft, notification)
        } catch (err: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted for app timer warning: ${err.message}")
        }
    }

    private fun recordTamperOnceForReason(prefs: KioskPreferences, type: String, detail: String) {
        val recent = prefs.auditEvents().firstOrNull { it.optString("type") == type }
        val now = System.currentTimeMillis()
        if (recent != null && now - recent.optLong("atMs", 0L) < 30 * 60_000L) return
        prefs.tamperWarningsCount += 1
        prefs.appendAuditEvent(type = type, detail = detail)
        prefs.logPolicy("Tamper Alert: $detail")
    }
}
