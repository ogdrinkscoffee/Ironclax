package com.kiosk.launcher.admin

import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure filtering, active-app prioritization, and memory/cache calculations
 * for the kiosk App/RAM Cleaner.
 * Kept free of Android framework dependencies so every rule is unit-testable.
 */
object RamCleanerPolicy {

    enum class ActiveSignal(val priority: Int) {
        RECENT_FOREGROUND(1),
        RUNNING_PROCESS(2),
        MEDIA_SESSION(3),
        ONGOING_NOTIFICATION(4)
    }

    data class ActiveAppEntry(
        val packageName: String,
        val signal: ActiveSignal,
        val isProtected: Boolean,
        val protectionReason: String = ""
    )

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
        val afterSnapshot: MemorySnapshot,
        val clearedCacheBytes: Long = 0L,
        val remainingActiveCount: Int = 0
    ) {
        val freedMb: Int get() = (max(0L, freedBytes) / BYTES_PER_MB).toInt()
        val clearedCacheMb: Double get() = max(0L, clearedCacheBytes).toDouble() / BYTES_PER_MB.toDouble()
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
        val lower = pkg.lowercase(Locale.ROOT)
        if (lower == ownPackage.trim().lowercase(Locale.ROOT)) return true
        if (lower in ALWAYS_SAFE_PACKAGES || lower.startsWith("com.android.systemui")) return true
        return protectedPackages.any { it.trim().lowercase(Locale.ROOT) == lower }
    }

    fun selectPackagesToClear(
        candidatePackages: Collection<String>,
        ownPackage: String,
        protectedPackages: Set<String>
    ): List<String> =
        candidatePackages
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .filterNot { isProtectedPackage(it, ownPackage, protectedPackages) }

    /**
     * Deduplicates active-app signals (keeping the highest-priority signal per package),
     * drops blank and OS-core system packages, tags protected apps with their reason,
     * and orders stoppable non-protected apps ahead of protected ones.
     */
    fun collectActiveCandidates(
        signals: List<Pair<String, ActiveSignal>>,
        ownPackage: String,
        protectedReasons: Map<String, String>
    ): List<ActiveAppEntry> {
        val normalizedReasons = LinkedHashMap<String, String>()
        protectedReasons.forEach { (pkg, reason) ->
            val key = pkg.trim().lowercase(Locale.ROOT)
            if (key.isNotEmpty() && !normalizedReasons.containsKey(key)) {
                normalizedReasons[key] = reason
            }
        }
        val ownLower = ownPackage.trim().lowercase(Locale.ROOT)
        val bestByPkg = LinkedHashMap<String, Pair<String, ActiveSignal>>()

        for ((rawPkg, signal) in signals) {
            val pkg = rawPkg.trim()
            if (pkg.isEmpty()) continue
            val lower = pkg.lowercase(Locale.ROOT)
            if (lower in ALWAYS_SAFE_PACKAGES || lower.startsWith("com.android.systemui")) continue
            val existing = bestByPkg[lower]
            if (existing == null || signal.priority > existing.second.priority) {
                bestByPkg[lower] = pkg to signal
            }
        }

        return bestByPkg.values.map { (pkg, signal) ->
            val lower = pkg.lowercase(Locale.ROOT)
            val reason = when {
                lower == ownLower -> "Ironclax"
                normalizedReasons.containsKey(lower) -> normalizedReasons[lower].orEmpty()
                else -> ""
            }
            val isProtected = lower == ownLower || normalizedReasons.containsKey(lower)
            ActiveAppEntry(
                packageName = pkg,
                signal = signal,
                isProtected = isProtected,
                protectionReason = reason
            )
        }.sortedWith(
            compareBy<ActiveAppEntry> { it.isProtected }
                .thenByDescending { it.signal.priority }
                .thenBy { it.packageName.lowercase(Locale.ROOT) }
        )
    }

    fun computeFreedBytes(beforeAvailBytes: Long, afterAvailBytes: Long): Long =
        max(0L, afterAvailBytes - beforeAvailBytes)

    fun bytesToGb(bytes: Long): Double =
        if (bytes <= 0L) 0.0 else bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)

    fun formatCacheMb(bytes: Long): String {
        val mb = max(0L, bytes).toDouble() / BYTES_PER_MB.toDouble()
        return when {
            mb <= 0.0 -> "0"
            mb < 10.0 -> String.format(Locale.US, "%.1f", mb)
            else -> String.format(Locale.US, "%.0f", mb)
        }
    }

    private val ALWAYS_SAFE_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.telephony",
        "com.android.settings"
    )
}
