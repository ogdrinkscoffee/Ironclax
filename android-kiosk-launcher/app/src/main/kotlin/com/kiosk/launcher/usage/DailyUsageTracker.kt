package com.kiosk.launcher.usage

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import com.kiosk.launcher.data.DailyUsageEntry
import com.kiosk.launcher.data.KioskPreferences
import java.util.Calendar

data class RawUsageSample(
    val packageName: String,
    val firstTimeStamp: Long,
    val lastTimeStamp: Long,
    val totalTimeInForegroundMs: Long
)

data class DailyUsagePoint(
    val date: String,
    val label: String,
    val screenTimeSeconds: Int,
    val blockedEvents: Int
)

data class WeeklyUsageSummary(
    val days: List<DailyUsagePoint>,
    val totalScreenTimeSeconds: Int,
    val averageScreenTimeSeconds: Int,
    val totalBlockedEvents: Int,
    val blockedToday: Int,
    val hasUsagePermission: Boolean
)

/**
 * Aggregates real Android screen-time telemetry ([UsageStatsManager]) and
 * persisted daily block counts into a canonical 7-day analytics series.
 */
object DailyUsageTracker {

    private const val TAG = "DailyUsageTracker"
    const val WINDOW_DAYS = 7

    fun isUsageStatsGranted(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun lastNDates(count: Int = WINDOW_DAYS, nowMs: Long = System.currentTimeMillis()): List<String> {
        val safeCount = count.coerceIn(1, KioskPreferences.MAX_DAILY_USAGE_HISTORY_DAYS)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(safeCount - 1))
        }
        val dates = ArrayList<String>(safeCount)
        for (i in 0 until safeCount) {
            dates += KioskPreferences.localDateIso(cal.timeInMillis)
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return dates
    }

    fun shortLabel(isoDate: String): String =
        if (isoDate.length >= 10) isoDate.substring(5, 10) else isoDate

    fun formatDurationCompact(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        if (clamped == 0) return "0m"
        if (clamped < 60) return "${clamped}s"
        val totalMinutes = clamped / 60
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours == 0 -> "${mins}m"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }

