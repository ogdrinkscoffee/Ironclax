package com.kiosk.launcher.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.net.VpnService
import android.os.Build
import android.telecom.TelecomManager
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.RamCleanerPolicy
import com.kiosk.launcher.service.KioskDnsVpnService
import com.kiosk.launcher.service.LockScreenNotificationService

/**
 * Reads live device RAM usage and clears background app processes while keeping
 * Ironclax, active phone/telecom apps, active VPN services, and active media players alive.
 */
object RamCleaner {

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
     * Clears eligible background processes on the caller's thread (call from a worker thread).
     */
    fun cleanBackgroundApps(context: Context): RamCleanerPolicy.CleanSummary {
        val am = context.getSystemService(ActivityManager::class.java)
            ?: return RamCleanerPolicy.CleanSummary(0, 0L, readMemorySnapshot(context))
        val before = readMemorySnapshot(context)
        val protected = collectProtectedPackages(context)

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
                pm.queryIntentActivities(launcherIntent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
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
        return RamCleanerPolicy.CleanSummary(
            clearedApps = clearedCount,
            freedBytes = freed,
            afterSnapshot = after
        )
    }

    private fun collectProtectedPackages(context: Context): Set<String> {
        val protected = LinkedHashSet<String>()
        protected.add(context.packageName)
        runCatching { protected.addAll(DevicePolicyHelper(context).callingPackages()) }
        runCatching {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { protected.add(it) }
        }
        // Protect any active VPN service packages.
        runCatching {
            val pm = context.packageManager
            val vpnIntent = Intent(VpnService.SERVICE_INTERFACE)
            val vpns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(vpnIntent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(vpnIntent, 0)
            }
            vpns.forEach { ri ->
                ri.serviceInfo?.packageName?.takeIf { it.isNotBlank() }?.let { protected.add(it) }
            }
        }

        // Protect active media/music sessions when Notification Access is enabled.
        runCatching {
            val listenerComponent = LockScreenNotificationService.componentName(context)
            if (LockScreenNotificationService.isAccessGranted(context)) {
                val msm = context.getSystemService(MediaSessionManager::class.java)
                msm?.getActiveSessions(listenerComponent)?.forEach { controller ->
                    controller.packageName?.takeIf { it.isNotBlank() }?.let { protected.add(it) }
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
                        proc.pkgList?.forEach { pkg -> if (!pkg.isNullOrBlank()) protected.add(pkg) }
                    }
                }
            }
        }
        return protected
    }
}
