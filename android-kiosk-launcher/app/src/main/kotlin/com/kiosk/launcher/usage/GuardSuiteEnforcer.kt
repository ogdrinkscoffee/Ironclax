package com.kiosk.launcher.usage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.GuardSuitePolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.ui.BlockPopupActivity
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/**
 * Runtime coordinator for the Extended Protection Suite:
 * - Allowed App Schedules (stacking strictly with AppTimerEnforcer)
 * - Block Popup Screen dispatch (overlay / popup_card / silent_home)
 * - Focus Mode Profiles (schedule, quick preset, Wi-Fi SSID, GPS geofence, charging, bedtime)
 * - Daily open-count caps, emergency peek passes, earned time bank
 * - New-install quarantine approval queue
 * - Opt-in muted Focus notification digest (metadata only; never full message body)
 */
object GuardSuiteEnforcer {

    private const val TAG = "GuardSuiteEnforcer"
    private const val OPEN_DEBOUNCE_MS = 20_000L
    private const val MAX_DIGEST_ENTRIES = 40
    private const val MAX_EARNED_BALANCE = 240

    data class DigestEntry(
        val packageName: String,
        val appLabel: String,
        val atMs: Long
    )

    data class RuntimeState(
        val dayKey: String = "",
        val openCounts: Map<String, Int> = emptyMap(),
        val peekPassesUsedToday: Int = 0,
        val peekPassUntilByPkg: Map<String, Long> = emptyMap(),
        val earnedMinutesBalance: Int = 0,
        val earnedPassUntilByPkg: Map<String, Long> = emptyMap(),
        val quarantinedPackages: Set<String> = emptySet(),
        val mutedDigest: List<DigestEntry> = emptyList(),
        val lastOpenPkg: String = "",
        val lastOpenAtMs: Long = 0L
    )

    data class GateResult(
        val allowed: Boolean,
        val category: String = GuardSuitePolicy.CAT_FOCUS_AND_SCHEDULES,
        val reason: String = "",
        val resetLabel: String = "",
        val graceWarning: Boolean = false,
        val graceMinutesLeft: Int? = null,
        val showPeekOption: Boolean = false,
        val showEarnedOption: Boolean = false
    )

    fun rolloverRuntime(prefs: KioskPreferences, nowMs: Long = System.currentTimeMillis()): RuntimeState {
        val resetHour = prefs.appTimerPolicy().resetHour
        val today = AppTimerPolicy.computeTimerDayKey(nowMs, resetHour)
        val raw = prefs.guardSuiteRuntime()
        val livePeek = raw.peekPassUntilByPkg.filterValues { it > nowMs }
        val liveEarned = raw.earnedPassUntilByPkg.filterValues { it > nowMs }
        return if (raw.dayKey != today) {
            raw.copy(
                dayKey = today,
                openCounts = emptyMap(),
                peekPassesUsedToday = 0,
                peekPassUntilByPkg = livePeek,
                earnedPassUntilByPkg = liveEarned,
                lastOpenPkg = "",
                lastOpenAtMs = 0L
            ).also { prefs.saveGuardSuiteRuntime(it) }
        } else if (livePeek.size != raw.peekPassUntilByPkg.size || liveEarned.size != raw.earnedPassUntilByPkg.size) {
            raw.copy(
                peekPassUntilByPkg = livePeek,
                earnedPassUntilByPkg = liveEarned
            ).also { prefs.saveGuardSuiteRuntime(it) }
        } else {
            raw
        }
    }

    fun hasActiveTemporaryPass(runtime: RuntimeState, packageName: String, nowMs: Long): Boolean {
        val peekUntil = runtime.peekPassUntilByPkg[packageName] ?: 0L
        val earnedUntil = runtime.earnedPassUntilByPkg[packageName] ?: 0L
        return peekUntil > nowMs || earnedUntil > nowMs
    }

