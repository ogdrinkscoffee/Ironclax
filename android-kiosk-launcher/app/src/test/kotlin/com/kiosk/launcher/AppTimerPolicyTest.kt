package com.kiosk.launcher

import com.kiosk.launcher.admin.AppTimerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AppTimerPolicyTest {

    private fun localTime(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun customResetHourShiftsDayKey() {
        val before = localTime(2026, Calendar.JUNE, 10, 3, 59)
        val after = localTime(2026, Calendar.JUNE, 10, 4, 0)
        assertEquals("2026-06-09", AppTimerPolicy.computeTimerDayKey(before, 4))
        assertEquals("2026-06-10", AppTimerPolicy.computeTimerDayKey(after, 4))
    }

    @Test
    fun weekdayAndWeekendSplitLimits() {
        val wed = localTime(2026, Calendar.JUNE, 10, 12, 0)
        val sat = localTime(2026, Calendar.JUNE, 13, 12, 0)
        val rule = AppTimerPolicy.Rule(weekdayLimitMinutes = 30, weekendLimitMinutes = 90)
        assertEquals(30, AppTimerPolicy.effectiveDailyLimitMinutes(rule, wed, 0))
        assertEquals(90, AppTimerPolicy.effectiveDailyLimitMinutes(rule, sat, 0))
    }

    @Test
    fun failClosedPermissionsAndEmergencyExemption() {
        val now = localTime(2026, Calendar.JUNE, 10, 12, 0)
        val cfg = AppTimerPolicy.PolicyConfig(
            rules = mapOf(
                "com.app.mail" to AppTimerPolicy.Rule(weekdayLimitMinutes = 60, weekendLimitMinutes = 60),
                "com.android.dialer" to AppTimerPolicy.Rule(weekdayLimitMinutes = 1, weekendLimitMinutes = 1)
            )
        )
        val rt = AppTimerPolicy.RuntimeState(dayKey = AppTimerPolicy.computeTimerDayKey(now, 0))
        val noUsage = AppTimerPolicy.evaluate(cfg, rt, "com.app.mail", now, usageStatsGranted = false)
        assertTrue(noUsage.blocked)
        assertEquals(AppTimerPolicy.REASON_MISSING_USAGE_STATS, noUsage.reason)

        val dialer = AppTimerPolicy.evaluate(
            cfg,
            rt.copy(clockTamperActive = true),
            "com.android.dialer",
            now,
            exemptPackages = setOf("com.android.dialer"),
            usageStatsGranted = false,
            accessibilityEnabled = false
        )
        assertTrue(dialer.exempt)
        assertFalse(dialer.blocked)
    }

    @Test
    fun groupBudgetAndReleaseGate() {
        val now = localTime(2026, Calendar.JUNE, 10, 12, 0)
        val cfg = AppTimerPolicy.PolicyConfig(
            groups = listOf(
                AppTimerPolicy.Group(
                    id = "social",
                    name = "Social",
                    packages = listOf("com.a", "com.b"),
                    weekdayLimitMinutes = 20,
                    weekendLimitMinutes = 40
                )
            )
        )
        val rt = AppTimerPolicy.RuntimeState(
            dayKey = AppTimerPolicy.computeTimerDayKey(now, 0),
            dailyUsageSeconds = mapOf("com.a" to 700, "com.b" to 500)
        )
        val eval = AppTimerPolicy.evaluate(cfg, rt, "com.b", now)
        assertTrue(eval.blocked)
        assertEquals(AppTimerPolicy.REASON_GROUP_LIMIT, eval.reason)

        val looser = cfg.copy(
            groups = listOf(cfg.groups.first().copy(weekdayLimitMinutes = 60))
        )
        val gate = AppTimerPolicy.decideEditTransition(cfg, looser, kioskActive = true, frictionActive = true)
        assertTrue(gate.requiresReleaseGate)
    }
}
