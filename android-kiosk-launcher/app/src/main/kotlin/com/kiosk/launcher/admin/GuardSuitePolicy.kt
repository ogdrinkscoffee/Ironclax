package com.kiosk.launcher.admin

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin mirror of `src/utils/guardSuiteEngine.ts`:
 * - Allowed App Schedules (per-app & per-group recurring windows, midnight crossings)
 * - Block Popup Screen Policy (overlay / popup_card / silent_home, custom message, why, redirect, breathing)
 * - Focus Mode Profiles (named allowlists, strict lock, Pomodoro, Wi-Fi/GPS/charging/bedtime triggers)
 * - Shield Suite (open-count caps, SafeSearch/YouTube/private tabs, 4 category packs, wildcard URLs,
 *   allowlist overrides, mindful interventions, notification mute/digest, strict anti-bypass guards,
 *   accountability partner alerts/code gate, peek pass & earned time).
 */
object GuardSuitePolicy {

    const val ALL_DAYS_MASK = 127
    const val WEEKDAYS_MASK = 31
    const val WEEKENDS_MASK = 96

    const val MODE_OVERLAY = "overlay"
    const val MODE_POPUP_CARD = "popup_card"
    const val MODE_SILENT_HOME = "silent_home"

    const val REDIRECT_FOCUS = "focus"
    const val REDIRECT_NOTES = "notes"
    const val REDIRECT_GOALS = "goals"
    const val REDIRECT_NONE = "none"

    const val CAT_APPS_AND_TIMERS = "appsAndTimers"
    const val CAT_WEB_AND_BROWSERS = "webAndBrowsers"
    const val CAT_FEEDS_AND_CLIPBOARD = "feedsAndClipboard"
    const val CAT_FOCUS_AND_SCHEDULES = "focusAndSchedules"

    const val INTERVENTION_NONE = "none"
    const val INTERVENTION_TIMED = "timed"
    const val INTERVENTION_BREATHING = "breathing"
    const val INTERVENTION_REASON = "reason"
    const val INTERVENTION_MATH = "math"
    const val INTERVENTION_PHRASE = "phrase"

    data class ScheduleWindow(
        val dayMask: Int,
        val startMinute: Int,
        val endMinute: Int
    )

    data class AllowedScheduleConfig(
        val enabled: Boolean = false,
        val graceWarningMinutes: Int = 2,
        val appWindows: Map<String, List<ScheduleWindow>> = emptyMap(),
        val groupWindows: Map<String, List<ScheduleWindow>> = emptyMap()
    )

    data class BlockScreenConfig(
        val mode: String = MODE_OVERLAY,
        val appsAndTimers: Boolean = true,
        val webAndBrowsers: Boolean = true,
        val feedsAndClipboard: Boolean = true,
        val focusAndSchedules: Boolean = true,
        val customMessage: String = "Stay aligned with what matters most right now.",
        val showWhyStatement: Boolean = true,
        val whyStatement: String = "",
        val redirectTarget: String = REDIRECT_FOCUS,
        val breathingSeconds: Int = 5,
        val showReasonAndReset: Boolean = true,
        val showDailyBlockCount: Boolean = true
    ) {
        fun isCategoryEnabled(category: String): Boolean = when (category) {
            CAT_APPS_AND_TIMERS -> appsAndTimers
            CAT_WEB_AND_BROWSERS -> webAndBrowsers
            CAT_FEEDS_AND_CLIPBOARD -> feedsAndClipboard
            CAT_FOCUS_AND_SCHEDULES -> focusAndSchedules
            else -> true
        }
    }

    data class GeofenceTrigger(
        val enabled: Boolean = false,
        val label: String = "Zone",
        val latitude: Double = 0.0,
        val longitude: Double = 0.0,
        val radiusMeters: Int = 200
    )

    data class FocusProfile(
        val id: String,
        val name: String,
        val allowedPackages: List<String> = emptyList(),
        val strictLock: Boolean = true,
        val requireReleaseFriction: Boolean = false,
        val pomodoroWorkMinutes: Int = 0,
        val pomodoroBreakMinutes: Int = 5,
        val windows: List<ScheduleWindow> = emptyList(),
        val wifiSsids: List<String> = emptyList(),
        val geofence: GeofenceTrigger = GeofenceTrigger(),
        val chargingOnly: Boolean = false,
        val bedtimeOnly: Boolean = false
    )

