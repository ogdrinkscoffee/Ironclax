package com.kiosk.launcher.admin

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure filtering and memory-delta calculations for the kiosk Clear RAM action.
 * Kept free of Android framework dependencies so every rule is unit-testable.
 */
object RamCleanerPolicy {

    data class MemorySnapshot(
        val availBytes: Long,
        val totalBytes: Long
    ) {
        val usedBytes: Long get() = max(0L, totalBytes - availBytes)
        val usedPercent: Int
            get() = if (totalBytes <= 0L) 0 else ((usedBytes * 100.0) / totalBytes).roundToInt().coerceIn(0, 100)
    }

    data class CleanSummary(
        val clearedApps: Int,
        val freedBytes: Long,
        val afterSnapshot: MemorySnapshot
    ) {
        val freedMb: Int get() = (max(0L, freedBytes) / BYTES_PER_MB).toInt()
    }

    const val BYTES_PER_MB = 1024L * 1024L

    /**
     * Returns true when [packageName] must be spared from background cleanup.
     * Always protects Ironclax itself, Android system core, active phone/telecom apps,
     * active VPN apps, and active media/music apps.
     */
    fun isProtectedPackage(
        packageName: String,
        ownPackage: String,
        protectedPackages: Set<String>
    ): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return true
        val lower = pkg.lowercase()
        if (lower == ownPackage.trim().lowercase()) return true
        if (lower in ALWAYS_SAFE_PACKAGES || lower.startsWith("com.android.systemui")) return true
        return protectedPackages.any { it.trim().lowercase() == lower }
    }

    fun selectPackagesToClear(
        candidatePackages: Collection<String>,
        ownPackage: String,
        protectedPackages: Set<String>
    ): List<String> =
        candidatePackages
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .filterNot { isProtectedPackage(it, ownPackage, protectedPackages) }

    fun computeFreedBytes(beforeAvailBytes: Long, afterAvailBytes: Long): Long =
        max(0L, afterAvailBytes - beforeAvailBytes)

    fun bytesToGb(bytes: Long): Double =
        if (bytes <= 0L) 0.0 else bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)

    private val ALWAYS_SAFE_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.telephony",
        "com.android.settings"
    )
}