    fun resolveActiveFocus(context: Context, nowMs: Long = System.currentTimeMillis()): GuardSuitePolicy.FocusProfile? {
        val prefs = KioskPreferences(context)
        val config = prefs.focusProfilesPolicy()
        if (!config.enabled || config.profiles.isEmpty()) return null
        val wifiSsid = readCurrentWifiSsid(context)
        val loc = readLastKnownLocation(context)
        val charging = isDeviceCharging(context)
        val bedtime = isBedtimeWindow(nowMs)
        return GuardSuitePolicy.resolveActiveFocusProfile(
            config = config,
            nowMs = nowMs,
            currentWifiSsid = wifiSsid,
            latitude = loc?.first,
            longitude = loc?.second,
            isCharging = charging,
            isBedtime = bedtime
        )
    }

    fun evaluateAppGate(
        context: Context,
        packageName: String,
        recordOpen: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): GateResult {
        val prefs = KioskPreferences(context)
        if (!prefs.isKioskActiveNow(nowMs) || prefs.isAdminTemporarilyUnlocked()) {
            return GateResult(allowed = true)
        }
        val helper = DevicePolicyHelper(context)
        val exempt = AppTimerEnforcer.exemptPackages(context, helper)
        if (packageName in exempt) return GateResult(allowed = true)

        val shield = prefs.shieldSuitePolicy()
        var runtime = rolloverRuntime(prefs, nowMs)

        // 1. Quarantine new installs until admin approval
        if (shield.quarantineNewInstalls && packageName in runtime.quarantinedPackages) {
            return GateResult(
                allowed = false,
                category = GuardSuitePolicy.CAT_APPS_AND_TIMERS,
                reason = "New app awaiting admin approval",
                resetLabel = "Pending review",
                showPeekOption = false,
                showEarnedOption = false
            )
        }

        // 2. Active Focus Mode Profile allowlist
        val activeFocus = resolveActiveFocus(context, nowMs)
        if (activeFocus != null && packageName !in activeFocus.allowedPackages) {
            val resetText = if (prefs.focusProfilesPolicy().activeQuickProfileId == activeFocus.id &&
                prefs.focusProfilesPolicy().activeQuickUntilMs > nowMs
            ) {
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(prefs.focusProfilesPolicy().activeQuickUntilMs))
            } else {
                "End of ${activeFocus.name}"
            }
            val canPeek = !activeFocus.strictLock && shield.peekPassEnabled && runtime.peekPassesUsedToday < shield.peekPassPerDay
            return GateResult(
                allowed = false,
                category = GuardSuitePolicy.CAT_FOCUS_AND_SCHEDULES,
                reason = "Blocked by Focus profile: ${activeFocus.name}",
                resetLabel = resetText,
                showPeekOption = canPeek,
                showEarnedOption = false
            )
        }

        // Active emergency peek pass or redeemed earned time temporarily bypasses schedule/timer/open caps
        if (hasActiveTemporaryPass(runtime, packageName, nowMs)) {
            return GateResult(allowed = true)
        }

        // 3. Allowed App Schedule windows (stack strictly with daily timers)
        val timerConfig = prefs.appTimerPolicy()
        val groupIds = AppTimerPolicy.groupsForPackage(timerConfig, packageName).map { it.id }
        val schedEval = GuardSuitePolicy.evaluateAllowedSchedule(
            config = prefs.allowedSchedulePolicy(),
            packageName = packageName,
            groupIds = groupIds,
            nowMs = nowMs
        )
        if (!schedEval.allowed) {
            val canPeek = shield.peekPassEnabled && runtime.peekPassesUsedToday < shield.peekPassPerDay
            val canEarn = shield.earnTimeEnabled && runtime.earnedMinutesBalance > 0
            return GateResult(
                allowed = false,
                category = GuardSuitePolicy.CAT_FOCUS_AND_SCHEDULES,
                reason = "Outside allowed app schedule window",
                resetLabel = "Next allowed window",
                showPeekOption = canPeek,
                showEarnedOption = canEarn
            )
        }

