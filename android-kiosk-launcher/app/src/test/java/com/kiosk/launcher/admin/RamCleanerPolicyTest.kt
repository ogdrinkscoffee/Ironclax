package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RamCleanerPolicyTest {

    @Test
    fun `selectPackagesToClear protects own package and active protected services`() {
        val candidates = listOf(
            "com.slopstead.ironclax",
            "com.android.dialer",
            "com.vpn.client",
            "com.music.player",
            "com.social.feed",
            "com.video.app",
            "com.social.feed",
            "  "
        )
        val protected = setOf("com.android.dialer", "com.vpn.client", "com.music.player")

        val toClear = RamCleanerPolicy.selectPackagesToClear(
            candidatePackages = candidates,
            ownPackage = "com.slopstead.ironclax",
            protectedPackages = protected
        )

        assertEquals(listOf("com.social.feed", "com.video.app"), toClear)
        assertFalse(RamCleanerPolicy.isProtectedPackage("com.social.feed", "com.slopstead.ironclax", protected))
        assertTrue(RamCleanerPolicy.isProtectedPackage("com.slopstead.ironclax", "com.slopstead.ironclax", protected))
        assertTrue(RamCleanerPolicy.isProtectedPackage("com.vpn.client", "com.slopstead.ironclax", protected))
    }

    @Test
    fun `computeFreedBytes clamps negative deltas to zero`() {
        assertEquals(256L * 1024L * 1024L, RamCleanerPolicy.computeFreedBytes(1000L, 1000L + 256L * 1024L * 1024L))
        assertEquals(0L, RamCleanerPolicy.computeFreedBytes(5000L, 4200L))
    }

    @Test
    fun `memory snapshot computes used bytes and percentage safely`() {
        val snap = RamCleanerPolicy.MemorySnapshot(
            availBytes = 2L * 1024L * 1024L * 1024L,
            totalBytes = 8L * 1024L * 1024L * 1024L
        )
        assertEquals(6L * 1024L * 1024L * 1024L, snap.usedBytes)
        assertEquals(75, snap.usedPercent)
        assertEquals(6.0, RamCleanerPolicy.bytesToGb(snap.usedBytes), 0.01)

        val empty = RamCleanerPolicy.MemorySnapshot(0L, 0L)
        assertEquals(0, empty.usedPercent)
        assertEquals(0L, empty.usedBytes)
    }
}
