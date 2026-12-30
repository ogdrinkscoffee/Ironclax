package com.kiosk.launcher

import com.kiosk.launcher.admin.GuardSuitePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class GuardSuitePolicyTest {

    @Test
    fun allowedScheduleHandlesOvernightAndGraceWarning() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 30, 18, 59, 0)
        }
        val cfg = GuardSuitePolicy.AllowedScheduleConfig(
            enabled = true,
            graceWarningMinutes = 5,
            appWindows = mapOf(
                "com.social.app" to listOf(
                    GuardSuitePolicy.ScheduleWindow(GuardSuitePolicy.ALL_DAYS_MASK, 18 * 60, 19 * 60)
                )
            )
        )
        val res = GuardSuitePolicy.evaluateAllowedSchedule(cfg, "com.social.app", emptyList(), cal.timeInMillis)
        assertTrue(res.allowed)
        assertTrue(res.graceWarning)
        assertEquals(1, res.minutesRemaining)
    }

    @Test
    fun focusProfileRespectsPauseOverrideAndWifiTrigger() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 30, 10, 0, 0)
        }.timeInMillis
        val cfg = GuardSuitePolicy.FocusProfilesConfig(
            enabled = true,
            profiles = listOf(
                GuardSuitePolicy.FocusProfile(
                    id = "work",
                    name = "Deep Work",
                    allowedPackages = listOf("com.docs.app"),
                    wifiSsids = listOf("Office-5G")
                )
            )
        )
        assertNotNull(GuardSuitePolicy.resolveActiveFocusProfile(cfg, now, currentWifiSsid = "office-5g"))
        assertNull(
            GuardSuitePolicy.resolveActiveFocusProfile(
                cfg.copy(pauseNextSessionUntilMs = now + 60_000L),
                now,
                currentWifiSsid = "office-5g"
            )
        )
    }

    @Test
    fun shieldSuiteEnforcesWildcardAndAllowlistOverride() {
        val cfg = GuardSuitePolicy.ShieldSuiteConfig(
            packAdult = true,
            packGambling = true,
            customBlockedUrls = listOf("*.badsite.com", "reddit.com/r/nsfw*", "*.reddit.com/r/all"),
            customAllowedUrls = listOf("docs.badsite.com", "reddit.com/r/nsfw/guide")
        )
        assertTrue(GuardSuitePolicy.isDomainBlockedByShield(cfg, "pornhub.com"))
        assertTrue(GuardSuitePolicy.isDomainBlockedByShield(cfg, "bet365.com"))
        assertTrue(GuardSuitePolicy.isDomainBlockedByShield(cfg, "app.badsite.com"))
        assertFalse(GuardSuitePolicy.isDomainBlockedByShield(cfg, "docs.badsite.com"))
        assertTrue(GuardSuitePolicy.isDomainBlockedByShield(cfg, "https://www.reddit.com/r/nsfw/hot"))
        assertTrue(GuardSuitePolicy.isDomainBlockedByShield(cfg, "https://old.reddit.com/r/all"))
        assertFalse(GuardSuitePolicy.isDomainBlockedByShield(cfg, "https://reddit.com/r/nsfw/guide"))
        assertFalse(GuardSuitePolicy.isDomainBlockedByShield(cfg, "https://reddit.com/r/programming"))
    }

    @Test
    fun earnedTimeAndChallengesAreDeterministic() {
        val cfg = GuardSuitePolicy.ShieldSuiteConfig(earnTimeEnabled = true, earnMinutesPerHabit = 5, earnMinutesPerFocus15m = 10)
        assertEquals(30, GuardSuitePolicy.calculateEarnedMinutes(cfg, completedHabits = 2, focusMinutes = 35))
        val ch = GuardSuitePolicy.generateMathChallenge(14L)
        assertTrue(ch.answer.toInt() > 0)
    }
}
