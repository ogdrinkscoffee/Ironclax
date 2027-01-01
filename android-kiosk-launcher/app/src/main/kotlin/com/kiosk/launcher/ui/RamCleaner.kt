package com.kiosk.launcher.ui

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.net.VpnService
import android.os.Build
import android.telecom.TelecomManager
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.RamCleanerPolicy
import com.kiosk.launcher.admin.RamCleanerPolicy.ActiveSignal
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.service.LockScreenNotificationService
import java.io.File

/**
 * Reads live device RAM usage, clears Ironclax's own safe caches (disk + icon LRU),
 * clears eligible background app processes, and detects apps likely still active
 * in Android Quick Settings Active Apps while protecting Ironclax, active phone/telecom,
 * active VPN services, and active media players.
 */
object RamCleaner {

    private const val USAGE_LOOKBACK_MS = 30L * 60L * 1000L
    private const val FOREGROUND_SERVICE_START_EVENT = 19
    private const val FOREGROUND_SERVICE_STOP_EVENT = 20

    fun readMemorySnapshot(context: Context): RamCleanerPolicy.MemorySnapshot {
        val am = context.getSystemService(ActivityManager::class.java)
            ?: return RamCleanerPolicy.MemorySnapshot(0L, 0L)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return RamCleanerPolicy.MemorySnapshot(
            availBytes = info.availMem.coerceAtLeast(0L),
            totalBytes = info.totalMem.coerceAtLeast(0L)
        )
    }

    /**
     * Clears Ironclax's own safe cache directories and in-memory icon cache.
     * Never touches user preferences, databases, saved files, or wallpapers.
     * Returns the number of disk cache bytes removed.
     */
    fun clearOwnCaches(context: Context): Long {
        var clearedBytes = 0L
        runCatching { AppIconRenderer.clearCache() }
            .onFailure { err ->
                DiagnosticRingBuffer.recordEvent(
                    context = context,
                    tag = DiagnosticRingBuffer.TAG_STORAGE,
                    code = "CACHE_ICON_CLEAR_ERR",
                    message = "icon_cache_clear_failed=${err.javaClass.simpleName}",
                    level = "W"
                )
            }
        val targets = listOfNotNull(
            runCatching { context.cacheDir }.getOrNull(),
            runCatching { context.externalCacheDir }.getOrNull(),
            runCatching { context.codeCacheDir }.getOrNull()
        )
        for (dir in targets) {
            clearedBytes += clearDirectoryContents(dir)
        }
        return clearedBytes.coerceAtLeast(0L)
    }

    private fun clearDirectoryContents(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var removedBytes = 0L
        val children = dir.listFiles() ?: return 0L
        for (child in children) {
            // Skip Chromium/WebView lock files that may be held open by an active renderer.
            val name = child.name.lowercase()
            if (name.contains("singletonlock") || name.endsWith(".lock")) continue
            removedBytes += deleteRecursivelyCounting(child)
        }
        return removedBytes
    }

    private fun deleteRecursivelyCounting(node: File): Long {
        var bytes = 0L
        if (node.isDirectory) {
            val children = node.listFiles()
            if (children != null) {
                for (child in children) {
                    bytes += deleteRecursivelyCounting(child)
                }
            }
            runCatching { node.delete() }
        } else if (node.isFile) {
            val size = runCatching { node.length() }.getOrDefault(0L).coerceAtLeast(0L)
            val deleted = runCatching { node.delete() }.getOrDefault(false)
            if (deleted) bytes += size
        }
        return bytes
    }

    /**
     * Clears Ironclax's own caches and eligible background processes on the caller's thread
     * (invoke from a worker thread). Also counts lingering non-protected active apps.
     */
    fun cleanBackgroundApps(context: Context): RamCleanerPolicy.CleanSummary {
        val am = context.getSystemService(ActivityManager::class.java)
            ?: return RamCleanerPolicy.CleanSummary(0, 0L, readMemorySnapshot(context))
        val before = readMemorySnapshot(context)
        val clearedCacheBytes = clearOwnCaches(context)
        val protectedReasons = collectProtectedReasons(context)
        val protected = protectedReasons.keys

        val candidates = LinkedHashSet<String>()
        runCatching {
            am.runningAppProcesses?.forEach { proc ->
                proc.pkgList?.forEach { pkg -> if (!pkg.isNullOrBlank()) candidates.add(pkg) }
            }
        }
        runCatching {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
            resolved.forEach { ri ->
                ri.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
            }
        }

        val toClear = RamCleanerPolicy.selectPackagesToClear(
            candidatePackages = candidates,
            ownPackage = context.packageName,
            protectedPackages = protected
        )

        var clearedCount = 0
        for (pkg in toClear) {
            val ok = runCatching {
                am.killBackgroundProcesses(pkg)
                true
            }.getOrDefault(false)
            if (ok) clearedCount++
        }
        runCatching { Runtime.getRuntime().gc() }
        // Brief pause lets the kernel settle memory accounting after kill signals.
        runCatching { Thread.sleep(160L) }

        val after = readMemorySnapshot(context)
        val freed = RamCleanerPolicy.computeFreedBytes(before.availBytes, after.availBytes)
        val remainingActive = collectActiveApps(context).count { !it.isProtected }

        DiagnosticRingBuffer.recordEvent(
            context = context,
            tag = DiagnosticRingBuffer.TAG_CORE,
            code = "RAM_CLEAN_DONE",
            message = "cleared=$clearedCount cacheBytes=$clearedCacheBytes freedBytes=$freed remaining=$remainingActive"
        )

        return RamCleanerPolicy.CleanSummary(
            clearedApps = clearedCount,
            freedBytes = freed,
            afterSnapshot = after,
            clearedCacheBytes = clearedCacheBytes,
            remainingActiveCount = remainingActive
        )
    }

