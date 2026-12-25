package com.kiosk.launcher.sync

import android.content.Context
import android.os.Build
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.Goal
import com.kiosk.launcher.selfimprovement.GoalCategories
import com.kiosk.launcher.selfimprovement.Habit
import com.kiosk.launcher.selfimprovement.HabitCategories
import com.kiosk.launcher.selfimprovement.Milestone
import com.kiosk.launcher.selfimprovement.Note
import com.kiosk.launcher.selfimprovement.NoteHelpers
import com.kiosk.launcher.selfimprovement.RichNoteHtml
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.SlipLog
import com.kiosk.launcher.selfimprovement.Task
import com.kiosk.launcher.selfimprovement.TaskCategories
import com.kiosk.launcher.selfimprovement.TaskPriorities
import com.kiosk.launcher.usage.DailyUsageTracker
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Pure bidirectional mappers between Ironclax OS Android local preferences and
 * the Cloud Firestore schemas enforced in firestore.rules.
 */
object CloudSyncMapper {

    private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2}).*$")

    fun epochDayToIso(epochDay: Long): String {
        if (epochDay <= 0L) return ""
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = epochDay * 86_400_000L
        }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun millisToIsoDate(ms: Long): String {
        if (ms <= 0L) return ""
        return KioskPreferences.localDateIso(ms)
    }

    fun isoToEpochDay(iso: String?): Long? {
        val trimmed = iso?.trim().orEmpty()
        val match = ISO_DATE_REGEX.matchEntire(trimmed) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
        }
        val epochDay = cal.timeInMillis / 86_400_000L
        return if (epochDay > 0L) epochDay else null
    }

    fun buildUserAccountPayload(
        uid: String,
        displayName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Any> = linkedMapOf(
        "ownerId" to uid.trim().take(128),
        "displayName" to displayName.trim().ifEmpty { "Ironclax Operator" }.take(80),
        "updatedAtMs" to nowMs.coerceAtLeast(0L)
    )

    fun buildPrivateProfilePayload(
        uid: String,
        email: String,
        providerIds: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Any> = linkedMapOf(
        "ownerId" to uid.trim().take(128),
        "email" to email.trim().take(254),
        "providerIds" to providerIds.mapNotNull { it.trim().take(40).ifEmpty { null } }.distinct().take(8),
        "updatedAtMs" to nowMs.coerceAtLeast(0L)
    )

    fun toCloudKioskMode(kioskEnabled: Boolean?, localMode: String): String = when {
        kioskEnabled == false -> "disabled"
        localMode == KioskPreferences.MODE_SINGLE -> "single_app"
        localMode == KioskPreferences.MODE_BROWSER -> "kiosk_browser"
        else -> "multi_app"
    }

    fun fromCloudKioskMode(cloudMode: String?): String = when (cloudMode) {
        "single_app" -> KioskPreferences.MODE_SINGLE
        "kiosk_browser" -> KioskPreferences.MODE_BROWSER
        else -> KioskPreferences.MODE_MULTI
    }

    fun toCloudFamilyDnsMode(localPrivateDnsMode: String): String =
        when (KioskNetworkPolicy.normalizeDnsMode(localPrivateDnsMode)) {
            KioskNetworkPolicy.DNS_MODE_CLOUDFLARE -> "cloudflare"
            KioskNetworkPolicy.DNS_MODE_CLEANBROWSING -> "cleanbrowsing"
            else -> "off"
        }

    fun fromCloudFamilyDnsMode(cloudDns: String?): String = when (cloudDns) {
        "cloudflare" -> KioskNetworkPolicy.DNS_MODE_CLOUDFLARE
        "cleanbrowsing" -> KioskNetworkPolicy.DNS_MODE_CLEANBROWSING
        "off" -> KioskNetworkPolicy.DNS_MODE_AUTO
        else -> KioskNetworkPolicy.DEFAULT_DNS_MODE
    }

    fun buildDevicePolicyPayload(
        context: Context,
        uid: String,
        prefs: KioskPreferences,
        policy: DevicePolicyHelper,
        deviceLabelOverride: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Any> {
        val deviceId = prefs.cloudDeviceId
        val modelLabel = (deviceLabelOverride ?: Build.MODEL ?: "Android Device")
            .trim()
            .ifEmpty { "Android Device" }
            .take(80)

        val allowedNow = prefs.allowedPackagesNow(nowMs)
            .map { it.trim().take(160) }
            .filter { it.isNotEmpty() }
            .sorted()
            .take(120)

        val protectedList = prefs.passwordProtectedPackages()
            .map { it.trim().take(160) }
            .filter { it.isNotEmpty() }
            .sorted()
            .take(120)

        val domainsList = prefs.domains()
            .map { it.trim().take(160) }
            .filter { it.isNotEmpty() }
            .sorted()
            .take(120)

        val keywordsList = prefs.blockedKeywords()
            .map { it.trim().take(80) }
            .filter { it.isNotEmpty() }
            .sorted()
            .take(100)

        val inAppWhitelist = InAppBrowserPolicy.normalizeWhitelist(prefs.inAppBrowserWhitelist())
            .sorted()
            .take(InAppBrowserPolicy.MAX_WHITELIST_PACKAGES)

        val wifiSsids = prefs.trustedWifiSsids()
            .map { it.trim().take(64) }
            .filter { it.isNotEmpty() }
            .sorted()
            .take(20)

        val (pinSalt, pinHash) = prefs.adminPinSaltAndHash()

        val singlePkg = if (prefs.kioskMode == KioskPreferences.MODE_SINGLE) {
            allowedNow.firstOrNull().orEmpty().take(160)
        } else {
            ""
        }

        val auditList = prefs.auditEvents().take(60).mapNotNull { obj ->
            val detail = obj.optString("detail", "").trim().take(240)
            if (detail.isEmpty()) return@mapNotNull null
            linkedMapOf<String, Any>(
                "id" to obj.optString("id", "evt-" + nowMs).take(80),
                "type" to obj.optString("type", "policy").take(40),
                "detail" to detail,
                "atMs" to obj.optLong("atMs", nowMs).coerceAtLeast(0L)
            )
        }

        val historyList = DailyUsageTracker.buildHistoryForSync(context, prefs, nowMs)
            .takeLast(35)
            .map { entry ->
                linkedMapOf<String, Any>(
                    "date" to entry.date,
                    "screenTimeSeconds" to entry.screenTimeSeconds.coerceIn(0, 86_400),
                    "blockedEvents" to entry.blockedEvents.coerceIn(0, 100_000)
                )
            }

        val todayUsageMap = runCatching {
            DailyUsageTracker.queryTodayPackageUsageSeconds(context, nowMs)
        }.getOrDefault(emptyMap())

        val tamperCount = prefs.tamperWarningsCount.coerceIn(0, 100_000)
        val escalationTier = when {
            tamperCount >= 6 -> 2
            tamperCount >= 3 -> 1
            else -> 0
        }

        val activeScreen = if (prefs.customLockScreenEnabled && prefs.lockScreenPending) {
            "lock_screen"
        } else {
            "kiosk_grid"
        }

        return linkedMapOf(
            "ownerId" to uid.trim().take(128),
            "deviceId" to deviceId,
            "deviceLabel" to modelLabel,
            "platform" to "android",
            "isOnline" to true,
            "isDeviceOwner" to policy.isDeviceOwner,
            "kioskMode" to toCloudKioskMode(prefs.kioskEnabled, prefs.kioskMode),
            "singleAppPackage" to singlePkg,
            "kioskTitle" to "Ironclax OS",
            "activeScreen" to activeScreen,
            "lockTaskActive" to runCatching { policy.isInLockTaskMode() }.getOrDefault(false),
            "adminPinSalt" to pinSalt.take(64),
            "adminPinHash" to pinHash.take(64),
            "allowedPackages" to allowedNow,
            "protectedPackages" to protectedList,
            "allowedDomains" to domainsList,
            "adminRestrictions" to linkedMapOf(
                "DISALLOW_SAFE_BOOT" to prefs.disallowSafeBoot,
                "DISALLOW_FACTORY_RESET" to prefs.disallowFactoryReset,
                "DISALLOW_ADD_USER" to prefs.disallowAddUser,
                "DISALLOW_APPS_CONTROL" to prefs.disallowAppsControl
            ),
            "hardwareLocks" to linkedMapOf(
                "statusBarDisabled" to prefs.statusBarLocked,
                "keyguardDisabled" to prefs.keyguardDisabled,
                "cameraDisabled" to prefs.cameraDisabled,
                "usbTransferBlocked" to prefs.usbLocked,
                "dateTimeLocked" to prefs.dateTimeLocked,
                "screenCaptureDisabled" to prefs.screenCaptureDisabled,
                "keepScreenAwake" to prefs.stayAwake,
                "blockPasswordClipboard" to prefs.blockPasswordClipboard
            ),
            "blockerShields" to linkedMapOf(
                "disablePornOnBrowsers" to (prefs.isPrivateDnsEnabled || keywordsList.isNotEmpty()),
                "blockInAppBrowsers" to prefs.blockAllInAppBrowsers,
                "blockAllInAppBrowsers" to prefs.blockAllInAppBrowsers,
                "inAppBrowserWhitelist" to inAppWhitelist,
                "blockUnsupportedBrowsers" to prefs.blockUnsupportedBrowsers,
                "blockShortFormFeeds" to prefs.blockShortFormFeeds,
                "familyDnsMode" to toCloudFamilyDnsMode(prefs.privateDnsMode),
                "blockedKeywords" to keywordsList,
                "strictShieldLockUntilMs" to 0L
            ),
            "appTimeLimits" to emptyMap<String, Long>(),
            "appUsageSeconds" to todayUsageMap,
            "downtimeSchedule" to linkedMapOf(
                "enabled" to prefs.scheduleEnabled,
                "windowsText" to prefs.scheduleWindows.take(400),
                "startHour" to 22,
                "endHour" to 6,
                "simulateActiveNow" to false
            ),
            "focusBlockUntilMs" to prefs.digitalDetoxUntilMs.coerceAtLeast(0L),
            "panicLockUntilMs" to prefs.panicLockUntilMs.coerceAtLeast(0L),
            "panicCount" to prefs.panicCount.coerceIn(0, 100_000),
            "blockedAttemptsToday" to prefs.todayBlockedEvents(nowMs).coerceIn(0, 100_000),
            "tamperWarningsCount" to tamperCount,
            "tamperEscalationTier" to escalationTier,
            "pinLockedUntilMs" to prefs.pinLockedUntilMs.coerceAtLeast(0L),
            "releaseMode" to KioskPreferences.normalizeReleaseMode(prefs.releaseMode),
            "coolOffDelayMinutes" to prefs.coolOffDelayMinutes.coerceIn(0, 43_200),
            "vpnDnsEnabled" to prefs.vpnDnsEnabled,
            "essentialUtilityExemptions" to prefs.essentialUtilityExemptions,
            "monochromeLauncher" to prefs.monochromeLauncher,
            "trustedWifiSsids" to wifiSsids,
            "partnerCoSignCodeHash" to prefs.partnerCoSignHashRaw().take(64),
            "lastHeartbeatMs" to nowMs.coerceAtLeast(0L),
            "auditEvents" to auditList,
            "dailyUsageHistory" to historyList,
            "lastModifiedBy" to "mobile_app",
            "updatedAtMs" to nowMs.coerceAtLeast(0L)
        )
    }

    fun buildSelfImprovementPayload(
        uid: String,
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Any> {
        val cleanDays = repo.cleanDays().sorted().takeLast(366).map(::epochDayToIso).filter { it.isNotEmpty() }
        val lastCleanIso = if (prefs.lastCleanDay > 0L) epochDayToIso(prefs.lastCleanDay) else ""

        val habitsPayload = repo.habits().take(50).map { h ->
            linkedMapOf<String, Any>(
                "id" to h.id.take(80),
                "title" to h.title.trim().take(120),
                "category" to h.category.ifBlank { HabitCategories.RECOVERY },
                "completedDates" to h.days.distinct().sorted().takeLast(180).map(::epochDayToIso).filter { it.isNotEmpty() }
            )
        }

        val tasksPayload = repo.tasks().take(150).map { t ->
            linkedMapOf<String, Any>(
                "id" to t.id.take(80),
                "title" to t.title.trim().take(160),
                "priority" to t.priority.ifBlank { TaskPriorities.MEDIUM },
                "category" to t.category.ifBlank { TaskCategories.GENERAL },
                "dueTime" to t.dueTime.trim().take(16),
                "dueDate" to t.dueDate.trim().take(16),
                "completed" to t.done
            )
        }

        val goalsPayload = repo.goals().take(40).map { g ->
            linkedMapOf<String, Any>(
                "id" to g.id.take(80),
                "title" to g.title.trim().take(140),
                "category" to g.category.ifBlank { GoalCategories.RECOVERY },
                "targetDate" to g.targetDate.trim().take(20),
                "whyItMatters" to g.why.trim().take(400),
                "milestones" to g.milestones.take(30).map { m ->
                    linkedMapOf<String, Any>(
                        "id" to m.id.take(80),
                        "title" to m.title.trim().take(120),
                        "done" to m.done
                    )
                }
            )
        }

        val notesPayload = repo.notes().take(100).map { n ->
            linkedMapOf<String, Any>(
                "id" to n.id.take(80),
                "title" to n.title.trim().take(160),
                "notebook" to n.notebook.ifBlank { Notebooks.NOTES },
                "fontFamily" to RichNoteHtml.normalizeFontFamily(n.fontFamily),
                "fontSize" to RichNoteHtml.normalizeFontSize(n.fontSize),
                "htmlContent" to RichNoteHtml.ensureHtml(n.body),
                "pinned" to n.pinned,
                "tags" to NoteHelpers.normalizeTags(n.tags),
                "updatedAt" to epochDayToIso(n.updatedDay)
            )
        }

        val slipsPayload = repo.slipLogs().take(100).map { s ->
            linkedMapOf<String, Any>(
                "id" to s.id.take(80),
                "date" to millisToIsoDate(s.atMs),
                "trigger" to s.trigger.trim().take(120),
                "reflection" to s.reflection.trim().take(600),
                "keptBestStreak" to s.previousStreakDays.coerceAtLeast(0)
            )
        }

        return linkedMapOf(
            "ownerId" to uid.trim().take(128),
            "cleanStreakDays" to prefs.streak.coerceIn(0, 36_500),
            "longestCleanStreakDays" to prefs.bestStreak.coerceIn(0, 36_500),
            "lastCleanDateIso" to lastCleanIso,
            "cleanDaysHistory" to cleanDays,
            "urgeVictories" to repo.urgeVictories.coerceIn(0, 1_000_000),
            "whyIStarted" to repo.whyIStarted.trim().take(2000),
            "focusMinutesToday" to repo.todayFocusMinutes().coerceIn(0, 1440),
            "focusSessionsCount" to repo.todayFocusSessionsCount().coerceIn(0, 10_000),
            "habits" to habitsPayload,
            "tasks" to tasksPayload,
            "goals" to goalsPayload,
            "notes" to notesPayload,
            "slipLogs" to slipsPayload,
            "lastModifiedBy" to "mobile_app",
            "updatedAtMs" to nowMs.coerceAtLeast(0L)
        )
    }

    /**
     * Applies a remote Cloud Firestore device document to local [KioskPreferences] ONLY when it was
     * authored from the web console and is strictly newer than the last local sync timestamp.
     */
    fun applyRemoteDevicePolicyIfNewer(
        prefs: KioskPreferences,
        remote: Map<String, Any?>,
        lastSyncedMs: Long
    ): Boolean {
        val modifiedBy = remote["lastModifiedBy"] as? String ?: return false
        if (modifiedBy != "web_simulator" && modifiedBy != "pc_web") return false
        val remoteUpdated = (remote["updatedAtMs"] as? Number)?.toLong() ?: 0L
        val localFloor = maxOf(lastSyncedMs, prefs.localPolicyUpdatedAtMs)
        if (remoteUpdated <= 0L || remoteUpdated <= localFloor) return false

        prefs.runRemotePolicyApply(remoteUpdated) {
            val cloudMode = remote["kioskMode"] as? String
            if (cloudMode == "disabled") {
                prefs.kioskEnabled = false
            } else if (cloudMode != null) {
                prefs.kioskMode = fromCloudKioskMode(cloudMode)
            }

            (remote["allowedPackages"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.toSet()
                ?.let { pkgs ->
                    if (!prefs.scheduleEnabled) {
                        prefs.setAllowedPackages(pkgs)
                    }
                }

            (remote["protectedPackages"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.toSet()
                ?.let { prefs.setPasswordProtectedPackages(it) }

            (remote["allowedDomains"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.toSet()
                ?.let { prefs.setDomains(it) }

            val pinSalt = remote["adminPinSalt"] as? String
            val pinHash = remote["adminPinHash"] as? String
            if (!pinSalt.isNullOrBlank() && !pinHash.isNullOrBlank()) {
                prefs.applySyncedPinHash(pinSalt, pinHash)
            }

            @Suppress("UNCHECKED_CAST")
            val restrictions = remote["adminRestrictions"] as? Map<String, Any?>
            if (restrictions != null) {
                (restrictions["DISALLOW_SAFE_BOOT"] as? Boolean)?.let { prefs.disallowSafeBoot = it }
                (restrictions["DISALLOW_FACTORY_RESET"] as? Boolean)?.let { prefs.disallowFactoryReset = it }
                (restrictions["DISALLOW_ADD_USER"] as? Boolean)?.let { prefs.disallowAddUser = it }
                (restrictions["DISALLOW_APPS_CONTROL"] as? Boolean)?.let { prefs.disallowAppsControl = it }
            }

            @Suppress("UNCHECKED_CAST")
            val locks = remote["hardwareLocks"] as? Map<String, Any?>
            if (locks != null) {
                (locks["statusBarDisabled"] as? Boolean)?.let { prefs.statusBarLocked = it }
                (locks["keyguardDisabled"] as? Boolean)?.let { prefs.keyguardDisabled = it }
                (locks["cameraDisabled"] as? Boolean)?.let { prefs.cameraDisabled = it }
                (locks["usbTransferBlocked"] as? Boolean)?.let { prefs.usbLocked = it }
                (locks["dateTimeLocked"] as? Boolean)?.let { prefs.dateTimeLocked = it }
                (locks["screenCaptureDisabled"] as? Boolean)?.let { prefs.screenCaptureDisabled = it }
                (locks["keepScreenAwake"] as? Boolean)?.let { prefs.stayAwake = it }
                (locks["blockPasswordClipboard"] as? Boolean)?.let { prefs.blockPasswordClipboard = it }
            }

            @Suppress("UNCHECKED_CAST")
            val shields = remote["blockerShields"] as? Map<String, Any?>
            if (shields != null) {
                (shields["blockAllInAppBrowsers"] as? Boolean)?.let { prefs.blockAllInAppBrowsers = it }
                (shields["blockUnsupportedBrowsers"] as? Boolean)?.let { prefs.blockUnsupportedBrowsers = it }
                (shields["blockShortFormFeeds"] as? Boolean)?.let { prefs.blockShortFormFeeds = it }
                (shields["familyDnsMode"] as? String)?.let { prefs.privateDnsMode = fromCloudFamilyDnsMode(it) }
                (shields["blockedKeywords"] as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.lowercase()?.takeIf { s -> s.isNotEmpty() } }
                    ?.toSet()
                    ?.let { prefs.setBlockedKeywords(it) }
                (shields["inAppBrowserWhitelist"] as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    ?.let { prefs.setInAppBrowserWhitelist(it) }
            }

            (remote["vpnDnsEnabled"] as? Boolean)?.let { prefs.vpnDnsEnabled = it }
            (remote["essentialUtilityExemptions"] as? Boolean)?.let { prefs.essentialUtilityExemptions = it }
            (remote["monochromeLauncher"] as? Boolean)?.let { prefs.monochromeLauncher = it }
            if (!com.kiosk.launcher.admin.ReleaseFrictionPolicy.isRemotePreReset(remoteUpdated)) {
                (remote["releaseMode"] as? String)?.let { prefs.releaseMode = it }
                (remote["coolOffDelayMinutes"] as? Number)?.toInt()?.let { prefs.coolOffDelayMinutes = it }
            }
            (remote["trustedWifiSsids"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.toSet()
                ?.let { prefs.setTrustedWifiSsids(it) }
        }

        prefs.logPolicy("Synced remote policy update from web console")
        return true
    }

    fun applyRemoteSelfImprovementIfNewer(
        prefs: KioskPreferences,
        repo: SelfImprovementRepository,
        remote: Map<String, Any?>,
        lastSyncedMs: Long
    ): Boolean {
        val modifiedBy = remote["lastModifiedBy"] as? String ?: return false
        if (modifiedBy != "web_simulator" && modifiedBy != "pc_web") return false
        val remoteUpdated = (remote["updatedAtMs"] as? Number)?.toLong() ?: 0L
        if (remoteUpdated <= 0L || remoteUpdated <= lastSyncedMs) return false

        val cleanStreak = (remote["cleanStreakDays"] as? Number)?.toInt() ?: prefs.streak
        val longestStreak = (remote["longestCleanStreakDays"] as? Number)?.toInt() ?: prefs.bestStreak
        val lastCleanDay = isoToEpochDay(remote["lastCleanDateIso"] as? String) ?: prefs.lastCleanDay
        val cleanDays = (remote["cleanDaysHistory"] as? List<*>)
            ?.mapNotNull { isoToEpochDay(it as? String) }
            ?: repo.cleanDays().toList()
        val urgeVictories = (remote["urgeVictories"] as? Number)?.toInt() ?: repo.urgeVictories
        val why = (remote["whyIStarted"] as? String) ?: repo.whyIStarted

        val habits = (remote["habits"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val days = (m["completedDates"] as? List<*>)?.mapNotNull { isoToEpochDay(it as? String) }.orEmpty()
            Habit(
                id = (m["id"] as? String).orEmpty(),
                title = title,
                category = (m["category"] as? String) ?: HabitCategories.RECOVERY,
                days = days
            )
        } ?: repo.habits()

        val tasks = (remote["tasks"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            Task(
                id = (m["id"] as? String).orEmpty(),
                title = title,
                priority = (m["priority"] as? String) ?: TaskPriorities.MEDIUM,
                dueTime = (m["dueTime"] as? String).orEmpty(),
                done = (m["completed"] as? Boolean) ?: false,
                dueDate = (m["dueDate"] as? String).orEmpty(),
                category = (m["category"] as? String)?.ifBlank { TaskCategories.GENERAL } ?: TaskCategories.GENERAL
            )
        } ?: repo.tasks()

        val goals = (remote["goals"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val ms = (m["milestones"] as? List<*>)?.mapNotNull { rawMs ->
                val mm = rawMs as? Map<*, *> ?: return@mapNotNull null
                val mTitle = (mm["title"] as? String)?.trim().orEmpty()
                if (mTitle.isEmpty()) return@mapNotNull null
                Milestone(
                    id = (mm["id"] as? String).orEmpty(),
                    title = mTitle,
                    done = (mm["done"] as? Boolean) ?: false
                )
            }.orEmpty()
            Goal(
                id = (m["id"] as? String).orEmpty(),
                title = title,
                category = (m["category"] as? String) ?: GoalCategories.RECOVERY,
                targetDate = (m["targetDate"] as? String).orEmpty(),
                why = (m["whyItMatters"] as? String).orEmpty(),
                milestones = ms
            )
        } ?: repo.goals()

        val notes = (remote["notes"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty()
            val rawHtml = (m["htmlContent"] as? String).orEmpty()
            val safeHtml = RichNoteHtml.ensureHtml(rawHtml)
            if (title.isEmpty() && RichNoteHtml.isEmptyContent(safeHtml)) return@mapNotNull null
            val remoteTags = (m["tags"] as? List<*>)
                ?.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: emptyList()
            Note(
                id = (m["id"] as? String).orEmpty(),
                title = title.ifEmpty { "Untitled" },
                body = safeHtml,
                notebook = (m["notebook"] as? String) ?: Notebooks.NOTES,
                pinned = (m["pinned"] as? Boolean) ?: false,
                updatedDay = isoToEpochDay(m["updatedAt"] as? String) ?: prefs.today(),
                tags = NoteHelpers.normalizeTags(remoteTags),
                fontFamily = RichNoteHtml.normalizeFontFamily(m["fontFamily"] as? String),
                fontSize = RichNoteHtml.normalizeFontSize(m["fontSize"] as? String)
            )
        } ?: repo.notes()

        val slips = (remote["slipLogs"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val day = isoToEpochDay(m["date"] as? String)
            SlipLog(
                id = (m["id"] as? String).orEmpty(),
                atMs = if (day != null) day * 86_400_000L else System.currentTimeMillis(),
                trigger = (m["trigger"] as? String).orEmpty(),
                reflection = (m["reflection"] as? String).orEmpty(),
                previousStreakDays = (m["keptBestStreak"] as? Number)?.toInt() ?: 0
            )
        } ?: repo.slipLogs()

        repo.replaceStateFromCloud(
            cleanStreakDays = cleanStreak,
            longestCleanStreakDays = longestStreak,
            lastCleanDay = lastCleanDay,
            cleanDays = cleanDays,
            urgeVictoriesCount = urgeVictories,
            whyText = why,
            habits = habits,
            tasks = tasks,
            goals = goals,
            notes = notes,
            slipLogs = slips
        )
        return true
    }
}