    data class FocusProfilesConfig(
        val enabled: Boolean = false,
        val profiles: List<FocusProfile> = emptyList(),
        val quickPresetsMinutes: List<Int> = listOf(15, 25, 45, 90),
        val pauseNextSessionUntilMs: Long = 0L,
        val activeQuickProfileId: String = "",
        val activeQuickUntilMs: Long = 0L
    )

    data class InterventionConfig(
        val style: String = INTERVENTION_NONE,
        val seconds: Int = 10,
        val minReasonChars: Int = 10
    )

    data class ShieldSuiteConfig(
        val dailyOpenCaps: Map<String, Int> = emptyMap(),
        val safeSearchEnabled: Boolean = true,
        val youtubeRestrictedMode: Boolean = true,
        val blockPrivateTabs: Boolean = true,
        val packAdult: Boolean = true,
        val packGambling: Boolean = false,
        val packSocialVideo: Boolean = false,
        val packGamingShoppingNewsDating: Boolean = false,
        val customBlockedUrls: List<String> = emptyList(),
        val customAllowedUrls: List<String> = emptyList(),
        val scanBrowserTitleAndUrl: Boolean = true,
        val mindfulInterventions: Map<String, InterventionConfig> = emptyMap(),
        val muteBlockedDuringFocus: Boolean = false,
        val digestEnabled: Boolean = false,
        val hideHomeBadges: Boolean = false,
        val blockSplitAndFloating: Boolean = true,
        val lockGuardSettingsPages: Boolean = true,
        val quarantineNewInstalls: Boolean = false,
        val blockSideloadAndDevDuringFocus: Boolean = true,
        val partnerEnabled: Boolean = false,
        val partnerEmail: String = "",
        val instantTamperAlerts: Boolean = true,
        val requireCodeToWeaken: Boolean = false,
        val summaryCadence: String = "off",
        val peekPassEnabled: Boolean = true,
        val peekPassMinutes: Int = 5,
        val peekPassPerDay: Int = 1,
        val earnTimeEnabled: Boolean = true,
        val earnMinutesPerHabit: Int = 5,
        val earnMinutesPerFocus15m: Int = 10,
        val graceWarningMinutes: Int = 2
    )

    data class AllowedScheduleEval(
        val allowed: Boolean,
        val graceWarning: Boolean,
        val minutesRemaining: Int?
    )

    data class Bundle(
        val allowedSchedule: AllowedScheduleConfig = AllowedScheduleConfig(),
        val blockScreen: BlockScreenConfig = BlockScreenConfig(),
        val focusProfiles: FocusProfilesConfig = FocusProfilesConfig(),
        val shieldSuite: ShieldSuiteConfig = ShieldSuiteConfig()
    )

    data class MathChallenge(val prompt: String, val answer: String)

