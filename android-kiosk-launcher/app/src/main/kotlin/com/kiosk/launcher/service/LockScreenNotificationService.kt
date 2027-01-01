package com.kiosk.launcher.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal opt-in listener powering two lock screen features:
 * 1. Active notification **count only** (never reads, stores, or displays notification text/senders).
 * 2. Component token required by [android.media.session.MediaSessionManager] for playback controls.
 */
class LockScreenNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeService = java.lang.ref.WeakReference(this)
        recomputeCount()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null && sbn.packageName != packageName && sbn.isClearable) {
            runCatching {
                val prefs = com.kiosk.launcher.data.KioskPreferences(this)
                val shield = prefs.shieldSuitePolicy()
                if (shield.muteBlockedDuringFocus && prefs.isKioskActiveNow() && !prefs.isAdminTemporarilyUnlocked()) {
                    val activeFocus = com.kiosk.launcher.usage.GuardSuiteEnforcer.resolveActiveFocus(this)
                    val exempt = sbn.packageName in com.kiosk.launcher.admin.DevicePolicyHelper(this).callingPackages()
                    if (activeFocus != null && !exempt && sbn.packageName !in activeFocus.allowedPackages) {
                        cancelNotification(sbn.key)
                        if (shield.digestEnabled) {
                            val label = com.kiosk.launcher.usage.AppTimerEnforcer.resolveAppLabel(this, sbn.packageName)
                            com.kiosk.launcher.usage.GuardSuiteEnforcer.recordMutedNotification(this, sbn.packageName, label)
                        }
                    }
                }
            }
        }
        recomputeCount()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        recomputeCount()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (activeService?.get() === this) {
            activeService = null
        }
        activeCount.set(0)
        notifyListeners()
    }

    private fun recomputeCount() {
        val count = runCatching {
            activeNotifications?.count { sbn ->
                sbn != null && sbn.isClearable && sbn.packageName != packageName
            } ?: 0
        }.getOrDefault(0)
        activeCount.set(count.coerceAtLeast(0))
        notifyListeners()
    }

    companion object {
        @Volatile
        private var activeService: java.lang.ref.WeakReference<LockScreenNotificationService>? = null
        private val activeCount = AtomicInteger(0)
        private val countListeners = CopyOnWriteArraySet<(Int) -> Unit>()

        /**
         * Returns package names that currently hold ongoing or non-clearable notifications
         * (typically foreground services shown in Quick Settings Active Apps).
         * Never reads or returns notification text, titles, or senders.
         */
        fun ongoingNotificationPackages(): Set<String> {
            val svc = activeService?.get() ?: return emptySet()
            return runCatching {
                svc.activeNotifications
                    ?.asSequence()
                    ?.filter { sbn -> sbn != null && (sbn.isOngoing || !sbn.isClearable) }
                    ?.mapNotNull { it.packageName?.takeIf { pkg -> pkg.isNotBlank() } }
                    ?.toCollection(LinkedHashSet())
                    ?: emptySet()
            }.getOrDefault(emptySet())
        }

        fun currentCount(): Int = activeCount.get()

        fun addCountListener(listener: (Int) -> Unit) {
            countListeners.add(listener)
        }

        fun removeCountListener(listener: (Int) -> Unit) {
            countListeners.remove(listener)
        }

        private fun notifyListeners() {
            val value = activeCount.get()
            countListeners.forEach { listener -> runCatching { listener(value) } }
        }

        fun componentName(context: Context): ComponentName =
            ComponentName(context, LockScreenNotificationService::class.java)

        fun isAccessGranted(context: Context): Boolean {
            val enabled = runCatching {
                NotificationManagerCompat.getEnabledListenerPackages(context)
                    .contains(context.packageName)
            }.getOrDefault(false)
            if (enabled) return true
            val flat = runCatching {
                Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            }.getOrNull().orEmpty()
            val target = componentName(context)
            return flat.split(':').any { token ->
                val parsed = ComponentName.unflattenFromString(token.trim())
                parsed == target
            }
        }
    }
}