    /**
     * Collects apps likely still active in Android Quick Settings Active Apps using
     * already-granted platform signals (no new permissions required).
     */
    fun collectActiveApps(context: Context): List<RamCleanerPolicy.ActiveAppEntry> {
        val protectedReasons = collectProtectedReasons(context)
        val signals = ArrayList<Pair<String, ActiveSignal>>()

        // 1. Ongoing/non-clearable notifications (strongest match for Quick Settings Active Apps).
        LockScreenNotificationService.ongoingNotificationPackages().forEach { pkg ->
            signals.add(pkg to ActiveSignal.ONGOING_NOTIFICATION)
        }

        // 2. Active media sessions when Notification Access is enabled.
        runCatching {
            if (LockScreenNotificationService.isAccessGranted(context)) {
                val listenerComponent = LockScreenNotificationService.componentName(context)
                val msm = context.getSystemService(MediaSessionManager::class.java)
                msm?.getActiveSessions(listenerComponent)?.forEach { controller ->
                    controller.packageName?.takeIf { it.isNotBlank() }?.let { pkg ->
                        signals.add(pkg to ActiveSignal.MEDIA_SESSION)
                    }
                }
            }
        }

        // 3. Running non-cached processes visible to this process.
        runCatching {
            val am = context.getSystemService(ActivityManager::class.java)
            am?.runningAppProcesses?.forEach { proc ->
                if (proc.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE) {
                    proc.pkgList?.forEach { pkg ->
                        if (!pkg.isNullOrBlank()) {
                            signals.add(pkg to ActiveSignal.RUNNING_PROCESS)
                        }
                    }
                }
            }
        }

        // 4. Android 10+ foreground-service start/stop events via UsageStatsManager (when already granted).
        runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usm != null) {
                val now = System.currentTimeMillis()
                val events = usm.queryEvents(now - USAGE_LOOKBACK_MS, now)
                if (events != null) {
                    val event = UsageEvents.Event()
                    val activeFgs = LinkedHashSet<String>()
                    val recentFg = LinkedHashSet<String>()
                    while (events.hasNextEvent()) {
                        events.getNextEvent(event)
                        val pkg = event.packageName ?: continue
                        when (event.eventType) {
                            FOREGROUND_SERVICE_START_EVENT -> activeFgs.add(pkg)
                            FOREGROUND_SERVICE_STOP_EVENT -> activeFgs.remove(pkg)
                            UsageEvents.Event.ACTIVITY_RESUMED -> recentFg.add(pkg)
                        }
                    }
                    activeFgs.forEach { pkg -> signals.add(pkg to ActiveSignal.ONGOING_NOTIFICATION) }
                    recentFg.forEach { pkg -> signals.add(pkg to ActiveSignal.RECENT_FOREGROUND) }
                }
            }
        }

        val pm = context.packageManager
        val entries = RamCleanerPolicy.collectActiveCandidates(
            signals = signals,
            ownPackage = context.packageName,
            protectedReasons = protectedReasons
        )
        // Filter out non-installed ghost packages and keep only real packages present on the device.
        return entries.filter { entry ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(entry.packageName, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(entry.packageName, 0)
                }
                true
            }.getOrDefault(false)
        }
    }

    private fun collectProtectedReasons(context: Context): Map<String, String> {
        val reasons = LinkedHashMap<String, String>()
        reasons[context.packageName] = "Ironclax"

        runCatching {
            DevicePolicyHelper(context).callingPackages().forEach { pkg ->
                if (pkg.isNotBlank()) reasons[pkg] = "Phone"
            }
        }
        runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let {
                reasons[it] = "Phone"
            }
        }
        // Protect any active VPN service packages.
        runCatching {
            val pm = context.packageManager
            val vpnIntent = Intent(VpnService.SERVICE_INTERFACE)
            val vpns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(vpnIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(vpnIntent, 0)
            }
            vpns.forEach { ri ->
                ri.serviceInfo?.packageName?.takeIf { it.isNotBlank() }?.let {
                    reasons[it] = "VPN"
                }
            }
        }
        // Protect active media/music sessions when Notification Access is enabled.
        runCatching {
            val listenerComponent = LockScreenNotificationService.componentName(context)
            if (LockScreenNotificationService.isAccessGranted(context)) {
                val msm = context.getSystemService(MediaSessionManager::class.java)
                msm?.getActiveSessions(listenerComponent)?.forEach { controller ->
                    controller.packageName?.takeIf { it.isNotBlank() }?.let {
                        reasons[it] = "Media"
                    }
                }
            }
        }
        // Also protect running music processes if audio is actively playing without listener access.
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java)
            if (audio?.isMusicActive == true) {
                val am = context.getSystemService(ActivityManager::class.java)
                am?.runningAppProcesses?.forEach { proc ->
                    if (proc.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE) {
                        proc.pkgList?.forEach { pkg ->
                            if (!pkg.isNullOrBlank()) reasons[pkg] = "Media"
                        }
                    }
                }
            }
        }
        return reasons
    }
}
