package com.kiosk.launcher.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import com.kiosk.launcher.admin.AhoCorasickMatcher
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.ui.UrgeResetOverlayActivity

/**
 * Window, URL-bar keyword, and short-form-feed guard.
 *
 * Inspects accessibility node text/IDs strictly in volatile RAM when enabled—never persists
 * viewed URLs or screen text—and redirects triggered urges into the 60s mindful reset overlay.
 */
class KioskGuardAccessibilityService : AccessibilityService() {

    private var prefs: KioskPreferences? = null
    private var policy: DevicePolicyHelper? = null

    private var cachedKeywords: Set<String> = emptySet()
    private var keywordMatcher: AhoCorasickMatcher = AhoCorasickMatcher.compile(emptyList())
    private var lastContentScanElapsedMs: Long = 0L
    private var lastOverlayLaunchElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        val isWindowChange = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isContentOrScroll = eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
        if (!isWindowChange && !isContentOrScroll) return

        val store = prefs ?: KioskPreferences(this).also { prefs = it }
        if (!store.guardEnabled &&
            !store.blockAllInAppBrowsers &&
            !store.blockShortFormFeeds &&
            !store.isPanicLocked()
        ) {
            return
        }
        // The system installer has to stay reachable while an in-app update runs.
        if (!store.isPanicLocked() && store.isInstallingUpdate()) return

        val helper = policy ?: DevicePolicyHelper(this).also { policy = it }
        // Out of scheduled hours the device is a normal phone, so the guard stands down too.
        if (!store.isKioskActiveNow() || !helper.isDefaultLauncher) return

        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return
        if (packageName.startsWith("com.android.systemui")) return

        // Never kill text-selection toolbars, ActionMode popups, clipboard helpers, or the active IME.
        if (isTextSelectionOrImeWindow(event, packageName)) return

        // Never block phone calls, in-call UI, or emergency dialer UI, even during Panic Lock.
        if (packageName in helper.callingPackages()) return

        if (store.isAdminTemporarilyUnlocked()) return

        val windowClassName = event.className?.toString().orEmpty()
        val nowElapsed = SystemClock.elapsedRealtime()

        // Inspect volatile window content for short-form feeds, OAuth safe harbor, and blocked keywords.
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val safeHarborFlow = if (store.essentialUtilityExemptions) {
            InAppBrowserPolicy.isOAuthOrBankingFlow(windowClassName) ||
                (root != null && treeMatchesOAuthOrBanking(root))
        } else {
            false
        }