    fun windowStartMidnightMs(days: Int = WINDOW_DAYS, nowMs: Long = System.currentTimeMillis()): Long {
        val safeDays = days.coerceIn(1, KioskPreferences.MAX_DAILY_USAGE_HISTORY_DAYS)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(safeDays - 1))
        }
        return cal.timeInMillis
    }

    fun aggregateUsageSamplesByDate(
        samples: List<RawUsageSample>,
        ownPackage: String,
        days: Int = WINDOW_DAYS,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Int> {
        val validDates = lastNDates(days, nowMs).toSet()
        val startMs = windowStartMidnightMs(days, nowMs)
        val totals = linkedMapOf<String, Long>()
        for (sample in samples) {
            if (sample.packageName == ownPackage) continue
            if (sample.totalTimeInForegroundMs <= 0L) continue
            val anchorMs = when {
                sample.firstTimeStamp in startMs..nowMs && sample.lastTimeStamp >= sample.firstTimeStamp ->
                    (sample.firstTimeStamp + minOf(sample.lastTimeStamp, nowMs)) / 2L
                sample.lastTimeStamp > 0L -> sample.lastTimeStamp
                else -> sample.firstTimeStamp
            }
            val dateKey = KioskPreferences.localDateIso(anchorMs)
            if (dateKey !in validDates) continue
            totals[dateKey] = (totals[dateKey] ?: 0L) + (sample.totalTimeInForegroundMs / 1000L)
        }
        return totals.mapValues { (_, secs) ->
            secs.coerceIn(0L, KioskPreferences.MAX_DAILY_SCREEN_TIME_SECONDS.toLong()).toInt()
        }
    }

    fun aggregatePackageSecondsForDate(
        samples: List<RawUsageSample>,
        ownPackage: String,
        targetDateIso: String,
        windowStartMs: Long,
        nowMs: Long
    ): Map<String, Long> {
        val byPkg = linkedMapOf<String, Long>()
        for (sample in samples) {
            val pkg = sample.packageName.trim()
            if (pkg.isEmpty() || pkg == ownPackage) continue
            if (sample.totalTimeInForegroundMs <= 0L) continue
            val anchorMs = when {
                sample.firstTimeStamp in windowStartMs..nowMs && sample.lastTimeStamp >= sample.firstTimeStamp ->
                    (sample.firstTimeStamp + minOf(sample.lastTimeStamp, nowMs)) / 2L
                sample.lastTimeStamp > 0L -> sample.lastTimeStamp
                else -> sample.firstTimeStamp
            }
            if (KioskPreferences.localDateIso(anchorMs) != targetDateIso) continue
            val secs = (sample.totalTimeInForegroundMs / 1000L)
                .coerceIn(0L, KioskPreferences.MAX_DAILY_SCREEN_TIME_SECONDS.toLong())
            byPkg[pkg] = ((byPkg[pkg] ?: 0L) + secs)
                .coerceAtMost(KioskPreferences.MAX_DAILY_SCREEN_TIME_SECONDS.toLong())
        }
        return byPkg.entries
            .sortedByDescending { it.value }
            .take(100)
            .associate { it.key.take(160) to it.value }
    }

    fun queryUsageStatsScreenTimeByDate(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        days: Int = WINDOW_DAYS
    ): Map<String, Int> {
        if (!isUsageStatsGranted(context)) return emptyMap()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val startMs = windowStartMidnightMs(days, nowMs)
        return try {
            val samples = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMs, nowMs)
                .orEmpty()
                .map { stat ->
                    RawUsageSample(
                        packageName = stat.packageName.orEmpty(),
                        firstTimeStamp = stat.firstTimeStamp,
                        lastTimeStamp = stat.lastTimeStamp,
                        totalTimeInForegroundMs = stat.totalTimeInForeground
                    )
                }
            aggregateUsageSamplesByDate(
                samples = samples,
                ownPackage = context.packageName,
                days = days,
                nowMs = nowMs
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed querying UsageStatsManager: ${e.message}")
            emptyMap()
        }
    }

    fun queryTodayPackageUsageSeconds(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, Long> {
        if (!isUsageStatsGranted(context)) return emptyMap()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyMap()
        val today = KioskPreferences.localDateIso(nowMs)
        val todayStartMs = windowStartMidnightMs(days = 1, nowMs = nowMs)
        return try {
            val samples = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, todayStartMs, nowMs)
                .orEmpty()
                .map { stat ->
                    RawUsageSample(
                        packageName = stat.packageName.orEmpty(),
                        firstTimeStamp = stat.firstTimeStamp,
                        lastTimeStamp = stat.lastTimeStamp,
                        totalTimeInForegroundMs = stat.totalTimeInForeground
                    )
                }
            aggregatePackageSecondsForDate(
                samples = samples,
                ownPackage = context.packageName,
                targetDateIso = today,
                windowStartMs = todayStartMs,
                nowMs = nowMs
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed querying today package usage: ${e.message}")
            emptyMap()
        }
    }

    fun merge7DayAnalytics(
        usageStatsByDate: Map<String, Int>,
        persistedHistory: List<DailyUsageEntry>,
        hasUsagePermission: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): WeeklyUsageSummary {
        val dates = lastNDates(WINDOW_DAYS, nowMs)
        val historyByDate = persistedHistory.associateBy { it.date }
        val points = dates.map { date ->
            val persisted = historyByDate[date]
            val usageSecs = usageStatsByDate[date] ?: 0
            val mergedSecs = maxOf(usageSecs, persisted?.screenTimeSeconds ?: 0)
                .coerceIn(0, KioskPreferences.MAX_DAILY_SCREEN_TIME_SECONDS)
            val blocks = (persisted?.blockedEvents ?: 0)
                .coerceIn(0, KioskPreferences.MAX_DAILY_BLOCK_EVENTS)
            DailyUsagePoint(
                date = date,
                label = shortLabel(date),
                screenTimeSeconds = mergedSecs,
                blockedEvents = blocks
            )
        }
        val totalScreen = points.sumOf { it.screenTimeSeconds }
        val totalBlocks = points.sumOf { it.blockedEvents }
        val blockedToday = points.lastOrNull()?.blockedEvents ?: 0
        return WeeklyUsageSummary(
            days = points,
            totalScreenTimeSeconds = totalScreen,
            averageScreenTimeSeconds = totalScreen / WINDOW_DAYS,
            totalBlockedEvents = totalBlocks,
            blockedToday = blockedToday,
            hasUsagePermission = hasUsagePermission
        )
    }

    fun buildWeeklySummary(
        context: Context,
        prefs: KioskPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): WeeklyUsageSummary {
        val granted = isUsageStatsGranted(context)
        val usageByDate = if (granted) {
            queryUsageStatsScreenTimeByDate(context, nowMs = nowMs, days = WINDOW_DAYS)
        } else {
            emptyMap()
        }
        val today = KioskPreferences.localDateIso(nowMs)
        val todayUsage = usageByDate[today] ?: 0
        if (todayUsage > 0) {
            prefs.recordScreenTimeSeconds(todayUsage, nowMs)
        }
        return merge7DayAnalytics(
            usageStatsByDate = usageByDate,
            persistedHistory = prefs.dailyUsageHistory(),
            hasUsagePermission = granted,
            nowMs = nowMs
        )
    }

    fun buildHistoryForSync(
        context: Context,
        prefs: KioskPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): List<DailyUsageEntry> {
        val granted = isUsageStatsGranted(context)
        val usageByDate = if (granted) {
            queryUsageStatsScreenTimeByDate(
                context,
                nowMs = nowMs,
                days = KioskPreferences.MAX_DAILY_USAGE_HISTORY_DAYS
            )
        } else {
            emptyMap()
        }
        val merged = prefs.dailyUsageHistory().associateBy { it.date }.toMutableMap()
        for ((date, secs) in usageByDate) {
            val prev = merged[date]
            merged[date] = DailyUsageEntry(
                date = date,
                screenTimeSeconds = maxOf(prev?.screenTimeSeconds ?: 0, secs)
                    .coerceIn(0, KioskPreferences.MAX_DAILY_SCREEN_TIME_SECONDS),
                blockedEvents = prev?.blockedEvents ?: 0
            )
        }
        val recentDates = lastNDates(KioskPreferences.MAX_DAILY_USAGE_HISTORY_DAYS, nowMs)
        for (date in recentDates) {
            if (date !in merged && (usageByDate[date] ?: 0) > 0) {
                merged[date] = DailyUsageEntry(
                    date = date,
                    screenTimeSeconds = usageByDate[date] ?: 0,
                    blockedEvents = 0
                )
            }
        }
        return KioskPreferences.normalizeDailyUsageEntries(merged.values.toList())
    }
}
