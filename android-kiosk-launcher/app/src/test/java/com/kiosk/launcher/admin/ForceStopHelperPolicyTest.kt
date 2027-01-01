package com.kiosk.launcher.admin

import com.kiosk.launcher.admin.ForceStopHelperPolicy.ForceStopQueue
import com.kiosk.launcher.admin.ForceStopHelperPolicy.Outcome
import com.kiosk.launcher.admin.ForceStopHelperPolicy.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForceStopHelperPolicyTest {

    @Test
    fun `queue filters own package settings and duplicates then advances cleanly`() {
        val q = ForceStopQueue()
        val started = q.start(
            packages = listOf(
                "com.slopstead.ironclax",
                "com.android.settings",
                "com.alpha.app",
                "com.alpha.app",
                "com.beta.app",
                "  "
            ),
            ownPackage = "com.slopstead.ironclax",
            nowElapsedMs = 1_000L
        )

        assertTrue(started)
        val first = q.snapshot()
        assertTrue(first.active)
        assertEquals("com.alpha.app", first.currentPackage)
        assertEquals(Phase.OPENING_APP_INFO, first.phase)
        assertEquals(2, first.totalCount)

        q.markTappedForceStop(1_500L)
        assertEquals(Phase.CONFIRMING_DIALOG, q.snapshot().phase)

        assertNull(q.markOutcomeAndAdvance(Outcome.STOPPED, 2_000L))
        assertEquals("com.beta.app", q.snapshot().currentPackage)

        val result = q.markOutcomeAndAdvance(Outcome.SKIPPED_DISABLED, 2_500L)
        assertEquals(listOf("com.alpha.app"), result?.stoppedPackages)
        assertEquals(listOf("com.beta.app"), result?.skippedPackages)
        assertTrue(result?.failedPackages?.isEmpty() == true)
        assertFalse(q.snapshot().active)
    }

    @Test
    fun `queue enforces timeout and cancel cleanly`() {
        val q = ForceStopQueue()
        assertTrue(q.start(listOf("com.alpha.app", "com.beta.app"), "com.slopstead.ironclax", 100L))
        assertFalse(q.isTimedOut(5_999L))
        assertTrue(q.isTimedOut(6_100L))

        assertNull(q.markOutcomeAndAdvance(Outcome.FAILED_TIMEOUT, 6_100L))
        val cancelled = q.cancel()
        assertTrue(cancelled.cancelled)
        assertEquals(listOf("com.alpha.app"), cancelled.failedPackages)
        assertFalse(q.snapshot().active)
    }

    @Test
    fun `settings exemption fails closed on panic lock expiry or wrong package`() {
        assertTrue(
            ForceStopHelperPolicy.isSettingsAppInfoExempt(
                sessionActive = true,
                panicLocked = false,
                foregroundPackage = "com.android.settings",
                nowElapsedMs = 2_000L,
                deadlineElapsedMs = 5_000L
            )
        )
        assertFalse(
            ForceStopHelperPolicy.isSettingsAppInfoExempt(
                sessionActive = true,
                panicLocked = true,
                foregroundPackage = "com.android.settings",
                nowElapsedMs = 2_000L,
                deadlineElapsedMs = 5_000L
            )
        )
        assertFalse(
            ForceStopHelperPolicy.isSettingsAppInfoExempt(
                sessionActive = true,
                panicLocked = false,
                foregroundPackage = "com.android.settings",
                nowElapsedMs = 5_000L,
                deadlineElapsedMs = 5_000L
            )
        )
        assertFalse(
            ForceStopHelperPolicy.isSettingsAppInfoExempt(
                sessionActive = true,
                panicLocked = false,
                foregroundPackage = "com.other.app",
                nowElapsedMs = 2_000L,
                deadlineElapsedMs = 5_000L
            )
        )
    }

    @Test
    fun `label matchers match localized force stop and reject uninstall or disable`() {
        assertTrue(ForceStopHelperPolicy.isForceStopLabel("Force stop"))
        assertTrue(ForceStopHelperPolicy.isForceStopLabel("فرض الإيقاف"))
        assertTrue(ForceStopHelperPolicy.isForceStopLabel("Forzar detención"))
        assertTrue(ForceStopHelperPolicy.isForceStopLabel("Forcer l’arrêt"))
        assertTrue(ForceStopHelperPolicy.isForceStopLabel("Beenden erzwingen"))

        assertFalse(ForceStopHelperPolicy.isForceStopLabel("Uninstall"))
        assertFalse(ForceStopHelperPolicy.isForceStopLabel("Disable"))
        assertFalse(ForceStopHelperPolicy.isForceStopLabel("Clear data"))
        assertFalse(ForceStopHelperPolicy.isForceStopLabel("Open"))
        assertFalse(ForceStopHelperPolicy.isForceStopLabel("إلغاء التثبيت"))
        assertFalse(ForceStopHelperPolicy.isForceStopLabel("تعطيل"))

        assertTrue(ForceStopHelperPolicy.isConfirmButtonLabel("OK"))
        assertTrue(ForceStopHelperPolicy.isConfirmButtonLabel("موافق"))
        assertTrue(ForceStopHelperPolicy.isConfirmButtonLabel("Force stop"))
        assertFalse(ForceStopHelperPolicy.isConfirmButtonLabel("Cancel"))
        assertFalse(ForceStopHelperPolicy.isConfirmButtonLabel("Uninstall"))
    }
}
