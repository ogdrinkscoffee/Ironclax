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
    private var lastBlockedEventElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)
        activeInstance = java.lang.ref.WeakReference(this)
    }

    override fun onDestroy() {
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private var cachedImePackages: Set<String> = emptySet()
    private var lastImeRefreshElapsedMs: Long = 0L

    private data class TreeScanResult(
        val isOAuthOrBanking: Boolean = false,
        val hasShortFormFeed: Boolean = false,
        val hasBlockedKeyword: Boolean = false,
        val hasInAppBrowserNode: Boolean = false
    )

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
        val shouldScanTree = isWindowChange || (nowElapsed - lastContentScanElapsedMs >= CONTENT_SCAN_THROTTLE_MS)
        val root = if (shouldScanTree) runCatching { rootInActiveWindow }.getOrNull() else null
        if (shouldScanTree) {
            lastContentScanElapsedMs = nowElapsed
        }

        val inAppWhitelist = if (store.blockAllInAppBrowsers) {
            store.inAppBrowserWhitelist()
        } else {
            emptySet()
        }
        val isInAppWhitelisted = InAppBrowserPolicy.isWhitelistedPackage(packageName, inAppWhitelist)

        val scanResult = if (root != null) {
            scanTree(
                root = root,
                checkOAuth = store.essentialUtilityExemptions && !store.blockAllInAppBrowsers,
                checkShortForm = store.blockShortFormFeeds,
                checkInAppBrowser = store.blockAllInAppBrowsers && !isInAppWhitelisted,
                matcher = ensureMatcher(store)
            )
        } else {
            TreeScanResult()
        }

        // Strict mode: when "Disable all in-app browsing" is enabled, block in-app browsers
        // and embedded WebView screens (including Meta/WhatsApp) except admin-whitelisted apps.
        if (InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = store.blockAllInAppBrowsers,
                packageName = packageName,
                className = windowClassName,
                ownPackage = this.packageName,
                whitelistedPackages = inAppWhitelist
            ) || InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = store.blockAllInAppBrowsers,
                packageName = packageName,
                ownPackage = this.packageName,
                detectedBrowserNode = scanResult.hasInAppBrowserNode,
                whitelistedPackages = inAppWhitelist
            )
        ) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            store.appendAuditEvent("browser_blocked", "Blocked in-app browser in $packageName")
            recordBlockedEventDebounced(store, nowElapsed)
            return
        }

        val safeHarborFlow = store.essentialUtilityExemptions &&
            (InAppBrowserPolicy.isOAuthOrBankingFlow(windowClassName) || scanResult.isOAuthOrBanking)

        if (store.isPanicLocked()) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            recordBlockedEventDebounced(store, nowElapsed)
            return
        }

        // Dedicated short-form video apps (TikTok) are blocked immediately.
        if (store.blockShortFormFeeds && InAppBrowserPolicy.isShortFormFeedPackage(packageName)) {
            triggerUrgeReset(store, "Short-Form Feed")
            return
        }

        if (shouldScanTree && root != null) {
            if (store.blockShortFormFeeds && scanResult.hasShortFormFeed) {
                triggerUrgeReset(store, "Short-Form Feed")
                return
            }
            if (!safeHarborFlow && scanResult.hasBlockedKeyword) {
                triggerUrgeReset(store, "Blocked Keyword")
                return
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
        recordBlockedEventDebounced(store, nowElapsed)
    }

    private fun recordBlockedEventDebounced(store: KioskPreferences, nowElapsed: Long) {
        if (nowElapsed - lastBlockedEventElapsedMs > BLOCK_EVENT_DEBOUNCE_MS) {
            lastBlockedEventElapsedMs = nowElapsed
            store.recordBlockedEvent()
        }
    }

    private fun triggerUrgeReset(store: KioskPreferences, reason: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastOverlayLaunchElapsedMs > OVERLAY_DEBOUNCE_MS) {
            lastOverlayLaunchElapsedMs = nowElapsed
            lastBlockedEventElapsedMs = nowElapsed
            store.recordBlockedEvent()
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

    private fun scanTree(
        root: AccessibilityNodeInfo,
        checkOAuth: Boolean,
        checkShortForm: Boolean,
        checkInAppBrowser: Boolean,
        matcher: AhoCorasickMatcher
    ): TreeScanResult {
        val checkKeywords = !matcher.isEmpty
        if (!checkOAuth && !checkShortForm && !checkInAppBrowser && !checkKeywords) {
            return TreeScanResult()
        }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        var isOAuth = false
        var hasShortForm = false
        var hasKeyword = false
        var hasInAppBrowserNode = false

        while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName
            val nodeClass = node.className?.toString()
            val isAddressBar = InAppBrowserPolicy.isBrowserAddressBarId(viewId)

            if (checkInAppBrowser && !hasInAppBrowserNode && node.isVisibleToUser &&
                (InAppBrowserPolicy.isEmbeddedWebViewClass(nodeClass) ||
                    InAppBrowserPolicy.isInAppBrowserNodeId(viewId) ||
                    isAddressBar)
            ) {
                hasInAppBrowserNode = true
            }
            if (checkOAuth && !isOAuth && (isAddressBar || viewId == null)) {
                val txt = node.text?.toString()
                if (!txt.isNullOrBlank() && InAppBrowserPolicy.isOAuthOrBankingFlow(txt)) {
                    isOAuth = true
                }
            }
            if (checkShortForm && !hasShortForm && node.isVisibleToUser &&
                InAppBrowserPolicy.isKnownShortFormFeedNodeId(viewId)
            ) {
                hasShortForm = true
            }
            if (checkKeywords && !hasKeyword && isAddressBar) {
                val txt = node.text
                if (!txt.isNullOrBlank() && matcher.containsAny(txt)) {
                    hasKeyword = true
                }
            }

            if (hasInAppBrowserNode || hasShortForm || (isOAuth && !checkKeywords)) {
                recycleRemaining(node, root, queue)
                break
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
            recycleIfChild(node, root)
        }
        recycleRemaining(null, root, queue)
        return TreeScanResult(
            isOAuthOrBanking = isOAuth,
            hasShortFormFeed = hasShortForm,
            hasBlockedKeyword = hasKeyword,
            hasInAppBrowserNode = hasInAppBrowserNode
        )
    }

    @Suppress("DEPRECATION")
    private fun recycleIfChild(node: AccessibilityNodeInfo?, root: AccessibilityNodeInfo) {
        if (node != null && node !== root && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { node.recycle() }
        }
    }

    private fun recycleRemaining(
        current: AccessibilityNodeInfo?,
        root: AccessibilityNodeInfo,
        queue: ArrayDeque<AccessibilityNodeInfo>
    ) {
        recycleIfChild(current, root)
        while (queue.isNotEmpty()) {
            recycleIfChild(queue.removeFirst(), root)
        }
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
        val now = SystemClock.elapsedRealtime()
        if (cachedImePackages.isNotEmpty() && now - lastImeRefreshElapsedMs < IME_CACHE_TTL_MS) {
            return cachedImePackages
        }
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
        cachedImePackages = out
        lastImeRefreshElapsedMs = now
        return out
    }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var activeInstance: java.lang.ref.WeakReference<KioskGuardAccessibilityService>? = null

        fun requestLockScreen(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val service = activeInstance?.get() ?: return false
            return runCatching { service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
        }

        private const val ANDROID_FRAMEWORK_PACKAGE = "android"
        const val MAX_INSPECTED_NODES = 96
        const val CONTENT_SCAN_THROTTLE_MS = 400L
        const val OVERLAY_DEBOUNCE_MS = 1800L
        const val BLOCK_EVENT_DEBOUNCE_MS = 2_000L
        const val IME_CACHE_TTL_MS = 60_000L

        val TEXT_SELECTION_HELPER_PACKAGES = setOf(
            "com.google.android.as",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.samsung.android.app.clipboardedge",
            "com.touchtype.swiftkey",
            "com.miui.phrase",
            "com.xiaomi.inputmethod",
            "com.oplus.clipboard",
            "com.coloros.clipboard",
            "com.samsung.android.samsungpassautofill",
            "com.google.android.gms"
        )

        val TRANSIENT_UI_CLASS_HINTS = listOf(
            "PopupWindow",
            "FloatingToolbar",
            "ActionBarContextView",
            "TextAction",
            "Clipboard",
            "Paste",
            "Autofill",
            "Magnifier",
            "InputMethod",
            "SoftInputWindow",
            "CandidateView"
        )
    }
}
