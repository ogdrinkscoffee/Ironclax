package com.kiosk.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

data class AppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable
)

class InstalledAppsRepository(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Every app that would appear in the system launcher, sorted by label. */
    @Suppress("DEPRECATION")
    fun launchable(forceRefresh: Boolean = false): List<AppEntry> {
        val localeTag = currentLocaleTag(context)
        if (!forceRefresh) {
            synchronized(cacheLock) {
                val cached = cachedEntries
                if (cached != null && cachedLocaleTag == localeTag) {
                    return cached
                }
            }
        }

        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            packageManager.queryIntentActivities(intent, 0)
        }

        val fresh = resolved.asSequence()
            .mapNotNull { it.activityInfo?.applicationInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .map { info ->
                AppEntry(
                    packageName = info.packageName,
                    label = packageManager.getApplicationLabel(info).toString(),
                    icon = packageManager.getApplicationIcon(info)
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()

        synchronized(cacheLock) {
            cachedEntries = fresh
            cachedLocaleTag = localeTag
        }
        return fresh
    }

    /**
     * Delivers immediately from warm process cache on main thread, or scans on a worker thread
     * and delivers the result on the main thread without blocking the UI.
     */
    fun launchableAsync(forceRefresh: Boolean = false, onLoaded: (List<AppEntry>) -> Unit) {
        if (!forceRefresh) {
            val localeTag = currentLocaleTag(context)
            val warm = synchronized(cacheLock) {
                val cached = cachedEntries
                if (cached != null && cachedLocaleTag == localeTag) cached else null
            }
            if (warm != null) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    onLoaded(warm)
                } else {
                    mainHandler.post { onLoaded(warm) }
                }
                return
            }
        }
        scanner.execute {
            val entries = try {
                launchable(forceRefresh = forceRefresh)
            } catch (e: Exception) {
                com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                    context,
                    com.kiosk.launcher.diagnostics.AppFailure(
                        code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                        tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_CORE,
                        message = "Package scan failed",
                        causeName = e.javaClass.simpleName
                    )
                )
                emptyList()
            }
            mainHandler.post { onLoaded(entries) }
        }
    }

    fun launch(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: run {
            com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                context,
                com.kiosk.launcher.diagnostics.AppFailure(
                    code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                    tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_CORE,
                    message = "No launch intent for $packageName"
                )
            )
            return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            val code = if (e is SecurityException) {
                com.kiosk.launcher.diagnostics.ErrorCode.PERMISSION_DENIED
            } else {
                com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED
            }
            com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                context,
                com.kiosk.launcher.diagnostics.AppFailure(
                    code = code,
                    tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_CORE,
                    message = "App launch failed for $packageName",
                    causeName = e.javaClass.simpleName
                )
            )
            false
        }
    }

    companion object {
        private val cacheLock = Any()

        @Volatile
        private var cachedEntries: List<AppEntry>? = null

        @Volatile
        private var cachedLocaleTag: String? = null

        fun invalidateCache() {
            synchronized(cacheLock) {
                cachedEntries = null
                cachedLocaleTag = null
            }
        }

        private fun currentLocaleTag(context: Context): String {
            val locales = context.resources.configuration.locales
            return if (locales.isEmpty) "" else locales.toLanguageTags()
        }

        /** One shared worker per process, so repeated scans queue instead of stacking up. */
        private val scanner = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "kiosk-app-scan").apply { isDaemon = true }
        }
    }
}
