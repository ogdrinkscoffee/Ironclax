package com.kiosk.launcher.usage

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.data.DailyUsageEntry
import com.kiosk.launcher.data.KioskPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DailyUsageTrackerTest {

    private lateinit var context: Context
    private lateinit var prefs: KioskPreferences

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = KioskPreferences(context)
    }

    @Test
    fun merge7DayAnalyticsAlignsDatesAndMergesMaxScreenTimeWithBlocks() {
        val anchorMs = utcMillis(2026, 12, 20, 14, 30)
        val usageMap = mapOf(
            "2026-12-18" to 1800,
            "2026-12-20" to 4200
        )
        val persisted = listOf(
            DailyUsageEntry("2026-12-14", screenTimeSeconds = 600, blockedEvents = 1),
            DailyUsageEntry("2026-12-18", screenTimeSeconds = 2400, blockedEvents = 3),
            DailyUsageEntry("2026-12-20", screenTimeSeconds = 900, blockedEvents = 5)
        )

        val summary = DailyUsageTracker.merge7DayAnalytics(
            usageStatsByDate = usageMap,
            persistedHistory = persisted,
            hasUsagePermission = true,
            nowMs = anchorMs
        )

        assertEquals(7, summary.days.size)
        assertEquals("2026-12-14", summary.days.first().date)
        assertEquals("2026-12-20", summary.days.last().date)
        assertEquals("12-20", summary.days.last().label)

        val dec18 = summary.days.first { it.date == "2026-12-18" }
        assertEquals(2400, dec18.screenTimeSeconds)
        assertEquals(3, dec18.blockedEvents)

        val dec20 = summary.days.last()
        assertEquals(4200, dec20.screenTimeSeconds)
        assertEquals(5, dec20.blockedEvents)

        assertEquals(600 + 2400 + 4200, summary.totalScreenTimeSeconds)
        assertEquals(7200 / 7, summary.averageScreenTimeSeconds)
        assertEquals(1 + 3 + 5, summary.totalBlockedEvents)
        assertEquals(5, summary.blockedToday)
        assertTrue(summary.hasUsagePermission)
    }

    @Test
    fun recordBlockedEventIncrementsPerDayAndCapsRetentionTo14Days() {
        val startMs = utcMillis(2026, 12, 1, 9, 0)
        for (offset in 0..16) {
            val dayMs = startMs + offset * 86_400_000L
            prefs.recordBlockedEvent(dayMs)
            if (offset == 16) {
                prefs.recordBlockedEvent(dayMs + 60_000L)
            }
        }

        val history = prefs.dailyUsageHistory()
        assertEquals(14, history.size)
        assertEquals("2026-12-04", history.first().date)
        assertEquals("2026-12-17", history.last().date)
        assertEquals(2, history.last().blockedEvents)
        assertEquals(2, prefs.todayBlockedEvents(startMs + 16 * 86_400_000L))
    }

    @Test
    fun aggregateUsageSamplesFiltersOwnPackageAndRespectsAppOpsPermission() {
        val anchorMs = utcMillis(2026, 12, 20, 16, 0)
        val dayStart = utcMillis(2026, 12, 19, 0, 0)

        assertFalse(DailyUsageTracker.isUsageStatsGranted(context))

        val appOps = context.getSystemService(AppOpsManager::class.java)
        shadowOf(appOps).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
            AppOpsManager.MODE_ALLOWED
        )
        assertTrue(DailyUsageTracker.isUsageStatsGranted(context))

        val samples = listOf(
            RawUsageSample(context.packageName, dayStart, dayStart + 3_600_000L, 900_000L),
            RawUsageSample("com.example.browser", dayStart, dayStart + 7_200_000L, 1_500_000L),
            RawUsageSample("com.example.social", dayStart, dayStart + 5_400_000L, 600_000L)
        )

        val byDate = DailyUsageTracker.aggregateUsageSamplesByDate(
            samples = samples,
            ownPackage = context.packageName,
            nowMs = anchorMs
        )
        assertEquals(2100, byDate["2026-12-19"])

        val byPkg = DailyUsageTracker.aggregatePackageSecondsForDate(
            samples = samples,
            ownPackage = context.packageName,
            targetDateIso = "2026-12-19",
            windowStartMs = dayStart,
            nowMs = utcMillis(2026, 12, 19, 20, 0)
        )
        assertFalse(context.packageName in byPkg)
        assertEquals(1500L, byPkg["com.example.browser"])
        assertEquals(600L, byPkg["com.example.social"])
    }

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
