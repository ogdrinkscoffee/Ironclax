package com.kiosk.launcher.admin

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Pure policy engine for Allowed App Timers & Integrity Guardrails.
 *
 * Mirrors TypeScript `src/utils/appTimerEngine.ts` with zero UI/Context coupling
 * so every rule (weekday/weekend splits, continuous session caps with breaks,
 * shared app group budgets, 5m/1m warnings, custom daily reset hour, monotonic
 * clock rollback, fail-closed permission checks, and release-friction loosening
 * gates) is deterministically unit-testable off-device.
 */
object AppTimerPolicy {

    const val MAX_RULES = 100
    const val MAX_GROUPS = 20
    const val MAX_APPS_PER_GROUP = 40
    const val MAX_DAILY_MINUTES = 1440
    const val MAX_SESSION_CAP_MINUTES = 240
    const val MAX_BREAK_COOLDOWN_MINUTES = 240

    const val WARN_5M_SECONDS = 300
    const val WARN_1M_SECONDS = 60

    const val REASON_NONE = "none"
    const val REASON_DAILY_LIMIT = "daily_limit"
    const val REASON_GROUP_LIMIT = "group_limit"
    const val REASON_SESSION_BREAK = "session_break"
    const val REASON_GROUP_BREAK = "group_break"
    const val REASON_MISSING_USAGE_STATS = "missing_usage_stats"
    const val REASON_MISSING_ACCESSIBILITY = "missing_accessibility"
    const val REASON_CLOCK_TAMPER = "clock_tamper"

    const val WARNING_NONE = "none"
    const val WARNING_5M = "5m"
    const val WARNING_1M = "1m"