    val ADULT_DOMAINS = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com",
        "youporn.com", "onlyfans.com", "chaturbate.com", "rule34.xxx", "nhentai.net"
    )
    val GAMBLING_DOMAINS = setOf(
        "bet365.com", "draftkings.com", "fanduel.com", "pokerstars.com",
        "stake.com", "betway.com", "1xbet.com", "bwin.com"
    )
    val SOCIAL_VIDEO_DOMAINS = setOf(
        "instagram.com", "tiktok.com", "facebook.com", "x.com", "twitter.com",
        "reddit.com", "snapchat.com", "youtube.com", "netflix.com", "twitch.tv"
    )
    val GAMING_SHOPPING_NEWS_DATING_DOMAINS = setOf(
        "store.steampowered.com", "roblox.com", "amazon.com", "ebay.com",
        "aliexpress.com", "tinder.com", "bumble.com", "hinge.co", "cnn.com", "buzzfeed.com"
    )

    val CHALLENGE_PHRASES = listOf(
        "I choose focus over impulse right now.",
        "My attention belongs to my goals today.",
        "Five quiet seconds beats one hour of regret.",
        "I am building self-trust with every pause."
    )

    private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9._-]{2,160}$")

    fun dayBitForCalendar(cal: Calendar): Int = when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 4
        Calendar.THURSDAY -> 8
        Calendar.FRIDAY -> 16
        Calendar.SATURDAY -> 32
        else -> 64
    }

    private fun prevDayBit(bit: Int): Int = if (bit == 1) 64 else bit shr 1

    fun isWindowActiveAt(window: ScheduleWindow, nowMs: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val minNow = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val todayBit = dayBitForCalendar(cal)
        val yestBit = prevDayBit(todayBit)
        return if (window.endMinute > window.startMinute) {
            (window.dayMask and todayBit) != 0 && minNow >= window.startMinute && minNow < window.endMinute
        } else {
            ((window.dayMask and todayBit) != 0 && minNow >= window.startMinute) ||
                ((window.dayMask and yestBit) != 0 && minNow < window.endMinute)
        }
    }

    fun minutesUntilWindowEnds(window: ScheduleWindow, nowMs: Long): Int? {
        if (!isWindowActiveAt(window, nowMs)) return null
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val minNow = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (window.endMinute > window.startMinute) {
            window.endMinute - minNow
        } else {
            if (minNow >= window.startMinute) 1440 - minNow + window.endMinute
            else window.endMinute - minNow
        }
    }

    fun evaluateAllowedSchedule(
        config: AllowedScheduleConfig,
        packageName: String,
        groupIds: List<String>,
        nowMs: Long
    ): AllowedScheduleEval {
        if (!config.enabled) return AllowedScheduleEval(true, false, null)
        val wins = buildList {
            config.appWindows[packageName]?.let { addAll(it) }
            groupIds.forEach { gid -> config.groupWindows[gid]?.let { addAll(it) } }
        }
        if (wins.isEmpty()) return AllowedScheduleEval(true, false, null)
        var best: Int? = null
        for (w in wins) {
            val rem = minutesUntilWindowEnds(w, nowMs)
            if (rem != null) best = if (best == null) rem else maxOf(best, rem)
        }
        return if (best == null) {
            AllowedScheduleEval(false, false, null)
        } else {
            AllowedScheduleEval(
                allowed = true,
                graceWarning = config.graceWarningMinutes > 0 && best <= config.graceWarningMinutes,
                minutesRemaining = best
            )
        }
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
    }

    fun resolveActiveFocusProfile(
        config: FocusProfilesConfig,
        nowMs: Long,
        currentWifiSsid: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        isCharging: Boolean = false,
        isBedtime: Boolean = false
    ): FocusProfile? {
        if (!config.enabled) return null
        if (config.activeQuickProfileId.isNotBlank() && config.activeQuickUntilMs > nowMs) {
            return config.profiles.firstOrNull { it.id == config.activeQuickProfileId }
        }
        if (config.pauseNextSessionUntilMs > nowMs) return null
        val normSsid = currentWifiSsid?.trim()?.lowercase().orEmpty()
        for (p in config.profiles) {
            val winHit = p.windows.any { isWindowActiveAt(it, nowMs) }
            val wifiHit = normSsid.isNotEmpty() && p.wifiSsids.any { it.trim().lowercase() == normSsid }
            val geoHit = p.geofence.enabled && latitude != null && longitude != null &&
                distanceMeters(latitude, longitude, p.geofence.latitude, p.geofence.longitude) <= p.geofence.radiusMeters
            val chargeHit = p.chargingOnly && isCharging
            val bedHit = p.bedtimeOnly && isBedtime
            if (winHit || wifiHit || geoHit || chargeHit || bedHit) return p
        }
        return null
    }

    fun isDomainBlockedByShield(config: ShieldSuiteConfig, rawDomain: String): Boolean {
        val trimmed = rawDomain.trim().lowercase()
        if (trimmed.isEmpty()) return false
        val withoutProto = trimmed.removePrefix("https://").removePrefix("http://")
        val host = withoutProto.substringBefore('/').substringBefore('?').substringBefore('#').removePrefix("www.")
        val full = withoutProto.substringBefore('#').removePrefix("www.")
        if (host.isEmpty()) return false
        for (allow in config.customAllowedUrls) {
            if (wildcardMatches(allow, full) || wildcardMatches(allow, host)) return false
        }
        for (block in config.customBlockedUrls) {
            if (wildcardMatches(block, full) || wildcardMatches(block, host)) return true
        }
        val activeSets = buildList {
            if (config.packAdult) add(ADULT_DOMAINS)
            if (config.packGambling) add(GAMBLING_DOMAINS)
            if (config.packSocialVideo) add(SOCIAL_VIDEO_DOMAINS)
            if (config.packGamingShoppingNewsDating) add(GAMING_SHOPPING_NEWS_DATING_DOMAINS)
        }
        return activeSets.any { set -> set.any { d -> host == d || host.endsWith(".$d") } }
    }

    fun wildcardMatches(pattern: String, target: String): Boolean {
        val p = pattern.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.")
        if (p.isEmpty()) return false
        val escaped = Regex.escape(p).replace("\\*", ".*")
        return Regex("(^|://|\\.|/)$escaped($|/|\\?|#|&)", RegexOption.IGNORE_CASE).containsMatchIn(target)
    }

    fun calculateEarnedMinutes(config: ShieldSuiteConfig, completedHabits: Int, focusMinutes: Int): Int {
        if (!config.earnTimeEnabled) return 0
        val h = completedHabits.coerceAtLeast(0) * config.earnMinutesPerHabit
        val f = (focusMinutes.coerceAtLeast(0) / 15) * config.earnMinutesPerFocus15m
        return (h + f).coerceAtMost(240)
    }

    fun generateMathChallenge(seed: Long): MathChallenge {
        val safe = kotlin.math.abs(seed)
        val a = 12 + (safe % 23).toInt()
        val b = 7 + ((safe * 3) % 19).toInt()
        val add = (safe % 2L) == 0L
        return if (add) MathChallenge("$a + $b", (a + b).toString())
        else MathChallenge("${a + b} - $b", a.toString())
    }

    fun formatPartnerSummary(
        deviceLabel: String,
        streakDays: Int,
        blockedToday: Int,
        tamperWarnings: Int,
        activeFocusName: String?,
        enabledPacks: List<String>
    ): String = buildString {
        appendLine("Ironclax OS Accountability Report — $deviceLabel")
        appendLine("Clean streak: $streakDays days")
        appendLine("Blocked attempts today: $blockedToday")
        appendLine("Tamper warnings: $tamperWarnings")
        appendLine("Active focus profile: ${activeFocusName ?: "None"}")
        append("Category packs: ${if (enabledPacks.isEmpty()) "None" else enabledPacks.joinToString(", ")}")
    }

    fun formatMinuteOfDay(minute: Int): String {
        val c = minute.coerceIn(0, 1439)
        val h24 = c / 60
        val m = c % 60
        val suffix = if (h24 >= 12) "PM" else "AM"
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        return String.format(java.util.Locale.US, "%d:%02d %s", h12, m, suffix)
    }

    // ---- Serialization helpers (Map + JSON) ----

    fun allowedScheduleToMap(c: AllowedScheduleConfig): Map<String, Any> = linkedMapOf(
        "enabled" to c.enabled,
        "graceWarningMinutes" to c.graceWarningMinutes.coerceIn(0, 15),
        "appWindows" to c.appWindows.mapValues { (_, list) ->
            list.take(14).map { w -> linkedMapOf("dayMask" to w.dayMask, "startMinute" to w.startMinute, "endMinute" to w.endMinute) }
        },
        "groupWindows" to c.groupWindows.mapValues { (_, list) ->
            list.take(14).map { w -> linkedMapOf("dayMask" to w.dayMask, "startMinute" to w.startMinute, "endMinute" to w.endMinute) }
        }
    )

    @Suppress("UNCHECKED_CAST")
    fun allowedScheduleFromMap(raw: Map<String, Any?>?): AllowedScheduleConfig {
        if (raw == null) return AllowedScheduleConfig()
        fun parseWindowsMap(m: Any?): Map<String, List<ScheduleWindow>> {
            val src = m as? Map<String, Any?> ?: return emptyMap()
            val out = linkedMapOf<String, List<ScheduleWindow>>()
            for ((k, v) in src) {
                if (out.size >= 80) break
                val wins = (v as? List<*>).orEmpty().take(14).mapNotNull { item ->
                    val wm = item as? Map<String, Any?> ?: return@mapNotNull null
                    val mask = ((wm["dayMask"] as? Number)?.toInt() ?: 0).coerceIn(0, ALL_DAYS_MASK)
                    val s = ((wm["startMinute"] as? Number)?.toInt() ?: 0).coerceIn(0, 1439)
                    val e = ((wm["endMinute"] as? Number)?.toInt() ?: 0).coerceIn(0, 1439)
                    if (mask <= 0 || s == e) null else ScheduleWindow(mask, s, e)
                }
                if (wins.isNotEmpty()) out[k.take(160)] = wins
            }
            return out
        }
        return AllowedScheduleConfig(
            enabled = raw["enabled"] == true,
            graceWarningMinutes = ((raw["graceWarningMinutes"] as? Number)?.toInt() ?: 2).coerceIn(0, 15),
            appWindows = parseWindowsMap(raw["appWindows"]),
            groupWindows = parseWindowsMap(raw["groupWindows"])
        )
    }

    fun blockScreenToMap(c: BlockScreenConfig): Map<String, Any> = linkedMapOf(
        "mode" to c.mode,
        "enabledCategories" to linkedMapOf(
            CAT_APPS_AND_TIMERS to c.appsAndTimers,
            CAT_WEB_AND_BROWSERS to c.webAndBrowsers,
            CAT_FEEDS_AND_CLIPBOARD to c.feedsAndClipboard,
            CAT_FOCUS_AND_SCHEDULES to c.focusAndSchedules
        ),
        "customMessage" to c.customMessage.take(220),
        "showWhyStatement" to c.showWhyStatement,
        "whyStatement" to c.whyStatement.take(220),
        "redirectTarget" to c.redirectTarget,
        "breathingSeconds" to c.breathingSeconds.coerceIn(0, 60),
        "showReasonAndReset" to c.showReasonAndReset,
        "showDailyBlockCount" to c.showDailyBlockCount
    )

    @Suppress("UNCHECKED_CAST")
    fun blockScreenFromMap(raw: Map<String, Any?>?): BlockScreenConfig {
        if (raw == null) return BlockScreenConfig()
        val cats = raw["enabledCategories"] as? Map<String, Any?> ?: emptyMap()
        val mode = when (raw["mode"] as? String) {
            MODE_POPUP_CARD -> MODE_POPUP_CARD
            MODE_SILENT_HOME -> MODE_SILENT_HOME
            else -> MODE_OVERLAY
        }
        val redir = when (raw["redirectTarget"] as? String) {
            REDIRECT_NOTES -> REDIRECT_NOTES
            REDIRECT_GOALS -> REDIRECT_GOALS
            REDIRECT_NONE -> REDIRECT_NONE
            else -> REDIRECT_FOCUS
        }
        return BlockScreenConfig(
            mode = mode,
            appsAndTimers = (cats[CAT_APPS_AND_TIMERS] as? Boolean) ?: true,
            webAndBrowsers = (cats[CAT_WEB_AND_BROWSERS] as? Boolean) ?: true,
            feedsAndClipboard = (cats[CAT_FEEDS_AND_CLIPBOARD] as? Boolean) ?: true,
            focusAndSchedules = (cats[CAT_FOCUS_AND_SCHEDULES] as? Boolean) ?: true,
            customMessage = (raw["customMessage"] as? String)?.trim()?.take(220)?.ifEmpty { null }
                ?: "Stay aligned with what matters most right now.",
            showWhyStatement = (raw["showWhyStatement"] as? Boolean) ?: true,
            whyStatement = (raw["whyStatement"] as? String)?.trim()?.take(220).orEmpty(),
            redirectTarget = redir,
            breathingSeconds = ((raw["breathingSeconds"] as? Number)?.toInt() ?: 5).coerceIn(0, 60),
            showReasonAndReset = (raw["showReasonAndReset"] as? Boolean) ?: true,
            showDailyBlockCount = (raw["showDailyBlockCount"] as? Boolean) ?: true
        )
    }

    fun focusProfilesToMap(c: FocusProfilesConfig): Map<String, Any> = linkedMapOf(
        "enabled" to c.enabled,
        "profiles" to c.profiles.take(12).map { p ->
            linkedMapOf(
                "id" to p.id.take(64),
                "name" to p.name.take(40),
                "allowedPackages" to p.allowedPackages.take(80),
                "strictLock" to p.strictLock,
                "requireReleaseFriction" to p.requireReleaseFriction,
                "pomodoroWorkMinutes" to p.pomodoroWorkMinutes.coerceIn(0, 180),
                "pomodoroBreakMinutes" to p.pomodoroBreakMinutes.coerceIn(0, 60),
                "windows" to p.windows.take(14).map { w ->
                    linkedMapOf("dayMask" to w.dayMask, "startMinute" to w.startMinute, "endMinute" to w.endMinute)
                },
                "wifiSsids" to p.wifiSsids.take(12),
                "geofence" to linkedMapOf(
                    "enabled" to p.geofence.enabled,
                    "label" to p.geofence.label.take(40),
                    "latitude" to p.geofence.latitude,
                    "longitude" to p.geofence.longitude,
                    "radiusMeters" to p.geofence.radiusMeters.coerceIn(50, 5000)
                ),
                "chargingOnly" to p.chargingOnly,
                "bedtimeOnly" to p.bedtimeOnly
            )
        },
        "quickPresetsMinutes" to c.quickPresetsMinutes.take(6),
        "pauseNextSessionUntilMs" to c.pauseNextSessionUntilMs.coerceAtLeast(0L),
        "activeQuickProfileId" to c.activeQuickProfileId.take(64),
        "activeQuickUntilMs" to c.activeQuickUntilMs.coerceAtLeast(0L)
    )

    @Suppress("UNCHECKED_CAST")
    fun focusProfilesFromMap(raw: Map<String, Any?>?): FocusProfilesConfig {
        if (raw == null) return FocusProfilesConfig()
        val list = (raw["profiles"] as? List<*>).orEmpty().take(12).mapIndexedNotNull { idx, item ->
            val m = item as? Map<String, Any?> ?: return@mapIndexedNotNull null
            val name = (m["name"] as? String)?.trim()?.take(40).orEmpty()
            if (name.isEmpty()) return@mapIndexedNotNull null
            val id = (m["id"] as? String)?.trim()?.replace(Regex("[^a-zA-Z0-9_-]"), "")?.take(64)
                ?.ifEmpty { "focus_${idx + 1}" } ?: "focus_${idx + 1}"
            val geo = m["geofence"] as? Map<String, Any?> ?: emptyMap()
            val wins = (m["windows"] as? List<*>).orEmpty().take(14).mapNotNull { wItem ->
                val wm = wItem as? Map<String, Any?> ?: return@mapNotNull null
                val mask = ((wm["dayMask"] as? Number)?.toInt() ?: 0).coerceIn(0, ALL_DAYS_MASK)
                val s = ((wm["startMinute"] as? Number)?.toInt() ?: 0).coerceIn(0, 1439)
                val e = ((wm["endMinute"] as? Number)?.toInt() ?: 0).coerceIn(0, 1439)
                if (mask <= 0 || s == e) null else ScheduleWindow(mask, s, e)
            }
            FocusProfile(
                id = id,
                name = name,
                allowedPackages = (m["allowedPackages"] as? List<*>).orEmpty()
                    .mapNotNull { (it as? String)?.trim()?.takeIf { s -> PACKAGE_REGEX.matches(s) } }.distinct().take(80),
                strictLock = (m["strictLock"] as? Boolean) ?: true,
                requireReleaseFriction = m["requireReleaseFriction"] == true,
                pomodoroWorkMinutes = ((m["pomodoroWorkMinutes"] as? Number)?.toInt() ?: 0).coerceIn(0, 180),
                pomodoroBreakMinutes = ((m["pomodoroBreakMinutes"] as? Number)?.toInt() ?: 5).coerceIn(0, 60),
                windows = wins,
                wifiSsids = (m["wifiSsids"] as? List<*>).orEmpty().mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct().take(12),
                geofence = GeofenceTrigger(
                    enabled = geo["enabled"] == true,
                    label = (geo["label"] as? String)?.trim()?.take(40)?.ifEmpty { "Zone" } ?: "Zone",
                    latitude = ((geo["latitude"] as? Number)?.toDouble() ?: 0.0).coerceIn(-90.0, 90.0),
                    longitude = ((geo["longitude"] as? Number)?.toDouble() ?: 0.0).coerceIn(-180.0, 180.0),
                    radiusMeters = ((geo["radiusMeters"] as? Number)?.toInt() ?: 200).coerceIn(50, 5000)
                ),
                chargingOnly = m["chargingOnly"] == true,
                bedtimeOnly = m["bedtimeOnly"] == true
            )
        }
        val presets = (raw["quickPresetsMinutes"] as? List<*>).orEmpty()
            .mapNotNull { (it as? Number)?.toInt()?.coerceIn(5, 480) }.distinct().take(6)
        return FocusProfilesConfig(
            enabled = raw["enabled"] == true,
            profiles = list,
            quickPresetsMinutes = if (presets.isEmpty()) listOf(15, 25, 45, 90) else presets,
            pauseNextSessionUntilMs = ((raw["pauseNextSessionUntilMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L),
            activeQuickProfileId = (raw["activeQuickProfileId"] as? String)?.trim()?.take(64).orEmpty(),
            activeQuickUntilMs = ((raw["activeQuickUntilMs"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        )
    }

    fun shieldSuiteToMap(c: ShieldSuiteConfig): Map<String, Any> = linkedMapOf(
        "dailyOpenCaps" to c.dailyOpenCaps,
        "safeSearchEnabled" to c.safeSearchEnabled,
        "youtubeRestrictedMode" to c.youtubeRestrictedMode,
        "blockPrivateTabs" to c.blockPrivateTabs,
        "categoryPacks" to linkedMapOf(
            "adult" to c.packAdult,
            "gambling" to c.packGambling,
            "socialVideo" to c.packSocialVideo,
            "gamingShoppingNewsDating" to c.packGamingShoppingNewsDating
        ),
        "customBlockedUrls" to c.customBlockedUrls.take(100),
        "customAllowedUrls" to c.customAllowedUrls.take(100),
        "scanBrowserTitleAndUrl" to c.scanBrowserTitleAndUrl,
        "mindfulInterventions" to c.mindfulInterventions.mapValues { (_, iv) ->
            linkedMapOf("style" to iv.style, "seconds" to iv.seconds, "minReasonChars" to iv.minReasonChars)
        },
        "notifications" to linkedMapOf(
            "muteBlockedDuringFocus" to c.muteBlockedDuringFocus,
            "digestEnabled" to c.digestEnabled,
            "hideHomeBadges" to c.hideHomeBadges
        ),
        "strictGuards" to linkedMapOf(
            "blockSplitAndFloating" to c.blockSplitAndFloating,
            "lockGuardSettingsPages" to c.lockGuardSettingsPages,
            "quarantineNewInstalls" to c.quarantineNewInstalls,
            "blockSideloadAndDevDuringFocus" to c.blockSideloadAndDevDuringFocus
        ),
        "partner" to linkedMapOf(
            "enabled" to c.partnerEnabled,
            "partnerEmail" to c.partnerEmail.take(160),
            "instantTamperAlerts" to c.instantTamperAlerts,
            "requireCodeToWeaken" to c.requireCodeToWeaken,
            "summaryCadence" to c.summaryCadence
        ),
        "controlledBreaks" to linkedMapOf(
            "peekPassEnabled" to c.peekPassEnabled,
            "peekPassMinutes" to c.peekPassMinutes.coerceIn(1, 30),
            "peekPassPerDay" to c.peekPassPerDay.coerceIn(0, 5),
            "earnTimeEnabled" to c.earnTimeEnabled,
            "earnMinutesPerHabit" to c.earnMinutesPerHabit.coerceIn(1, 60),
            "earnMinutesPerFocus15m" to c.earnMinutesPerFocus15m.coerceIn(1, 60),
            "graceWarningMinutes" to c.graceWarningMinutes.coerceIn(0, 15)
        )
    )

    @Suppress("UNCHECKED_CAST")
    fun shieldSuiteFromMap(raw: Map<String, Any?>?): ShieldSuiteConfig {
        if (raw == null) return ShieldSuiteConfig()
        val caps = linkedMapOf<String, Int>()
        (raw["dailyOpenCaps"] as? Map<String, Any?>)?.forEach { (k, v) ->
            if (caps.size < 80 && PACKAGE_REGEX.matches(k)) {
                val n = ((v as? Number)?.toInt() ?: 0).coerceIn(0, 200)
                if (n > 0) caps[k] = n
            }
        }
        val ivs = linkedMapOf<String, InterventionConfig>()
        (raw["mindfulInterventions"] as? Map<String, Any?>)?.forEach { (k, v) ->
            if (ivs.size < 80 && PACKAGE_REGEX.matches(k)) {
                val m = v as? Map<String, Any?> ?: return@forEach
                val style = (m["style"] as? String).orEmpty()
                if (style in setOf(INTERVENTION_TIMED, INTERVENTION_BREATHING, INTERVENTION_REASON, INTERVENTION_MATH, INTERVENTION_PHRASE)) {
                    ivs[k] = InterventionConfig(
                        style = style,
                        seconds = ((m["seconds"] as? Number)?.toInt() ?: 10).coerceIn(3, 60),
                        minReasonChars = ((m["minReasonChars"] as? Number)?.toInt() ?: 10).coerceIn(4, 80)
                    )
                }
            }
        }
        val packs = raw["categoryPacks"] as? Map<String, Any?> ?: emptyMap()
        val notifs = raw["notifications"] as? Map<String, Any?> ?: emptyMap()
        val strict = raw["strictGuards"] as? Map<String, Any?> ?: emptyMap()
        val partner = raw["partner"] as? Map<String, Any?> ?: emptyMap()
        val breaks = raw["controlledBreaks"] as? Map<String, Any?> ?: emptyMap()
        return ShieldSuiteConfig(
            dailyOpenCaps = caps,
            safeSearchEnabled = (raw["safeSearchEnabled"] as? Boolean) ?: true,
            youtubeRestrictedMode = (raw["youtubeRestrictedMode"] as? Boolean) ?: true,
            blockPrivateTabs = (raw["blockPrivateTabs"] as? Boolean) ?: true,
            packAdult = (packs["adult"] as? Boolean) ?: true,
            packGambling = packs["gambling"] == true,
            packSocialVideo = packs["socialVideo"] == true,
            packGamingShoppingNewsDating = packs["gamingShoppingNewsDating"] == true,
            customBlockedUrls = (raw["customBlockedUrls"] as? List<*>).orEmpty()
                .mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() }?.take(200) }.distinct().take(100),
            customAllowedUrls = (raw["customAllowedUrls"] as? List<*>).orEmpty()
                .mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() }?.take(200) }.distinct().take(100),
            scanBrowserTitleAndUrl = (raw["scanBrowserTitleAndUrl"] as? Boolean) ?: true,
            mindfulInterventions = ivs,
            muteBlockedDuringFocus = notifs["muteBlockedDuringFocus"] == true,
            digestEnabled = notifs["digestEnabled"] == true,
            hideHomeBadges = notifs["hideHomeBadges"] == true,
            blockSplitAndFloating = (strict["blockSplitAndFloating"] as? Boolean) ?: true,
            lockGuardSettingsPages = (strict["lockGuardSettingsPages"] as? Boolean) ?: true,
            quarantineNewInstalls = strict["quarantineNewInstalls"] == true,
            blockSideloadAndDevDuringFocus = (strict["blockSideloadAndDevDuringFocus"] as? Boolean) ?: true,
            partnerEnabled = partner["enabled"] == true,
            partnerEmail = (partner["partnerEmail"] as? String)?.trim()?.take(160).orEmpty(),
            instantTamperAlerts = (partner["instantTamperAlerts"] as? Boolean) ?: true,
            requireCodeToWeaken = partner["requireCodeToWeaken"] == true,
            summaryCadence = when (partner["summaryCadence"] as? String) {
                "daily" -> "daily"
                "weekly" -> "weekly"
                else -> "off"
            },
            peekPassEnabled = (breaks["peekPassEnabled"] as? Boolean) ?: true,
            peekPassMinutes = ((breaks["peekPassMinutes"] as? Number)?.toInt() ?: 5).coerceIn(1, 30),
            peekPassPerDay = ((breaks["peekPassPerDay"] as? Number)?.toInt() ?: 1).coerceIn(0, 5),
            earnTimeEnabled = (breaks["earnTimeEnabled"] as? Boolean) ?: true,
            earnMinutesPerHabit = ((breaks["earnMinutesPerHabit"] as? Number)?.toInt() ?: 5).coerceIn(1, 60),
            earnMinutesPerFocus15m = ((breaks["earnMinutesPerFocus15m"] as? Number)?.toInt() ?: 10).coerceIn(1, 60),
            graceWarningMinutes = ((breaks["graceWarningMinutes"] as? Number)?.toInt() ?: 2).coerceIn(0, 15)
        )
    }

    fun toJson(map: Map<String, Any>): String = JSONObject(map).toString()

    fun fromJsonMap(json: String?): Map<String, Any?>? {
        if (json.isNullOrBlank()) return null
        return runCatching { jsonObjectToMap(JSONObject(json)) }.getOrNull()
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