        // 4. Daily open-count cap per app
        val openCap = shield.dailyOpenCaps[packageName] ?: 0
        val currentOpens = runtime.openCounts[packageName] ?: 0
        if (openCap > 0) {
            val isRepeatSameWindow = runtime.lastOpenPkg == packageName && (nowMs - runtime.lastOpenAtMs) < OPEN_DEBOUNCE_MS
            if (currentOpens >= openCap && !isRepeatSameWindow) {
                val resetEpoch = AppTimerPolicy.computeNextResetEpochMs(nowMs, timerConfig.resetHour)
                val canPeek = shield.peekPassEnabled && runtime.peekPassesUsedToday < shield.peekPassPerDay
                val canEarn = shield.earnTimeEnabled && runtime.earnedMinutesBalance > 0
                return GateResult(
                    allowed = false,
                    category = GuardSuitePolicy.CAT_APPS_AND_TIMERS,
                    reason = "Daily open limit reached ($currentOpens/$openCap)",
                    resetLabel = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(resetEpoch)),
                    showPeekOption = canPeek,
                    showEarnedOption = canEarn
                )
            }
            if (recordOpen && !isRepeatSameWindow) {
                val nextCounts = runtime.openCounts.toMutableMap()
                nextCounts[packageName] = currentOpens + 1
                runtime = runtime.copy(openCounts = nextCounts, lastOpenPkg = packageName, lastOpenAtMs = nowMs)
                prefs.saveGuardSuiteRuntime(runtime)
            }
        }

        return GateResult(
            allowed = true,
            graceWarning = schedEval.graceWarning,
            graceMinutesLeft = schedEval.minutesRemaining
        )
    }

    fun redeemPeekPass(context: Context, packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = KioskPreferences(context)
        val shield = prefs.shieldSuitePolicy()
        if (!shield.peekPassEnabled) return false
        val runtime = rolloverRuntime(prefs, nowMs)
        if (runtime.peekPassesUsedToday >= shield.peekPassPerDay) return false
        val until = nowMs + shield.peekPassMinutes.coerceIn(1, 30) * 60_000L
        val nextMap = runtime.peekPassUntilByPkg.toMutableMap().apply { put(packageName, until) }
        prefs.saveGuardSuiteRuntime(
            runtime.copy(
                peekPassesUsedToday = runtime.peekPassesUsedToday + 1,
                peekPassUntilByPkg = nextMap
            )
        )
        unsuspendIfOwned(context, prefs, packageName)
        prefs.appendAuditEvent("peek_pass_used", "Emergency peek pass (${shield.peekPassMinutes}m) granted for $packageName")
        return true
    }

    fun redeemEarnedMinutes(
        context: Context,
        packageName: String,
        minutes: Int = 5,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val prefs = KioskPreferences(context)
        val shield = prefs.shieldSuitePolicy()
        if (!shield.earnTimeEnabled) return false
        val runtime = rolloverRuntime(prefs, nowMs)
        val spend = minutes.coerceIn(1, 30)
        if (runtime.earnedMinutesBalance < spend) return false
        val until = nowMs + spend * 60_000L
        val nextMap = runtime.earnedPassUntilByPkg.toMutableMap().apply { put(packageName, until) }
        prefs.saveGuardSuiteRuntime(
            runtime.copy(
                earnedMinutesBalance = runtime.earnedMinutesBalance - spend,
                earnedPassUntilByPkg = nextMap
            )
        )
        unsuspendIfOwned(context, prefs, packageName)
        prefs.appendAuditEvent("earned_time_spent", "Spent ${spend}m earned time for $packageName")
        return true
    }

    fun creditFocusEarnedMinutes(context: Context, completedFocusMinutes: Int) {
        val prefs = KioskPreferences(context)
        val shield = prefs.shieldSuitePolicy()
        val earned = GuardSuitePolicy.calculateEarnedMinutes(shield, completedHabits = 0, focusMinutes = completedFocusMinutes)
        if (earned <= 0) return
        val runtime = rolloverRuntime(prefs)
        val nextBalance = (runtime.earnedMinutesBalance + earned).coerceAtMost(MAX_EARNED_BALANCE)
        prefs.saveGuardSuiteRuntime(runtime.copy(earnedMinutesBalance = nextBalance))
        prefs.appendAuditEvent("earned_time_credit", "Earned ${earned}m from ${completedFocusMinutes}m Focus session")
    }

    fun creditHabitEarnedMinutes(context: Context, completedHabits: Int = 1) {
        val prefs = KioskPreferences(context)
        val shield = prefs.shieldSuitePolicy()
        val earned = GuardSuitePolicy.calculateEarnedMinutes(shield, completedHabits = completedHabits, focusMinutes = 0)
        if (earned <= 0) return
        val runtime = rolloverRuntime(prefs)
        val nextBalance = (runtime.earnedMinutesBalance + earned).coerceAtMost(MAX_EARNED_BALANCE)
        prefs.saveGuardSuiteRuntime(runtime.copy(earnedMinutesBalance = nextBalance))
    }

    fun quarantineNewPackageIfEnabled(context: Context, packageName: String) {
        val prefs = KioskPreferences(context)
        if (!prefs.shieldSuitePolicy().quarantineNewInstalls) return
        if (packageName == context.packageName) return
        val helper = DevicePolicyHelper(context)
        if (packageName in AppTimerEnforcer.exemptPackages(context, helper)) return
        val runtime = prefs.guardSuiteRuntime()
        if (packageName in runtime.quarantinedPackages) return
        prefs.saveGuardSuiteRuntime(runtime.copy(quarantinedPackages = runtime.quarantinedPackages + packageName))
        if (helper.isDeviceOwner) {
            helper.setTimerSuspendedPackages(setOf(packageName), true)
            prefs.setGuardSuspendedPackages(prefs.guardSuspendedPackages() + packageName)
        }
        prefs.appendAuditEvent("new_app_quarantined", "Quarantined newly installed app $packageName until admin approval")
        if (prefs.shieldSuitePolicy().partnerEnabled && prefs.shieldSuitePolicy().instantTamperAlerts) {
            prefs.tamperWarningsCount += 1
        }
    }

    fun approveQuarantinedPackage(context: Context, packageName: String) {
        val prefs = KioskPreferences(context)
        val runtime = prefs.guardSuiteRuntime()
        if (packageName !in runtime.quarantinedPackages) return
        prefs.saveGuardSuiteRuntime(runtime.copy(quarantinedPackages = runtime.quarantinedPackages - packageName))
        unsuspendIfOwned(context, prefs, packageName)
        prefs.appendAuditEvent("new_app_approved", "Approved quarantined app $packageName")
    }

    fun recordMutedNotification(context: Context, packageName: String, appLabel: String, nowMs: Long = System.currentTimeMillis()) {
        val prefs = KioskPreferences(context)
        val shield = prefs.shieldSuitePolicy()
        if (!shield.digestEnabled) return
        val runtime = prefs.guardSuiteRuntime()
        val entry = DigestEntry(packageName = packageName.take(160), appLabel = appLabel.take(60), atMs = nowMs)
        val next = (listOf(entry) + runtime.mutedDigest).take(MAX_DIGEST_ENTRIES)
        prefs.saveGuardSuiteRuntime(runtime.copy(mutedDigest = next))
    }

    fun clearMutedDigest(context: Context) {
        val prefs = KioskPreferences(context)
        prefs.saveGuardSuiteRuntime(prefs.guardSuiteRuntime().copy(mutedDigest = emptyList()))
    }

    /**
     * Unified dispatcher for the configurable Block Popup Screen option.
     * Returns true if a visible overlay/popup card was launched; false if silent Home bounce applies.
     */
    fun dispatchBlockScreen(
        context: Context,
        packageName: String,
        category: String,
        reason: String,
        resetLabel: String = "",
        showPeekOption: Boolean = false,
        showEarnedOption: Boolean = false,
        suspendApp: Boolean = false
    ): Boolean {
        val prefs = KioskPreferences(context)
        val blockConfig = prefs.blockScreenPolicy()
        val nowMs = System.currentTimeMillis()
        prefs.recordBlockedEvent(nowMs)
        prefs.appendAuditEvent("guard_block", "[$category] $reason ($packageName)")
        if (suspendApp && packageName.isNotBlank()) {
            val helper = DevicePolicyHelper(context)
            val exempt = AppTimerEnforcer.exemptPackages(context, helper)
            if (helper.isDeviceOwner && packageName !in exempt) {
                helper.setTimerSuspendedPackages(setOf(packageName), true)
                prefs.setGuardSuspendedPackages(prefs.guardSuspendedPackages() + packageName)
            }
        }
        if (blockConfig.mode == GuardSuitePolicy.MODE_SILENT_HOME || !blockConfig.isCategoryEnabled(category)) {
            return false
        }
        BlockPopupActivity.launch(
            context = context,
            packageName = packageName,
            reason = reason,
            resetLabel = resetLabel,
            popupCardMode = blockConfig.mode == GuardSuitePolicy.MODE_POPUP_CARD,
            showPeekOption = showPeekOption,
            showEarnedOption = showEarnedOption
        )
        return true
    }

    fun formatPartnerReport(context: Context): String {
        val prefs = KioskPreferences(context)
        val shield = prefs.shieldSuitePolicy()
        val packs = buildList {
            if (shield.packAdult) add("Adult")
            if (shield.packGambling) add("Gambling")
            if (shield.packSocialVideo) add("Social & Video")
            if (shield.packGamingShoppingNewsDating) add("Gaming/Shopping/News/Dating")
        }
        return GuardSuitePolicy.formatPartnerSummary(
            deviceLabel = android.os.Build.MODEL.orEmpty().ifBlank { "Android device" },
            streakDays = prefs.streak,
            blockedToday = prefs.todayBlockedEvents(),
            tamperWarnings = prefs.tamperWarningsCount,
            activeFocusName = resolveActiveFocus(context)?.name,
            enabledPacks = packs
        )
    }

    fun isSettingsGuardPageBlocked(className: String, visibleText: String): Boolean {
        val cls = className.lowercase()
        val classHints = listOf(
            "accessibilitysettings",
            "installedappdetails",
            "deviceadminadd",
            "usageaccess",
            "manageapplications",
            "appinfodashboard",
            "toggleaccessibility"
        )
        if (classHints.any { cls.contains(it) }) return true
        // Only inspect visibleText when no Activity className is available (strict caller fallback).
        if (cls.isNotBlank() || visibleText.isBlank()) return false
        val txt = visibleText.lowercase()
        return txt.contains("device admin apps") || txt.contains("usage access")
    }

    fun isPrivateTabHint(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("incognito") ||
            lower.contains("new private tab") ||
            lower.contains("private browsing") ||
            lower.contains("inprivate") ||
            lower.contains("you've gone incognito")
    }

    fun runtimeToJson(state: RuntimeState): String {
        val obj = JSONObject()
        obj.put("dayKey", state.dayKey)
        obj.put("openCounts", JSONObject(state.openCounts))
        obj.put("peekPassesUsedToday", state.peekPassesUsedToday)
        obj.put("peekPassUntilByPkg", JSONObject(state.peekPassUntilByPkg))
        obj.put("earnedMinutesBalance", state.earnedMinutesBalance)
        obj.put("earnedPassUntilByPkg", JSONObject(state.earnedPassUntilByPkg))
        obj.put("quarantinedPackages", JSONArray(state.quarantinedPackages.toList()))
        obj.put("mutedDigest", JSONArray().apply {
            state.mutedDigest.take(MAX_DIGEST_ENTRIES).forEach { e ->
                put(JSONObject().apply {
                    put("pkg", e.packageName)
                    put("appLabel", e.appLabel)
                    put("atMs", e.atMs)
                })
            }
        })
        obj.put("lastOpenPkg", state.lastOpenPkg)
        obj.put("lastOpenAtMs", state.lastOpenAtMs)
        return obj.toString()
    }

    fun runtimeFromJson(json: String?): RuntimeState {
        if (json.isNullOrBlank()) return RuntimeState()
        return try {
            val obj = JSONObject(json)
            val openMap = linkedMapOf<String, Int>()
            obj.optJSONObject("openCounts")?.let { m ->
                val keys = m.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    openMap[k] = m.optInt(k, 0).coerceAtLeast(0)
                }
            }
            val peekMap = linkedMapOf<String, Long>()
            obj.optJSONObject("peekPassUntilByPkg")?.let { m ->
                val keys = m.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    peekMap[k] = m.optLong(k, 0L).coerceAtLeast(0L)
                }
            }
            val earnedMap = linkedMapOf<String, Long>()
            obj.optJSONObject("earnedPassUntilByPkg")?.let { m ->
                val keys = m.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    earnedMap[k] = m.optLong(k, 0L).coerceAtLeast(0L)
                }
            }
            val quarantined = linkedSetOf<String>()
            obj.optJSONArray("quarantinedPackages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) quarantined.add(s)
                }
            }
            val digest = mutableListOf<DigestEntry>()
            obj.optJSONArray("mutedDigest")?.let { arr ->
                for (i in 0 until arr.length().coerceAtMost(MAX_DIGEST_ENTRIES)) {
                    val d = arr.optJSONObject(i) ?: continue
                    val pkg = d.optString("pkg").trim()
                    if (pkg.isNotEmpty()) {
                        digest.add(
                            DigestEntry(
                                packageName = pkg,
                                appLabel = d.optString("appLabel", pkg),
                                atMs = d.optLong("atMs", 0L)
                            )
                        )
                    }
                }
            }
            RuntimeState(
                dayKey = obj.optString("dayKey", ""),
                openCounts = openMap,
                peekPassesUsedToday = obj.optInt("peekPassesUsedToday", 0).coerceAtLeast(0),
                peekPassUntilByPkg = peekMap,
                earnedMinutesBalance = obj.optInt("earnedMinutesBalance", 0).coerceIn(0, MAX_EARNED_BALANCE),
                earnedPassUntilByPkg = earnedMap,
                quarantinedPackages = quarantined,
                mutedDigest = digest,
                lastOpenPkg = obj.optString("lastOpenPkg", ""),
                lastOpenAtMs = obj.optLong("lastOpenAtMs", 0L).coerceAtLeast(0L)
            )
        } catch (err: Exception) {
            Log.w(TAG, "Failed parsing guard suite runtime JSON: ${err.message}")
            RuntimeState()
        }
    }

    private fun unsuspendIfOwned(context: Context, prefs: KioskPreferences, packageName: String) {
        val guardPrev = prefs.guardSuspendedPackages()
        if (packageName in guardPrev) {
            prefs.setGuardSuspendedPackages(guardPrev - packageName)
        }
        val stillHeldByTimer = packageName in prefs.timerSuspendedPackages()
        if (!stillHeldByTimer) {
            val helper = DevicePolicyHelper(context)
            if (helper.isDeviceOwner) {
                helper.setTimerSuspendedPackages(setOf(packageName), false)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readCurrentWifiSsid(context: Context): String? {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
            val raw = wm.connectionInfo?.ssid?.trim()?.removeSurrounding("\"") ?: return null
            if (raw.isEmpty() || raw == "<unknown ssid>") null else raw
        } catch (err: Exception) {
            Log.d(TAG, "Unable to read current Wi-Fi SSID: ${err.message}")
            null
        }
    }

    private fun readLastKnownLocation(context: Context): Pair<Double, Double>? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val loc = if (hasFine) {
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            } else {
                lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }
            if (loc != null) loc.latitude to loc.longitude else null
        } catch (err: Exception) {
            Log.d(TAG, "Unable to read last known location: ${err.message}")
            null
        }
    }

    private fun isDeviceCharging(context: Context): Boolean {
        return try {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
            val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        } catch (err: Exception) {
            Log.d(TAG, "Unable to inspect battery state: ${err.message}")
            false
        }
    }

    private fun isBedtimeWindow(nowMs: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 6
    }
}