    private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9._-]{2,160}$")

    data class Rule(
        val enabled: Boolean = true,
        val weekdayLimitMinutes: Int = 0,
        val weekendLimitMinutes: Int = 0,
        val sessionCapMinutes: Int = 0,
        val breakCooldownMinutes: Int = 0,
        val warnAt5Min: Boolean = true,
        val warnAt1Min: Boolean = true
    ) {
        fun hasActiveConstraint(): Boolean =
            enabled && (weekdayLimitMinutes > 0 || weekendLimitMinutes > 0 || sessionCapMinutes > 0)
    }

    data class Group(
        val id: String,
        val name: String,
        val packages: List<String>,
        val weekdayLimitMinutes: Int = 0,
        val weekendLimitMinutes: Int = 0,
        val sessionCapMinutes: Int = 0,
        val breakCooldownMinutes: Int = 0
    ) {
        fun hasActiveConstraint(): Boolean =
            packages.isNotEmpty() && (weekdayLimitMinutes > 0 || weekendLimitMinutes > 0 || sessionCapMinutes > 0)
    }

    data class IntegrityConfig(
        val failClosedWithoutUsageStats: Boolean = true,
        val failClosedWithoutAccessibility: Boolean = true,
        val enforceReleaseFriction: Boolean = true,
        val resuspendOnUpdateAndBoot: Boolean = true
    )

    data class PolicyConfig(
        val resetHour: Int = 0,
        val rules: Map<String, Rule> = emptyMap(),
        val groups: List<Group> = emptyList(),
        val integrity: IntegrityConfig = IntegrityConfig()
    )

    data class RuntimeState(
        val dayKey: String,
        val dailyUsageSeconds: Map<String, Int> = emptyMap(),
        val sessionUsageSeconds: Map<String, Int> = emptyMap(),
        val groupSessionUsageSeconds: Map<String, Int> = emptyMap(),
        val breakUntilWallMs: Map<String, Long> = emptyMap(),
        val groupBreakUntilWallMs: Map<String, Long> = emptyMap(),
        val warningsSent5m: Set<String> = emptySet(),
        val warningsSent1m: Set<String> = emptySet(),
        val clockTamperActive: Boolean = false
    )

    data class Evaluation(
        val packageName: String,
        val hasTimer: Boolean,
        val exempt: Boolean,
        val blocked: Boolean,
        val shouldSuspend: Boolean,
        val reason: String,
        val remainingSeconds: Int,
        val dailyUsedSeconds: Int,
        val dailyLimitSeconds: Int,
        val sessionUsedSeconds: Int,
        val sessionCapSeconds: Int,
        val breakRemainingSeconds: Int,
        val resetAtMs: Long,
        val groupId: String?,
        val groupName: String?,
        val groupUsedSeconds: Int,
        val groupLimitSeconds: Int,
        val warningLevel: String
    )

    data class EditTransition(
        val allowedImmediately: Boolean,
        val requiresReleaseGate: Boolean,
        val looseningReasons: List<String>
    )

    fun computeTimerDayKey(nowMs: Long, resetHour: Int = 0): String {
        val safeReset = resetHour.coerceIn(0, 23)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs - safeReset * 3_600_000L
        }
        return String.format(
            java.util.Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun isWeekendTimerDay(nowMs: Long, resetHour: Int = 0): Boolean {
        val safeReset = resetHour.coerceIn(0, 23)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs - safeReset * 3_600_000L
        }
        val day = cal.get(Calendar.DAY_OF_WEEK)
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY
    }

    fun computeNextResetEpochMs(nowMs: Long, resetHour: Int = 0): Long {
        val safeReset = resetHour.coerceIn(0, 23)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, safeReset)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMs) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.set(Calendar.HOUR_OF_DAY, safeReset)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun effectiveDailyLimitMinutes(rule: Rule, nowMs: Long, resetHour: Int = 0): Int =
        if (isWeekendTimerDay(nowMs, resetHour)) rule.weekendLimitMinutes.coerceAtLeast(0)
        else rule.weekdayLimitMinutes.coerceAtLeast(0)

    fun effectiveGroupDailyLimitMinutes(group: Group, nowMs: Long, resetHour: Int = 0): Int =
        if (isWeekendTimerDay(nowMs, resetHour)) group.weekendLimitMinutes.coerceAtLeast(0)
        else group.weekdayLimitMinutes.coerceAtLeast(0)

    fun deriveLegacyLimits(config: PolicyConfig, nowMs: Long): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        for ((pkg, rule) in config.rules) {
            if (!rule.enabled) continue
            val mins = effectiveDailyLimitMinutes(rule, nowMs, config.resetHour)
            if (mins > 0) out[pkg] = mins
        }
        return out
    }

    fun groupsForPackage(config: PolicyConfig, packageName: String): List<Group> =
        config.groups.filter { it.hasActiveConstraint() && packageName in it.packages }

    fun allTimedPackages(config: PolicyConfig): Set<String> {
        val out = linkedSetOf<String>()
        for ((pkg, rule) in config.rules) {
            if (rule.hasActiveConstraint()) out.add(pkg)
        }
        for (group in config.groups) {
            if (group.hasActiveConstraint()) out.addAll(group.packages)
        }
        return out
    }

    fun isPackageTimed(config: PolicyConfig, packageName: String): Boolean =
        config.rules[packageName]?.hasActiveConstraint() == true || groupsForPackage(config, packageName).isNotEmpty()

    fun rolloverIfNeeded(runtime: RuntimeState, nowMs: Long, resetHour: Int): RuntimeState {
        val currentKey = computeTimerDayKey(nowMs, resetHour)
        if (runtime.dayKey == currentKey) return runtime
        return RuntimeState(
            dayKey = currentKey,
            clockTamperActive = runtime.clockTamperActive
        )
    }

    fun evaluate(
        config: PolicyConfig,
        runtime: RuntimeState,
        packageName: String,
        nowMs: Long,
        exemptPackages: Set<String> = emptySet(),
        usageStatsGranted: Boolean = true,
        accessibilityEnabled: Boolean = true
    ): Evaluation {
        val resetAtMs = computeNextResetEpochMs(nowMs, config.resetHour)
        val exempt = packageName in exemptPackages
        val rule = config.rules[packageName]
        val ruleActive = rule?.hasActiveConstraint() == true
        val activeGroups = groupsForPackage(config, packageName)
        val hasTimer = ruleActive || activeGroups.isNotEmpty()

        val dailyUsed = (runtime.dailyUsageSeconds[packageName] ?: 0).coerceAtLeast(0)
        val dailyLimit = if (ruleActive) effectiveDailyLimitMinutes(rule!!, nowMs, config.resetHour) * 60 else 0
        val sessionUsed = (runtime.sessionUsageSeconds[packageName] ?: 0).coerceAtLeast(0)
        val sessionCap = if (ruleActive) (rule!!.sessionCapMinutes * 60).coerceAtLeast(0) else 0

        if (exempt || !hasTimer) {
            return Evaluation(
                packageName = packageName,
                hasTimer = hasTimer,
                exempt = exempt,
                blocked = false,
                shouldSuspend = false,
                reason = REASON_NONE,
                remainingSeconds = Int.MAX_VALUE,
                dailyUsedSeconds = dailyUsed,
                dailyLimitSeconds = dailyLimit,
                sessionUsedSeconds = sessionUsed,
                sessionCapSeconds = sessionCap,
                breakRemainingSeconds = 0,
                resetAtMs = resetAtMs,
                groupId = activeGroups.firstOrNull()?.id,
                groupName = activeGroups.firstOrNull()?.name,
                groupUsedSeconds = 0,
                groupLimitSeconds = 0,
                warningLevel = WARNING_NONE
            )
        }

        fun failClosed(reason: String) = Evaluation(
            packageName = packageName,
            hasTimer = true,
            exempt = false,
            blocked = true,
            shouldSuspend = true,
            reason = reason,
            remainingSeconds = 0,
            dailyUsedSeconds = dailyUsed,
            dailyLimitSeconds = dailyLimit,
            sessionUsedSeconds = sessionUsed,
            sessionCapSeconds = sessionCap,
            breakRemainingSeconds = 0,
            resetAtMs = resetAtMs,
            groupId = activeGroups.firstOrNull()?.id,
            groupName = activeGroups.firstOrNull()?.name,
            groupUsedSeconds = 0,
            groupLimitSeconds = 0,
            warningLevel = WARNING_NONE
        )

        if (runtime.clockTamperActive) return failClosed(REASON_CLOCK_TAMPER)
        if (config.integrity.failClosedWithoutUsageStats && !usageStatsGranted) return failClosed(REASON_MISSING_USAGE_STATS)
        if (config.integrity.failClosedWithoutAccessibility && !accessibilityEnabled) return failClosed(REASON_MISSING_ACCESSIBILITY)

        var minRemaining = Int.MAX_VALUE
        var blockReason = REASON_NONE
        var breakRemaining = 0
        var groupId = activeGroups.firstOrNull()?.id
        var groupName = activeGroups.firstOrNull()?.name
        var groupUsed = 0
        var groupLimit = 0

        val appBreakUntil = runtime.breakUntilWallMs[packageName] ?: 0L
        if (appBreakUntil > nowMs) {
            breakRemaining = ((appBreakUntil - nowMs + 999L) / 1000L).toInt()
            blockReason = REASON_SESSION_BREAK
            minRemaining = 0
        }

        for (g in activeGroups) {
            val gBreakUntil = runtime.groupBreakUntilWallMs[g.id] ?: 0L
            if (gBreakUntil > nowMs) {
                val rem = ((gBreakUntil - nowMs + 999L) / 1000L).toInt()
                if (rem > breakRemaining) breakRemaining = rem
                if (blockReason == REASON_NONE || blockReason == REASON_SESSION_BREAK) {
                    blockReason = REASON_GROUP_BREAK
                    groupId = g.id
                    groupName = g.name
                }
                minRemaining = 0
            }
        }

        if (ruleActive && dailyLimit > 0) {
            val rem = (dailyLimit - dailyUsed).coerceAtLeast(0)
            if (rem == 0) {
                blockReason = REASON_DAILY_LIMIT
                minRemaining = 0
            } else {
                minRemaining = minOf(minRemaining, rem)
            }
        }

        for (g in activeGroups) {
            val gLimitSec = effectiveGroupDailyLimitMinutes(g, nowMs, config.resetHour) * 60
            val gUsedSec = g.packages.sumOf { (runtime.dailyUsageSeconds[it] ?: 0).coerceAtLeast(0) }
            if (g.id == groupId || groupLimit == 0) {
                groupUsed = gUsedSec
                groupLimit = gLimitSec
            }
            if (gLimitSec > 0) {
                val gRem = (gLimitSec - gUsedSec).coerceAtLeast(0)
                if (gRem == 0 && blockReason != REASON_DAILY_LIMIT) {
                    blockReason = REASON_GROUP_LIMIT
                    groupId = g.id
                    groupName = g.name
                    groupUsed = gUsedSec
                    groupLimit = gLimitSec
                    minRemaining = 0
                } else {
                    minRemaining = minOf(minRemaining, gRem)
                }
            }
        }

        if (ruleActive && sessionCap > 0) {
            val sessRem = (sessionCap - sessionUsed).coerceAtLeast(0)
            minRemaining = minOf(minRemaining, sessRem)
            if (sessRem == 0 && blockReason == REASON_NONE) {
                blockReason = REASON_SESSION_BREAK
                breakRemaining = maxOf(1, (rule!!.breakCooldownMinutes.takeIf { it > 0 } ?: 1)) * 60
            }
        }

        for (g in activeGroups) {
            if (g.sessionCapMinutes > 0) {
                val gCap = g.sessionCapMinutes * 60
                val gSessUsed = (runtime.groupSessionUsageSeconds[g.id] ?: 0).coerceAtLeast(0)
                val gRem = (gCap - gSessUsed).coerceAtLeast(0)
                minRemaining = minOf(minRemaining, gRem)
                if (gRem == 0 && blockReason == REASON_NONE) {
                    blockReason = REASON_GROUP_BREAK
                    groupId = g.id
                    groupName = g.name
                    breakRemaining = maxOf(1, (g.breakCooldownMinutes.takeIf { it > 0 } ?: 1)) * 60
                }
            }
        }

        val blocked = blockReason != REASON_NONE
        var warningLevel = WARNING_NONE
        if (!blocked && minRemaining < Int.MAX_VALUE && minRemaining > 0) {
            val allow5 = !ruleActive || rule!!.warnAt5Min
            val allow1 = !ruleActive || rule!!.warnAt1Min
            warningLevel = when {
                allow1 && minRemaining <= WARN_1M_SECONDS -> WARNING_1M
                allow5 && minRemaining <= WARN_5M_SECONDS -> WARNING_5M
                else -> WARNING_NONE
            }
        }

        return Evaluation(
            packageName = packageName,
            hasTimer = true,
            exempt = false,
            blocked = blocked,
            shouldSuspend = blocked,
            reason = blockReason,
            remainingSeconds = if (blocked) 0 else if (minRemaining == Int.MAX_VALUE) 0 else minRemaining,
            dailyUsedSeconds = dailyUsed,
            dailyLimitSeconds = dailyLimit,
            sessionUsedSeconds = sessionUsed,
            sessionCapSeconds = sessionCap,
            breakRemainingSeconds = breakRemaining,
            resetAtMs = resetAtMs,
            groupId = groupId,
            groupName = groupName,
            groupUsedSeconds = groupUsed,
            groupLimitSeconds = groupLimit,
            warningLevel = warningLevel
        )
    }

    fun decideEditTransition(
        prev: PolicyConfig,
        next: PolicyConfig,
        kioskActive: Boolean,
        frictionActive: Boolean
    ): EditTransition {
        if (!kioskActive || !frictionActive || !prev.integrity.enforceReleaseFriction) {
            return EditTransition(allowedImmediately = true, requiresReleaseGate = false, looseningReasons = emptyList())
        }
        val reasons = mutableListOf<String>()
        if (next.resetHour != prev.resetHour) reasons.add("reset_hour_changed")
        if (prev.integrity.failClosedWithoutUsageStats && !next.integrity.failClosedWithoutUsageStats) reasons.add("usage_stats_guard_disabled")
        if (prev.integrity.failClosedWithoutAccessibility && !next.integrity.failClosedWithoutAccessibility) reasons.add("accessibility_guard_disabled")
        if (prev.integrity.enforceReleaseFriction && !next.integrity.enforceReleaseFriction) reasons.add("release_friction_guard_disabled")
        if (prev.integrity.resuspendOnUpdateAndBoot && !next.integrity.resuspendOnUpdateAndBoot) reasons.add("resuspend_guard_disabled")

        for ((pkg, pr) in prev.rules) {
            if (!pr.hasActiveConstraint()) continue
            val nr = next.rules[pkg]
            if (nr == null || !nr.enabled) {
                reasons.add("rule_removed:$pkg")
                continue
            }
            if (pr.weekdayLimitMinutes > 0 && (nr.weekdayLimitMinutes == 0 || nr.weekdayLimitMinutes > pr.weekdayLimitMinutes)) {
                reasons.add("weekday_limit_raised:$pkg")
            }
            if (pr.weekendLimitMinutes > 0 && (nr.weekendLimitMinutes == 0 || nr.weekendLimitMinutes > pr.weekendLimitMinutes)) {
                reasons.add("weekend_limit_raised:$pkg")
            }
            if (pr.sessionCapMinutes > 0 && (nr.sessionCapMinutes == 0 || nr.sessionCapMinutes > pr.sessionCapMinutes)) {
                reasons.add("session_cap_raised:$pkg")
            }
            if (pr.breakCooldownMinutes > 0 && nr.breakCooldownMinutes < pr.breakCooldownMinutes) {
                reasons.add("break_shortened:$pkg")
            }
        }

        for (pg in prev.groups) {
            if (!pg.hasActiveConstraint()) continue
            val ng = next.groups.firstOrNull { it.id == pg.id }
            if (ng == null) {
                reasons.add("group_removed:${pg.name}")
                continue
            }
            if (pg.packages.any { it !in ng.packages }) reasons.add("group_app_removed:${pg.name}")
            if (pg.weekdayLimitMinutes > 0 && (ng.weekdayLimitMinutes == 0 || ng.weekdayLimitMinutes > pg.weekdayLimitMinutes)) {
                reasons.add("group_weekday_raised:${pg.name}")
            }
            if (pg.weekendLimitMinutes > 0 && (ng.weekendLimitMinutes == 0 || ng.weekendLimitMinutes > pg.weekendLimitMinutes)) {
                reasons.add("group_weekend_raised:${pg.name}")
            }
            if (pg.sessionCapMinutes > 0 && (ng.sessionCapMinutes == 0 || ng.sessionCapMinutes > pg.sessionCapMinutes)) {
                reasons.add("group_session_raised:${pg.name}")
            }
            if (pg.breakCooldownMinutes > 0 && ng.breakCooldownMinutes < pg.breakCooldownMinutes) {
                reasons.add("group_break_shortened:${pg.name}")
            }
        }

        return if (reasons.isNotEmpty()) {
            EditTransition(allowedImmediately = false, requiresReleaseGate = true, looseningReasons = reasons)
        } else {
            EditTransition(allowedImmediately = true, requiresReleaseGate = false, looseningReasons = emptyList())
        }
    }

    fun formatRemainingCompact(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        if (safe == 0) return "0m"
        if (safe < 60) return "${safe}s"
        val totalMins = (safe + 59) / 60
        val h = totalMins / 60
        val m = totalMins % 60
        return when {
            h == 0 -> "${m}m"
            m == 0 -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun formatResetHour(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        return when {
            h == 0 -> "12:00 AM"
            h == 12 -> "12:00 PM"
            h < 12 -> "$h:00 AM"
            else -> "${h - 12}:00 PM"
        }
    }

    fun sanitizePackageId(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return if (PACKAGE_REGEX.matches(trimmed)) trimmed else null
    }

    fun policyFromJson(json: String?): PolicyConfig {
        if (json.isNullOrBlank()) return PolicyConfig()
        return runCatching { policyFromMap(jsonObjectToMap(JSONObject(json))) }.getOrDefault(PolicyConfig())
    }

    fun policyToJson(config: PolicyConfig): String = JSONObject(policyToMap(config)).toString()

    fun policyToMap(config: PolicyConfig): Map<String, Any> {
        val rulesMap = linkedMapOf<String, Any>()
        var count = 0
        for ((pkg, rule) in config.rules) {
            if (count >= MAX_RULES) break
            val cleanPkg = sanitizePackageId(pkg) ?: continue
            rulesMap[cleanPkg] = linkedMapOf(
                "enabled" to rule.enabled,
                "weekdayLimitMinutes" to rule.weekdayLimitMinutes.coerceIn(0, MAX_DAILY_MINUTES),
                "weekendLimitMinutes" to rule.weekendLimitMinutes.coerceIn(0, MAX_DAILY_MINUTES),
                "sessionCapMinutes" to rule.sessionCapMinutes.coerceIn(0, MAX_SESSION_CAP_MINUTES),
                "breakCooldownMinutes" to rule.breakCooldownMinutes.coerceIn(0, MAX_BREAK_COOLDOWN_MINUTES),
                "warnAt5Min" to rule.warnAt5Min,
                "warnAt1Min" to rule.warnAt1Min
            )
            count += 1
        }
        val groupsList = config.groups.take(MAX_GROUPS).map { g ->
            linkedMapOf(
                "id" to g.id.take(64),
                "name" to g.name.take(40),
                "packages" to g.packages.mapNotNull(::sanitizePackageId).distinct().take(MAX_APPS_PER_GROUP),
                "weekdayLimitMinutes" to g.weekdayLimitMinutes.coerceIn(0, MAX_DAILY_MINUTES),
                "weekendLimitMinutes" to g.weekendLimitMinutes.coerceIn(0, MAX_DAILY_MINUTES),
                "sessionCapMinutes" to g.sessionCapMinutes.coerceIn(0, MAX_SESSION_CAP_MINUTES),
                "breakCooldownMinutes" to g.breakCooldownMinutes.coerceIn(0, MAX_BREAK_COOLDOWN_MINUTES)
            )
        }
        return linkedMapOf(
            "resetHour" to config.resetHour.coerceIn(0, 23),
            "rules" to rulesMap,
            "groups" to groupsList,
            "integrity" to linkedMapOf(
                "failClosedWithoutUsageStats" to config.integrity.failClosedWithoutUsageStats,
                "failClosedWithoutAccessibility" to config.integrity.failClosedWithoutAccessibility,
                "enforceReleaseFriction" to config.integrity.enforceReleaseFriction,
                "resuspendOnUpdateAndBoot" to config.integrity.resuspendOnUpdateAndBoot
            )
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun policyFromMap(raw: Map<String, Any?>?): PolicyConfig {
        if (raw == null) return PolicyConfig()
        val resetHour = ((raw["resetHour"] as? Number)?.toInt() ?: 0).coerceIn(0, 23)
        val rulesRaw = raw["rules"] as? Map<String, Any?> ?: emptyMap()
        val rules = linkedMapOf<String, Rule>()
        for ((k, v) in rulesRaw) {
            if (rules.size >= MAX_RULES) break
            val pkg = sanitizePackageId(k) ?: continue
            val m = v as? Map<String, Any?> ?: continue
            val sess = ((m["sessionCapMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_SESSION_CAP_MINUTES)
            val brkDefault = if (sess > 0) 10 else 0
            rules[pkg] = Rule(
                enabled = (m["enabled"] as? Boolean) ?: true,
                weekdayLimitMinutes = ((m["weekdayLimitMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_DAILY_MINUTES),
                weekendLimitMinutes = ((m["weekendLimitMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_DAILY_MINUTES),
                sessionCapMinutes = sess,
                breakCooldownMinutes = ((m["breakCooldownMinutes"] as? Number)?.toInt() ?: brkDefault).coerceIn(0, MAX_BREAK_COOLDOWN_MINUTES),
                warnAt5Min = (m["warnAt5Min"] as? Boolean) ?: true,
                warnAt1Min = (m["warnAt1Min"] as? Boolean) ?: true
            )
        }
        val groupsRaw = raw["groups"] as? List<*> ?: emptyList<Any>()
        val groups = mutableListOf<Group>()
        val seenIds = mutableSetOf<String>()
        for ((idx, item) in groupsRaw.withIndex()) {
            if (groups.size >= MAX_GROUPS) break
            val m = item as? Map<String, Any?> ?: continue
            val rawId = (m["id"] as? String)?.trim().orEmpty().ifEmpty { "group_${idx + 1}" }
            val id = rawId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(64).ifEmpty { "group_${idx + 1}" }
            val name = (m["name"] as? String)?.trim().orEmpty().take(40)
            if (name.isEmpty() || id in seenIds) continue
            val pkgs = (m["packages"] as? List<*> ?: emptyList<Any>())
                .mapNotNull { sanitizePackageId(it as? String) }
                .distinct()
                .take(MAX_APPS_PER_GROUP)
            val sess = ((m["sessionCapMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_SESSION_CAP_MINUTES)
            val brkDefault = if (sess > 0) 10 else 0
            groups.add(
                Group(
                    id = id,
                    name = name,
                    packages = pkgs,
                    weekdayLimitMinutes = ((m["weekdayLimitMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_DAILY_MINUTES),
                    weekendLimitMinutes = ((m["weekendLimitMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, MAX_DAILY_MINUTES),
                    sessionCapMinutes = sess,
                    breakCooldownMinutes = ((m["breakCooldownMinutes"] as? Number)?.toInt() ?: brkDefault).coerceIn(0, MAX_BREAK_COOLDOWN_MINUTES)
                )
            )
            seenIds.add(id)
        }
        val intRaw = raw["integrity"] as? Map<String, Any?> ?: emptyMap()
        val integrity = IntegrityConfig(
            failClosedWithoutUsageStats = (intRaw["failClosedWithoutUsageStats"] as? Boolean) ?: true,
            failClosedWithoutAccessibility = (intRaw["failClosedWithoutAccessibility"] as? Boolean) ?: true,
            enforceReleaseFriction = (intRaw["enforceReleaseFriction"] as? Boolean) ?: true,
            resuspendOnUpdateAndBoot = (intRaw["resuspendOnUpdateAndBoot"] as? Boolean) ?: true
        )
        return PolicyConfig(resetHour = resetHour, rules = rules, groups = groups, integrity = integrity)
    }

    fun runtimeFromJson(json: String?, nowMs: Long, resetHour: Int): RuntimeState {
        val fallback = RuntimeState(dayKey = computeTimerDayKey(nowMs, resetHour))
        if (json.isNullOrBlank()) return fallback
        return runCatching {
            val obj = JSONObject(json)
            val dayKey = obj.optString("dayKey", fallback.dayKey)
            val daily = linkedMapOf<String, Int>()
            obj.optJSONObject("dailyUsageSeconds")?.let { o ->
                o.keys().forEach { k -> daily[k] = o.optInt(k, 0).coerceIn(0, 86_400) }
            }
            val session = linkedMapOf<String, Int>()
            obj.optJSONObject("sessionUsageSeconds")?.let { o ->
                o.keys().forEach { k -> session[k] = o.optInt(k, 0).coerceIn(0, 86_400) }
            }
            val gSession = linkedMapOf<String, Int>()
            obj.optJSONObject("groupSessionUsageSeconds")?.let { o ->
                o.keys().forEach { k -> gSession[k] = o.optInt(k, 0).coerceIn(0, 86_400) }
            }
            val breaks = linkedMapOf<String, Long>()
            obj.optJSONObject("breakUntilWallMs")?.let { o ->
                o.keys().forEach { k -> breaks[k] = o.optLong(k, 0L).coerceAtLeast(0L) }
            }
            val gBreaks = linkedMapOf<String, Long>()
            obj.optJSONObject("groupBreakUntilWallMs")?.let { o ->
                o.keys().forEach { k -> gBreaks[k] = o.optLong(k, 0L).coerceAtLeast(0L) }
            }
            val w5 = linkedSetOf<String>()
            obj.optJSONArray("warningsSent5m")?.let { a ->
                for (i in 0 until a.length()) w5.add(a.optString(i))
            }
            val w1 = linkedSetOf<String>()
            obj.optJSONArray("warningsSent1m")?.let { a ->
                for (i in 0 until a.length()) w1.add(a.optString(i))
            }
            val parsed = RuntimeState(
                dayKey = dayKey,
                dailyUsageSeconds = daily,
                sessionUsageSeconds = session,
                groupSessionUsageSeconds = gSession,
                breakUntilWallMs = breaks,
                groupBreakUntilWallMs = gBreaks,
                warningsSent5m = w5,
                warningsSent1m = w1,
                clockTamperActive = obj.optBoolean("clockTamperActive", false)
            )
            rolloverIfNeeded(parsed, nowMs, resetHour)
        }.getOrDefault(fallback)
    }

    fun runtimeToJson(state: RuntimeState): String {
        val obj = JSONObject()
        obj.put("dayKey", state.dayKey)
        obj.put("dailyUsageSeconds", JSONObject(state.dailyUsageSeconds))
        obj.put("sessionUsageSeconds", JSONObject(state.sessionUsageSeconds))
        obj.put("groupSessionUsageSeconds", JSONObject(state.groupSessionUsageSeconds))
        obj.put("breakUntilWallMs", JSONObject(state.breakUntilWallMs))
        obj.put("groupBreakUntilWallMs", JSONObject(state.groupBreakUntilWallMs))
        obj.put("warningsSent5m", JSONArray(state.warningsSent5m.toList()))
        obj.put("warningsSent1m", JSONArray(state.warningsSent1m.toList()))
        obj.put("clockTamperActive", state.clockTamperActive)
        return obj.toString()
    }

    private fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = when (val v = obj.opt(k)) {
                is JSONObject -> jsonObjectToMap(v)
                is JSONArray -> jsonArrayToList(v)
                JSONObject.NULL -> null
                else -> v
            }
        }
        return map
    }

    private fun jsonArrayToList(arr: JSONArray): List<Any?> {
        val list = ArrayList<Any?>(arr.length())
        for (i in 0 until arr.length()) {
            list.add(
                when (val v = arr.opt(i)) {
                    is JSONObject -> jsonObjectToMap(v)
                    is JSONArray -> jsonArrayToList(v)
                    JSONObject.NULL -> null
                    else -> v
                }
            )
        }
        return list
    }
}