        if (!safeHarborFlow &&
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = store.blockAllInAppBrowsers,
                packageName = packageName,
                className = windowClassName,
                ownPackage = this.packageName
            )
        ) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            store.appendAuditEvent("browser_blocked", "Blocked in-app browser in $packageName")
            return
        }

        if (store.isPanicLocked()) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        // Dedicated short-form video apps (TikTok) are blocked immediately.
        if (store.blockShortFormFeeds && InAppBrowserPolicy.isShortFormFeedPackage(packageName)) {
            triggerUrgeReset(store, "Short-Form Feed")
            return
        }

        if (isContentOrScroll || isWindowChange) {
            if (nowElapsed - lastContentScanElapsedMs >= CONTENT_SCAN_THROTTLE_MS) {
                lastContentScanElapsedMs = nowElapsed
                if (root != null) {
                    if (store.blockShortFormFeeds && containsShortFormFeedNode(root)) {
                        triggerUrgeReset(store, "Short-Form Feed")
                        return
                    }
                    if (!safeHarborFlow && matchesBlockedKeywordInAddressBar(store, root)) {
                        triggerUrgeReset(store, "Blocked Keyword")
                        return
                    }
                }
            }
        }

        if (!isWindowChange || !store.guardEnabled) return

        if (store.blockUnsupportedBrowsers && packageName in DevicePolicyHelper.UNSUPPORTED_BROWSERS) {
            triggerUrgeReset(store, "Unsupported Browser")
            return
        }

        if (packageName in helper.essentialSystemPackages()) return

        // On Android 7-9 (API < 29), runtime permission dialogs live inside packageinstaller.
        val allowInstaller = !store.disallowAppsControl || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        if (allowInstaller && packageName in helper.installerPackages()) return
        if (!store.disallowAppsControl && packageName == DevicePolicyHelper.PLAY_STORE_PACKAGE) return

        if (store.isAllowed(packageName)) return

        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun triggerUrgeReset(store: KioskPreferences, reason: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastOverlayLaunchElapsedMs > OVERLAY_DEBOUNCE_MS) {
            lastOverlayLaunchElapsedMs = nowElapsed
            store.appendAuditEvent("urge_blocked", "Intercepted $reason and launched Urge Reset")
            UrgeResetOverlayActivity.launch(this, reason)
        }
    }

    private fun ensureMatcher(store: KioskPreferences): AhoCorasickMatcher {
        val current = store.blockedKeywords()
        if (current != cachedKeywords) {
            cachedKeywords = current
            keywordMatcher = AhoCorasickMatcher.compile(current)
        }
        return keywordMatcher
    }

    private fun treeMatchesOAuthOrBanking(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName
            if (InAppBrowserPolicy.isBrowserAddressBarId(viewId) || viewId == null) {
                val txt = node.text?.toString()
                if (!txt.isNullOrBlank() && InAppBrowserPolicy.isOAuthOrBankingFlow(txt)) {
                    return true
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return false
    }

    private fun containsShortFormFeedNode(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName
            if (node.isVisibleToUser && InAppBrowserPolicy.isKnownShortFormFeedNodeId(viewId)) {
                return true
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return false
    }

    private fun matchesBlockedKeywordInAddressBar(
        store: KioskPreferences,
        root: AccessibilityNodeInfo
    ): Boolean {
        val matcher = ensureMatcher(store)
        if (matcher.isEmpty) return false

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName
            if (InAppBrowserPolicy.isBrowserAddressBarId(viewId)) {
                val text = node.text
                if (!text.isNullOrBlank() && matcher.containsAny(text)) {
                    return true
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return false
    }

    private fun isTextSelectionOrImeWindow(event: AccessibilityEvent, packageName: String): Boolean {
        if (packageName in TEXT_SELECTION_HELPER_PACKAGES) return true
        if (packageName in enabledImePackages()) return true
        if (packageName == ANDROID_FRAMEWORK_PACKAGE && !event.isFullScreen) return true

        val className = event.className?.toString().orEmpty()
        if (!event.isFullScreen && TRANSIENT_UI_CLASS_HINTS.any { className.contains(it, ignoreCase = true) }) {
            return true
        }
        return false
    }

    private fun enabledImePackages(): Set<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            val defaultIme = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )
            ComponentName.unflattenFromString(defaultIme.orEmpty())?.packageName
                ?.takeIf { it.isNotBlank() }
                ?.let { out.add(it) }
        }
        runCatching {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.enabledInputMethodList?.forEach { info ->
                info.packageName?.takeIf { it.isNotBlank() }?.let { out.add(it) }
            }
        }
        return out
    }

    override fun onInterrupt() = Unit

    private companion object {
        const val ANDROID_FRAMEWORK_PACKAGE = "android"
        const val MAX_INSPECTED_NODES = 48
        const val CONTENT_SCAN_THROTTLE_MS = 400L
        const val OVERLAY_DEBOUNCE_MS = 1800L

        val TEXT_SELECTION_HELPER_PACKAGES = setOf(
            "com.google.android.as",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.samsung.android.app.clipboardedge",
            "com.touchtype.swiftkey"
        )

        val TRANSIENT_UI_CLASS_HINTS = listOf(
            "PopupWindow",
            "FloatingToolbar",
            "ActionBarContextView",
            "TextAction",
            "Clipboard",
            "InputMethod",
            "SoftInputWindow",
            "CandidateView"
        )
    }
}
