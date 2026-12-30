package com.kiosk.launcher.sync

import android.content.Context
import android.os.Build
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.Goal
import com.kiosk.launcher.selfimprovement.GoalActivityEntry
import com.kiosk.launcher.selfimprovement.GoalAutoRollupConfig
import com.kiosk.launcher.selfimprovement.GoalCategories
import com.kiosk.launcher.selfimprovement.GoalHorizons
import com.kiosk.launcher.selfimprovement.GoalStatuses
import com.kiosk.launcher.selfimprovement.GoalTemplate
import com.kiosk.launcher.selfimprovement.GoalWeeklyCheckIn
import com.kiosk.launcher.selfimprovement.GoalWoop
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.Habit
import com.kiosk.launcher.selfimprovement.HabitCategories
import com.kiosk.launcher.selfimprovement.HabitLogEntry
import com.kiosk.launcher.selfimprovement.HabitModes
import com.kiosk.launcher.selfimprovement.HabitRelapseEntry
import com.kiosk.launcher.selfimprovement.HabitScheduleTypes
import com.kiosk.launcher.selfimprovement.HabitSettings
import com.kiosk.launcher.selfimprovement.HabitStack
import com.kiosk.launcher.selfimprovement.HabitStackStep
import com.kiosk.launcher.selfimprovement.HabitTargetTypes
import com.kiosk.launcher.selfimprovement.HabitTimeOfDay
import com.kiosk.launcher.selfimprovement.Milestone
import com.kiosk.launcher.selfimprovement.Note
import com.kiosk.launcher.selfimprovement.NoteHelpers
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.RichNoteHtml
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.SlipLog
import com.kiosk.launcher.selfimprovement.SmartTaskFilter
import com.kiosk.launcher.selfimprovement.SmartTaskFilterCriteria
import com.kiosk.launcher.selfimprovement.SubHabit
import com.kiosk.launcher.selfimprovement.Task
import com.kiosk.launcher.selfimprovement.TaskCategories
import com.kiosk.launcher.selfimprovement.TaskEnergyLevels
import com.kiosk.launcher.selfimprovement.TaskLink
import com.kiosk.launcher.selfimprovement.TaskPriorities
import com.kiosk.launcher.selfimprovement.TaskRecurrence
import com.kiosk.launcher.selfimprovement.TaskTemplate
import com.kiosk.launcher.selfimprovement.EisenhowerQuadrants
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
            "appTimeLimits" to AppTimerPolicy.deriveLegacyLimits(prefs.appTimerPolicy(), nowMs).mapValues { it.value.toLong() },
            "appTimerPolicy" to AppTimerPolicy.policyToMap(prefs.appTimerPolicy()),
            "allowedSchedulePolicy" to com.kiosk.launcher.admin.GuardSuitePolicy.allowedScheduleToMap(prefs.allowedSchedulePolicy()),
            "blockScreenPolicy" to com.kiosk.launcher.admin.GuardSuitePolicy.blockScreenToMap(prefs.blockScreenPolicy()),
            "focusProfilesPolicy" to com.kiosk.launcher.admin.GuardSuitePolicy.focusProfilesToMap(prefs.focusProfilesPolicy()),
            "shieldSuitePolicy" to com.kiosk.launcher.admin.GuardSuitePolicy.shieldSuiteToMap(prefs.shieldSuitePolicy()),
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
                "completedDates" to h.days.distinct().sorted().takeLast(180).map(::epochDayToIso).filter { it.isNotEmpty() },
                "mode" to h.mode,
                "targetType" to h.targetType,
                "targetValue" to h.targetValue,
                "minTargetValue" to h.minTargetValue,
                "targetUnit" to h.targetUnit.take(20),
                "timeOfDay" to h.timeOfDay,
                "scheduleType" to h.scheduleType,
                "scheduleWeekdays" to h.scheduleWeekdays,
                "weeklyTarget" to h.weeklyTarget.coerceIn(1, 7),
                "intervalDays" to h.intervalDays.coerceAtLeast(1),
                "reminderTimes" to h.reminderTimes.take(6),
                "logs" to h.logs.take(180).map { l ->
                    linkedMapOf<String, Any>(
                        "date" to l.date,
                        "status" to l.status,
                        "note" to l.note.take(240),
                        "mood" to l.mood.take(20),
                        "trigger" to l.trigger.take(120)
                    ).apply { if (l.value != null) put("value", l.value) }
                },
                "relapseLogs" to h.relapseLogs.take(40).map { r ->
                    linkedMapOf("id" to r.id, "date" to r.date, "trigger" to r.trigger.take(120), "note" to r.note.take(240))
                },
                "freezeDays" to h.freezeDays.take(60),
                "subHabits" to h.subHabits.sortedBy { it.sortOrder }.take(20).mapIndexed { idx, s ->
                    linkedMapOf<String, Any>(
                        "id" to s.id.trim().take(80),
                        "title" to s.title.trim().take(120),
                        "note" to s.note.trim().take(240),
                        "doneDates" to s.doneDates.map { it.trim() }
                            .filter { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }
                            .distinct().sorted().takeLast(180),
                        "sortOrder" to idx
                    )
                },
                "linkedFocusMinutes" to h.linkedFocusMinutes.coerceIn(0, 240),
                "autoCompleteOnFocus" to h.autoCompleteOnFocus,
                "icon" to h.icon.take(4),
                "accentColor" to h.accentColor,
                "tags" to h.tags.take(8),
                "sortOrder" to h.sortOrder,
                "archived" to h.archived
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
                "completed" to t.done,
                "parentTaskId" to t.parentTaskId.take(80),
                "blockedByIds" to t.blockedByIds.take(12),
                "estimatedMinutes" to t.estimatedMinutes.coerceAtLeast(0),
                "actualMinutes" to t.actualMinutes.coerceAtLeast(0),
                "timeBlockStart" to t.timeBlockStart.take(8),
                "timeBlockEnd" to t.timeBlockEnd.take(8),
                "startDate" to t.startDate.take(16),
                "recurrenceRule" to t.recurrenceRule.ifBlank { TaskRecurrence.NONE },
                "recurrenceIntervalDays" to t.recurrenceIntervalDays.coerceAtLeast(1),
                "notesHtml" to RichNoteHtml.ensureHtml(t.notesHtml).take(6000),
                "links" to t.links.filter { GrowthEngines.isSafeHttpUrl(it.url) }.take(12).map { linkedMapOf("title" to it.title.take(80), "url" to it.url.take(500)) },
                "tags" to t.tags.take(8),
                "energyLevel" to t.energyLevel,
                "contextTag" to t.contextTag.take(24),
                "isInbox" to t.isInbox,
                "reminderAtIso" to t.reminderAtIso.take(32),
                "eisenhowerQuadrant" to t.eisenhowerQuadrant,
                "completedAtIso" to t.completedAtIso.take(20),
                "archived" to t.archived,
                "linkedGoalIds" to t.linkedGoalIds.take(10),
                "linkedHabitIds" to t.linkedHabitIds.take(10),
                "linkedNoteIds" to t.linkedNoteIds.take(10),
                "sortOrder" to t.sortOrder
            )
        }

        val goalsPayload = repo.goals().take(40).map { g ->
            linkedMapOf<String, Any>(
                "id" to g.id.take(80),
                "title" to g.title.trim().take(140),
                "category" to g.category.ifBlank { GoalCategories.RECOVERY },
                "targetDate" to g.targetDate.trim().take(20),
                "whyItMatters" to g.why.trim().take(400),
                "parentGoalId" to g.parentGoalId.take(80),
                "horizon" to g.horizon,
                "status" to g.status,
                "isNorthStar" to g.isNorthStar,
                "coverBanner" to GrowthEngines.sanitizeCoverBanner(g.coverBanner),
                "icon" to g.icon.take(4),
                "accentColor" to g.accentColor,
                "rewardNote" to g.rewardNote.take(240),
                "linkedHabitIds" to g.linkedHabitIds.take(12),
                "linkedTaskIds" to g.linkedTaskIds.take(20),
                "linkedNoteIds" to g.linkedNoteIds.take(12),
                "weeklyCheckIns" to g.weeklyCheckIns.take(24).map { linkedMapOf("date" to it.date, "confidence" to it.confidence, "progressPercent" to it.progressPercent, "note" to it.note.take(240)) },
                "activityLog" to g.activityLog.take(40).map { linkedMapOf("atIso" to it.atIso, "summary" to it.summary.take(120)) },
                "checkInWeekday" to g.checkInWeekday.coerceIn(0, 6),
                "sortOrder" to g.sortOrder,
                "milestones" to g.milestones.take(30).map { m ->
                    linkedMapOf<String, Any>(
                        "id" to m.id.take(80),
                        "title" to m.title.trim().take(120),
                        "done" to m.done,
                        "weight" to m.weight.coerceIn(1, 10),
                        "dueDate" to m.dueDate.take(16),
                        "kind" to m.kind,
                        "currentValue" to m.currentValue,
                        "targetValue" to m.targetValue,
                        "unit" to m.unit.take(20)
                    )
                }
            ).apply {
                g.woop?.let { w -> put("woop", linkedMapOf("wish" to w.wish.take(200), "outcome" to w.outcome.take(200), "obstacle" to w.obstacle.take(200), "ifThenPlan" to w.ifThenPlan.take(240))) }
                g.autoRollup?.let { ar -> put("autoRollup", linkedMapOf("includeLinkedHabits" to ar.includeLinkedHabits, "includeLinkedTasks" to ar.includeLinkedTasks, "targetFocusHours" to ar.targetFocusHours)) }
            }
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

        val stacksPayload = repo.habitStacks().take(20).map { s ->
            linkedMapOf<String, Any>(
                "id" to s.id.take(80),
                "title" to s.title.take(80),
                "timeOfDay" to s.timeOfDay,
                "steps" to s.steps.take(16).map { linkedMapOf("habitId" to it.habitId, "durationSeconds" to it.durationSeconds, "order" to it.order) }
            )
        }
        val hs = repo.habitSettings()
        val settingsPayload = linkedMapOf<String, Any>(
            "vacationPauseEnabled" to hs.vacationPauseEnabled,
            "vacationPauseStart" to hs.vacationPauseStart.take(16),
            "vacationPauseEnd" to hs.vacationPauseEnd.take(16),
            "bonusXp" to hs.bonusXp.coerceAtLeast(0),
            "unlockedBadges" to hs.unlockedBadges.take(30)
        )
        val filtersPayload = repo.smartTaskFilters().take(20).map { f ->
            linkedMapOf<String, Any>(
                "id" to f.id.take(80),
                "name" to f.name.take(32),
                "criteria" to linkedMapOf(
                    "query" to f.criteria.query.take(80),
                    "tag" to f.criteria.tag.take(24),
                    "priority" to f.criteria.priority,
                    "energyLevel" to f.criteria.energyLevel,
                    "contextTag" to f.criteria.contextTag.take(24),
                    "status" to f.criteria.status
                )
            )
        }
        val taskTemplatesPayload = repo.taskTemplates().take(30).map { tpl ->
            linkedMapOf<String, Any>(
                "id" to tpl.id.take(80),
                "name" to tpl.name.take(40),
                "title" to tpl.title.take(140),
                "priority" to tpl.priority,
                "category" to tpl.category,
                "subtaskTitles" to tpl.subtaskTitles.take(20)
            )
        }
        val goalTemplatesPayload = repo.goalTemplates().take(20).map { tpl ->
            linkedMapOf<String, Any>(
                "id" to tpl.id.take(80),
                "name" to tpl.name.take(80),
                "category" to tpl.category,
                "horizon" to tpl.horizon,
                "whyItMatters" to tpl.whyItMatters.take(300),
                "milestoneTitles" to tpl.milestoneTitles.take(20),
                "coverBanner" to GrowthEngines.sanitizeCoverBanner(tpl.coverBanner),
                "accentColor" to tpl.accentColor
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
            "habitStacks" to stacksPayload,
            "habitSettings" to settingsPayload,
            "smartTaskFilters" to filtersPayload,
            "taskTemplates" to taskTemplatesPayload,
            "autoRolloverOverdue" to repo.autoRolloverOverdue,
            "goalTemplates" to goalTemplatesPayload,
            "northStarGoalIds" to repo.northStarGoalIds().take(3),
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

            @Suppress("UNCHECKED_CAST")
            val remoteTimerMap = remote["appTimerPolicy"] as? Map<String, Any?>
            if (remoteTimerMap != null) {
                val incomingTimer = AppTimerPolicy.policyFromMap(remoteTimerMap)
                val prevTimer = prefs.appTimerPolicy()
                val frictionActive = prefs.releaseMode != KioskPreferences.RELEASE_MODE_COOLDOWN ||
                    prefs.coolOffDelayMinutes > 0 ||
                    prefs.releaseMode == KioskPreferences.RELEASE_MODE_IRONCLAD ||
                    prefs.releaseMode == KioskPreferences.RELEASE_MODE_PARTNER_COSIGN ||
                    prefs.releaseMode == KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI
                val transition = AppTimerPolicy.decideEditTransition(
                    prev = prevTimer,
                    next = incomingTimer,
                    kioskActive = prefs.isKioskActiveNow(),
                    frictionActive = frictionActive
                )
                if (transition.allowedImmediately) {
                    prefs.saveAppTimerPolicy(incomingTimer)
                } else {
                    prefs.appendAuditEvent(
                        type = "app_timer_remote_loosening_blocked",
                        detail = "Blocked remote app timer loosening while release friction is active (${transition.looseningReasons.joinToString(", ")})"
                    )
                }
            }

            val guardFriction = prefs.releaseMode != KioskPreferences.RELEASE_MODE_COOLDOWN ||
                prefs.coolOffDelayMinutes > 0 ||
                prefs.releaseMode == KioskPreferences.RELEASE_MODE_IRONCLAD ||
                prefs.releaseMode == KioskPreferences.RELEASE_MODE_PARTNER_COSIGN ||
                prefs.releaseMode == KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI
            @Suppress("UNCHECKED_CAST")
            (remote["allowedSchedulePolicy"] as? Map<String, Any?>)?.let { raw ->
                val incoming = com.kiosk.launcher.admin.GuardSuitePolicy.allowedScheduleFromMap(raw)
                val prev = prefs.allowedSchedulePolicy()
                if (!guardFriction || !(prev.enabled && !incoming.enabled)) {
                    prefs.saveAllowedSchedulePolicy(incoming)
                } else {
                    prefs.appendAuditEvent("guard_remote_loosening_blocked", "Blocked remote disabling of Allowed App Schedules while friction is active")
                }
            }
            @Suppress("UNCHECKED_CAST")
            (remote["blockScreenPolicy"] as? Map<String, Any?>)?.let { raw ->
                prefs.saveBlockScreenPolicy(com.kiosk.launcher.admin.GuardSuitePolicy.blockScreenFromMap(raw))
            }
            @Suppress("UNCHECKED_CAST")
            (remote["focusProfilesPolicy"] as? Map<String, Any?>)?.let { raw ->
                val incoming = com.kiosk.launcher.admin.GuardSuitePolicy.focusProfilesFromMap(raw)
                val prev = prefs.focusProfilesPolicy()
                if (!guardFriction || !(prev.enabled && !incoming.enabled)) {
                    prefs.saveFocusProfilesPolicy(incoming)
                } else {
                    prefs.appendAuditEvent("guard_remote_loosening_blocked", "Blocked remote disabling of Focus Profiles while friction is active")
                }
            }
            @Suppress("UNCHECKED_CAST")
            (remote["shieldSuitePolicy"] as? Map<String, Any?>)?.let { raw ->
                val incoming = com.kiosk.launcher.admin.GuardSuitePolicy.shieldSuiteFromMap(raw)
                val prev = prefs.shieldSuitePolicy()
                val weakened = (prev.safeSearchEnabled && !incoming.safeSearchEnabled) ||
                    (prev.youtubeRestrictedMode && !incoming.youtubeRestrictedMode) ||
                    (prev.blockPrivateTabs && !incoming.blockPrivateTabs) ||
                    (prev.packAdult && !incoming.packAdult)
                if (!guardFriction || !weakened) {
                    prefs.saveShieldSuitePolicy(incoming)
                } else {
                    prefs.appendAuditEvent("guard_remote_loosening_blocked", "Blocked remote weakening of Shield Suite while friction is active")
                }
            }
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
            val logs = (m["logs"] as? List<*>)?.mapNotNull { rl ->
                val lm = rl as? Map<*, *> ?: return@mapNotNull null
                val d = (lm["date"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                HabitLogEntry(
                    date = d,
                    status = (lm["status"] as? String) ?: "full",
                    value = (lm["value"] as? Number)?.toDouble(),
                    note = (lm["note"] as? String).orEmpty(),
                    mood = (lm["mood"] as? String).orEmpty(),
                    trigger = (lm["trigger"] as? String).orEmpty()
                )
            }.orEmpty()
            val relapses = (m["relapseLogs"] as? List<*>)?.mapNotNull { rr ->
                val rm = rr as? Map<*, *> ?: return@mapNotNull null
                HabitRelapseEntry(
                    id = (rm["id"] as? String).orEmpty(),
                    date = (rm["date"] as? String).orEmpty(),
                    trigger = (rm["trigger"] as? String).orEmpty(),
                    note = (rm["note"] as? String).orEmpty()
                )
            }.orEmpty()
            val subHabits = (m["subHabits"] as? List<*>)?.mapIndexedNotNull { idx, rs ->
                val sm = rs as? Map<*, *> ?: return@mapIndexedNotNull null
                val sTitle = (sm["title"] as? String)?.trim().orEmpty()
                if (sTitle.isEmpty()) return@mapIndexedNotNull null
                val doneDates = (sm["doneDates"] as? List<*>)
                    ?.mapNotNull { (it as? String)?.trim()?.takeIf { d -> d.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) } }
                    ?.distinct()
                    ?.sorted()
                    ?.takeLast(180)
                    .orEmpty()
                SubHabit(
                    id = ((sm["id"] as? String)?.trim().orEmpty()).ifEmpty { "sh-$idx" }.take(80),
                    title = sTitle.take(120),
                    note = (sm["note"] as? String)?.trim().orEmpty().take(240),
                    doneDates = doneDates,
                    sortOrder = (sm["sortOrder"] as? Number)?.toInt() ?: idx
                )
            }?.sortedBy { it.sortOrder }?.take(20).orEmpty()
            Habit(
                id = (m["id"] as? String).orEmpty(),
                title = title,
                category = (m["category"] as? String) ?: HabitCategories.RECOVERY,
                days = days,
                weeklyTarget = (m["weeklyTarget"] as? Number)?.toInt()?.coerceIn(1, 7) ?: 7,
                mode = (m["mode"] as? String) ?: HabitModes.BUILD,
                targetType = (m["targetType"] as? String) ?: HabitTargetTypes.BOOLEAN,
                targetValue = (m["targetValue"] as? Number)?.toDouble() ?: 1.0,
                minTargetValue = (m["minTargetValue"] as? Number)?.toDouble() ?: 1.0,
                targetUnit = (m["targetUnit"] as? String).orEmpty(),
                timeOfDay = (m["timeOfDay"] as? String) ?: HabitTimeOfDay.ANYTIME,
                scheduleType = (m["scheduleType"] as? String) ?: HabitScheduleTypes.DAILY,
                scheduleWeekdays = (m["scheduleWeekdays"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }.orEmpty(),
                intervalDays = (m["intervalDays"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1,
                reminderTimes = (m["reminderTimes"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                logs = logs,
                relapseLogs = relapses,
                freezeDays = (m["freezeDays"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                subHabits = subHabits,
                linkedFocusMinutes = (m["linkedFocusMinutes"] as? Number)?.toInt() ?: 0,
                autoCompleteOnFocus = (m["autoCompleteOnFocus"] as? Boolean) ?: false,
                icon = (m["icon"] as? String).orEmpty(),
                accentColor = (m["accentColor"] as? String) ?: "#0284c7",
                tags = (m["tags"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                sortOrder = (m["sortOrder"] as? Number)?.toInt() ?: 0,
                archived = (m["archived"] as? Boolean) ?: false
            )
        } ?: repo.habits()

        val tasks = (remote["tasks"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val links = (m["links"] as? List<*>)?.mapNotNull { rl ->
                val lm = rl as? Map<*, *> ?: return@mapNotNull null
                val url = (lm["url"] as? String).orEmpty()
                if (GrowthEngines.isSafeHttpUrl(url)) TaskLink((lm["title"] as? String) ?: url, url) else null
            }.orEmpty()
            Task(
                id = (m["id"] as? String).orEmpty(),
                title = title,
                priority = (m["priority"] as? String) ?: TaskPriorities.MEDIUM,
                dueTime = (m["dueTime"] as? String).orEmpty(),
                done = (m["completed"] as? Boolean) ?: false,
                dueDate = (m["dueDate"] as? String).orEmpty(),
                category = (m["category"] as? String)?.ifBlank { TaskCategories.GENERAL } ?: TaskCategories.GENERAL,
                parentTaskId = (m["parentTaskId"] as? String).orEmpty(),
                blockedByIds = (m["blockedByIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                estimatedMinutes = (m["estimatedMinutes"] as? Number)?.toInt() ?: 0,
                actualMinutes = (m["actualMinutes"] as? Number)?.toInt() ?: 0,
                timeBlockStart = (m["timeBlockStart"] as? String).orEmpty(),
                timeBlockEnd = (m["timeBlockEnd"] as? String).orEmpty(),
                startDate = (m["startDate"] as? String).orEmpty(),
                recurrenceRule = (m["recurrenceRule"] as? String) ?: TaskRecurrence.NONE,
                recurrenceIntervalDays = (m["recurrenceIntervalDays"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1,
                notesHtml = (m["notesHtml"] as? String).orEmpty(),
                links = links,
                tags = (m["tags"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                energyLevel = (m["energyLevel"] as? String) ?: TaskEnergyLevels.NONE,
                contextTag = (m["contextTag"] as? String).orEmpty(),
                isInbox = (m["isInbox"] as? Boolean) ?: false,
                reminderAtIso = (m["reminderAtIso"] as? String).orEmpty(),
                eisenhowerQuadrant = (m["eisenhowerQuadrant"] as? String) ?: EisenhowerQuadrants.AUTO,
                completedAtIso = (m["completedAtIso"] as? String).orEmpty(),
                archived = (m["archived"] as? Boolean) ?: false,
                linkedGoalIds = (m["linkedGoalIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                linkedHabitIds = (m["linkedHabitIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                linkedNoteIds = (m["linkedNoteIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                sortOrder = (m["sortOrder"] as? Number)?.toInt() ?: 0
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
                    done = (mm["done"] as? Boolean) ?: false,
                    weight = (mm["weight"] as? Number)?.toInt()?.coerceIn(1, 10) ?: 1,
                    dueDate = (mm["dueDate"] as? String).orEmpty(),
                    kind = (mm["kind"] as? String) ?: "checklist",
                    currentValue = (mm["currentValue"] as? Number)?.toDouble() ?: 0.0,
                    targetValue = (mm["targetValue"] as? Number)?.toDouble() ?: 1.0,
                    unit = (mm["unit"] as? String).orEmpty()
                )
            }.orEmpty()
            val wm = m["woop"] as? Map<*, *>
            val woop = wm?.let {
                GoalWoop((it["wish"] as? String).orEmpty(), (it["outcome"] as? String).orEmpty(), (it["obstacle"] as? String).orEmpty(), (it["ifThenPlan"] as? String).orEmpty())
            }
            val arm = m["autoRollup"] as? Map<*, *>
            val rollup = arm?.let {
                GoalAutoRollupConfig((it["includeLinkedHabits"] as? Boolean) ?: true, (it["includeLinkedTasks"] as? Boolean) ?: true, (it["targetFocusHours"] as? Number)?.toInt() ?: 0)
            }
            val checkIns = (m["weeklyCheckIns"] as? List<*>)?.mapNotNull { rc ->
                val cm = rc as? Map<*, *> ?: return@mapNotNull null
                GoalWeeklyCheckIn((cm["date"] as? String).orEmpty(), (cm["confidence"] as? Number)?.toInt() ?: 7, (cm["progressPercent"] as? Number)?.toInt() ?: 0, (cm["note"] as? String).orEmpty())
            }.orEmpty()
            val acts = (m["activityLog"] as? List<*>)?.mapNotNull { ra ->
                val am = ra as? Map<*, *> ?: return@mapNotNull null
                GoalActivityEntry((am["atIso"] as? String).orEmpty(), (am["summary"] as? String).orEmpty())
            }.orEmpty()
            Goal(
                id = (m["id"] as? String).orEmpty(),
                title = title,
                category = (m["category"] as? String) ?: GoalCategories.RECOVERY,
                targetDate = (m["targetDate"] as? String).orEmpty(),
                why = (m["whyItMatters"] as? String).orEmpty(),
                milestones = ms,
                parentGoalId = (m["parentGoalId"] as? String).orEmpty(),
                horizon = (m["horizon"] as? String) ?: GoalHorizons.QUARTERLY,
                status = (m["status"] as? String) ?: GoalStatuses.ACTIVE,
                isNorthStar = (m["isNorthStar"] as? Boolean) ?: false,
                coverBanner = GrowthEngines.sanitizeCoverBanner(m["coverBanner"] as? String),
                icon = (m["icon"] as? String).orEmpty(),
                accentColor = (m["accentColor"] as? String) ?: "#0284c7",
                woop = woop,
                rewardNote = (m["rewardNote"] as? String).orEmpty(),
                autoRollup = rollup,
                linkedHabitIds = (m["linkedHabitIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                linkedTaskIds = (m["linkedTaskIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                linkedNoteIds = (m["linkedNoteIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                weeklyCheckIns = checkIns,
                activityLog = acts,
                checkInWeekday = (m["checkInWeekday"] as? Number)?.toInt() ?: 0,
                sortOrder = (m["sortOrder"] as? Number)?.toInt() ?: 0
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

        val stacks = (remote["habitStacks"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val steps = (m["steps"] as? List<*>)?.mapIndexedNotNull { idx, rs ->
                val sm = rs as? Map<*, *> ?: return@mapIndexedNotNull null
                HabitStackStep((sm["habitId"] as? String).orEmpty(), (sm["durationSeconds"] as? Number)?.toInt() ?: 180, (sm["order"] as? Number)?.toInt() ?: idx)
            }.orEmpty()
            HabitStack((m["id"] as? String).orEmpty(), (m["title"] as? String).orEmpty(), (m["timeOfDay"] as? String) ?: HabitTimeOfDay.MORNING, steps)
        }
        val hsMap = remote["habitSettings"] as? Map<*, *>
        val habitSettings = hsMap?.let {
            HabitSettings(
                vacationPauseEnabled = (it["vacationPauseEnabled"] as? Boolean) ?: false,
                vacationPauseStart = (it["vacationPauseStart"] as? String).orEmpty(),
                vacationPauseEnd = (it["vacationPauseEnd"] as? String).orEmpty(),
                bonusXp = (it["bonusXp"] as? Number)?.toInt() ?: 0,
                unlockedBadges = (it["unlockedBadges"] as? List<*>)?.mapNotNull { b -> b as? String }.orEmpty()
            )
        }
        val smartFilters = (remote["smartTaskFilters"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val cm = m["criteria"] as? Map<*, *>
            SmartTaskFilter(
                id = (m["id"] as? String).orEmpty(),
                name = (m["name"] as? String).orEmpty(),
                criteria = SmartTaskFilterCriteria(
                    query = (cm?.get("query") as? String).orEmpty(),
                    tag = (cm?.get("tag") as? String).orEmpty(),
                    priority = (cm?.get("priority") as? String).orEmpty(),
                    energyLevel = (cm?.get("energyLevel") as? String).orEmpty(),
                    contextTag = (cm?.get("contextTag") as? String).orEmpty(),
                    status = (cm?.get("status") as? String) ?: "active"
                )
            )
        }
        val taskTemplates = (remote["taskTemplates"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            TaskTemplate(
                id = (m["id"] as? String).orEmpty(),
                name = (m["name"] as? String).orEmpty(),
                title = (m["title"] as? String).orEmpty(),
                priority = (m["priority"] as? String) ?: TaskPriorities.MEDIUM,
                category = (m["category"] as? String) ?: TaskCategories.GENERAL,
                subtaskTitles = (m["subtaskTitles"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
            )
        }
        val goalTemplates = (remote["goalTemplates"] as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            GoalTemplate(
                id = (m["id"] as? String).orEmpty(),
                name = (m["name"] as? String).orEmpty(),
                category = (m["category"] as? String) ?: GoalCategories.RECOVERY,
                horizon = (m["horizon"] as? String) ?: GoalHorizons.QUARTERLY,
                whyItMatters = (m["whyItMatters"] as? String).orEmpty(),
                milestoneTitles = (m["milestoneTitles"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
                coverBanner = GrowthEngines.sanitizeCoverBanner(m["coverBanner"] as? String),
                accentColor = (m["accentColor"] as? String) ?: "#0284c7"
            )
        }
        val northStarIds = (remote["northStarGoalIds"] as? List<*>)?.mapNotNull { it as? String }?.take(3)
        val autoRollover = remote["autoRolloverOverdue"] as? Boolean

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
            slipLogs = slips,
            habitStacks = stacks,
            habitSettings = habitSettings,
            smartTaskFilters = smartFilters,
            taskTemplates = taskTemplates,
            autoRollover = autoRollover,
            goalTemplates = goalTemplates,
            northStarIds = northStarIds
        )
        return true
    }
}
