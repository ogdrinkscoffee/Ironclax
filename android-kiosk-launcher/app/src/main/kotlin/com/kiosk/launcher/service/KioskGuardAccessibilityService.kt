package com.kiosk.launcher.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import com.kiosk.launcher.admin.AhoCorasickMatcher
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.ForceStopHelperPolicy
import com.kiosk.launcher.admin.GuardSuitePolicy
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.AppTimerEnforcer
import com.kiosk.launcher.usage.GuardSuiteEnforcer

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
    private var lastTamperWarnElapsedMs: Long = 0L
    private var lastForegroundPackage: String = ""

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
        val hasInAppBrowserNode: Boolean = false,
        val hasPrivateTab: Boolean = false,
        val hasBlockedShieldUrl: Boolean = false,
        val settingsGuardHint: Boolean = false
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        val isWindowChange = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val isContentOrScroll = eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED
        if (!isWindowChange && !isContentOrScroll) return

        val store = prefs ?: KioskPreferences(this).also { prefs = it }
        val packageName = event.packageName?.toString() ?: return

        // Handle explicit user-triggered Force Stop Helper passes before kiosk Settings blocking.
        // Never runs during Panic Lock and never targets Ironclax itself.
        if (store.isPanicLocked() && ForceStopSessionController.isActive()) {
            ForceStopSessionController.abortForPanic(this)
        } else if (ForceStopSessionController.isTargetSettingsExempt(packageName, store.isPanicLocked())) {
            handleForceStopAutomation()
            return
        }

        val shield = store.shieldSuitePolicy()
        val hasAppTimers = AppTimerPolicy.allTimedPackages(store.appTimerPolicy()).isNotEmpty()
        val hasGuardSuite = store.allowedSchedulePolicy().enabled ||
            store.focusProfilesPolicy().enabled ||
            shield.blockPrivateTabs ||
            shield.scanBrowserTitleAndUrl ||
            shield.lockGuardSettingsPages ||
            shield.blockSplitAndFloating ||
            shield.quarantineNewInstalls
        if (!store.guardEnabled &&
            !store.blockAllInAppBrowsers &&
            !store.blockShortFormFeeds &&
            !store.isPanicLocked() &&
            !hasAppTimers &&
            !hasGuardSuite
        ) {
            return
        }
        // The system installer has to stay reachable while an in-app update runs.
        if (!store.isPanicLocked() && store.isInstallingUpdate()) return

        val helper = policy ?: DevicePolicyHelper(this).also { policy = it }
        // Out of scheduled hours the device is a normal phone, so the guard stands down too.
        if (!store.isKioskActiveNow() || !helper.isDefaultLauncher) return

        if (packageName == this.packageName) return
        if (packageName.startsWith("com.android.systemui")) return

        // Never kill text-selection toolbars, ActionMode popups, clipboard helpers, or the active IME.
        if (isTextSelectionOrImeWindow(event, packageName)) return

        // Never block phone calls, in-call UI, or emergency dialer UI, even during Panic Lock.
        if (packageName in helper.callingPackages()) return

        if (store.isAdminTemporarilyUnlocked()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        if (shield.blockSplitAndFloating) {
            val hasSplitDivider = runCatching {
                windows?.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER } == true
            }.getOrDefault(false)
            if (hasSplitDivider) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                dispatchDebounced(
                    store = store,
                    packageName = packageName,
                    category = GuardSuitePolicy.CAT_FOCUS_AND_SCHEDULES,
                    reason = "Split-screen bypass blocked",
                    nowElapsed = nowElapsed
                )
                return
            }
        }

        val isGenuineAppSwitch = isWindowChange && packageName != lastForegroundPackage
        if (isWindowChange) {
            lastForegroundPackage = packageName
        }
        val guardEval = GuardSuiteEnforcer.evaluateAppGate(this, packageName, recordOpen = isGenuineAppSwitch)
        if (!guardEval.allowed) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            dispatchDebounced(
                store = store,
                packageName = packageName,
                category = guardEval.category,
                reason = guardEval.reason,
                resetLabel = guardEval.resetLabel,
                showPeekOption = guardEval.showPeekOption,
                showEarnedOption = guardEval.showEarnedOption,
                suspendApp = guardEval.category == GuardSuitePolicy.CAT_FOCUS_AND_SCHEDULES,
                nowElapsed = nowElapsed
            )
            return
        }

        val runtime = GuardSuiteEnforcer.rolloverRuntime(store)
        val hasTempPass = GuardSuiteEnforcer.hasActiveTemporaryPass(runtime, packageName, System.currentTimeMillis())
        if (!hasTempPass && hasAppTimers && AppTimerEnforcer.handleForegroundPackage(this, packageName)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        val windowClassName = event.className?.toString().orEmpty()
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
        val isSettingsPkg = packageName == "com.android.settings"
        val isBrowserPkg = packageName in KNOWN_BROWSER_PACKAGES || packageName in DevicePolicyHelper.UNSUPPORTED_BROWSERS

        val scanResult = if (root != null) {
            scanTree(
                root = root,
                checkOAuth = store.essentialUtilityExemptions && !store.blockAllInAppBrowsers,
                checkShortForm = store.blockShortFormFeeds,
                checkInAppBrowser = store.blockAllInAppBrowsers && !isInAppWhitelisted,
                checkPrivateTabs = shield.blockPrivateTabs && isBrowserPkg,
                checkShieldUrls = shield.scanBrowserTitleAndUrl,
                checkSettingsGuard = false,
                shieldConfig = shield,
                matcher = ensureMatcher(store)
            )
        } else {
            TreeScanResult()
        }

        if (shield.lockGuardSettingsPages && isSettingsPkg &&
            GuardSuiteEnforcer.isSettingsGuardPageBlocked(windowClassName, "")
        ) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            if (nowElapsed - lastTamperWarnElapsedMs > TAMPER_DEBOUNCE_MS) {
                lastTamperWarnElapsedMs = nowElapsed
                store.tamperWarningsCount += 1
            }
            dispatchDebounced(
                store = store,
                packageName = packageName,
                category = GuardSuitePolicy.CAT_FOCUS_AND_SCHEDULES,
                reason = "Guard permission settings are locked",
                nowElapsed = nowElapsed
            )
            return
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
            triggerUrgeReset(store, packageName, GuardSuitePolicy.CAT_FEEDS_AND_CLIPBOARD, "Short-Form Feed")
            return
        }

        if (shouldScanTree && root != null) {
            if (shield.blockPrivateTabs && scanResult.hasPrivateTab) {
                triggerUrgeReset(store, packageName, GuardSuitePolicy.CAT_WEB_AND_BROWSERS, "Private/Incognito tab blocked")
                return
            }
            if (!safeHarborFlow && shield.scanBrowserTitleAndUrl && scanResult.hasBlockedShieldUrl) {
                triggerUrgeReset(store, packageName, GuardSuitePolicy.CAT_WEB_AND_BROWSERS, "Blocked website or category")
                return
            }
            if (store.blockShortFormFeeds && scanResult.hasShortFormFeed) {
                triggerUrgeReset(store, packageName, GuardSuitePolicy.CAT_FEEDS_AND_CLIPBOARD, "Short-Form Feed")
                return
            }
            if (!safeHarborFlow && scanResult.hasBlockedKeyword) {
                triggerUrgeReset(store, packageName, GuardSuitePolicy.CAT_WEB_AND_BROWSERS, "Blocked Keyword")
                return
            }
        }

        if (!isWindowChange || !store.guardEnabled) return

        if (store.blockUnsupportedBrowsers && packageName in DevicePolicyHelper.UNSUPPORTED_BROWSERS) {
            triggerUrgeReset(store, packageName, GuardSuitePolicy.CAT_WEB_AND_BROWSERS, "Unsupported Browser")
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

    private fun dispatchDebounced(
        store: KioskPreferences,
        packageName: String,
        category: String,
        reason: String,
        resetLabel: String = "",
        showPeekOption: Boolean = false,
        showEarnedOption: Boolean = false,
        suspendApp: Boolean = false,
        nowElapsed: Long
    ) {
        if (nowElapsed - lastOverlayLaunchElapsedMs > OVERLAY_DEBOUNCE_MS) {
            lastOverlayLaunchElapsedMs = nowElapsed
            lastBlockedEventElapsedMs = nowElapsed
            GuardSuiteEnforcer.dispatchBlockScreen(
                context = this,
                packageName = packageName,
                category = category,
                reason = reason,
                resetLabel = resetLabel,
                showPeekOption = showPeekOption,
                showEarnedOption = showEarnedOption,
                suspendApp = suspendApp
            )
        }
    }

    private fun triggerUrgeReset(store: KioskPreferences, packageName: String, category: String, reason: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        dispatchDebounced(
            store = store,
            packageName = packageName,
            category = category,
            reason = reason,
            nowElapsed = SystemClock.elapsedRealtime()
        )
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
        checkPrivateTabs: Boolean,
        checkShieldUrls: Boolean,
        checkSettingsGuard: Boolean,
        shieldConfig: GuardSuitePolicy.ShieldSuiteConfig,
        matcher: AhoCorasickMatcher
    ): TreeScanResult {
        val checkKeywords = !matcher.isEmpty
        if (!checkOAuth && !checkShortForm && !checkInAppBrowser && !checkKeywords && !checkPrivateTabs && !checkShieldUrls && !checkSettingsGuard) {
            return TreeScanResult()
        }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        var isOAuth = false
        var hasShortForm = false
        var hasKeyword = false
        var hasInAppBrowserNode = false
        var hasPrivateTab = false
        var hasBlockedShieldUrl = false
        var settingsGuardHint = false

        while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
            val node = queue.removeFirst()
            visited++
            val viewId = node.viewIdResourceName
            val nodeClass = node.className?.toString()
            val isAddressBar = InAppBrowserPolicy.isBrowserAddressBarId(viewId)
            val txt = node.text?.toString()

            if (checkInAppBrowser && !hasInAppBrowserNode && node.isVisibleToUser &&
                (InAppBrowserPolicy.isEmbeddedWebViewClass(nodeClass) ||
                    InAppBrowserPolicy.isInAppBrowserNodeId(viewId) ||
                    isAddressBar)
            ) {
                hasInAppBrowserNode = true
            }
            if (checkOAuth && !isOAuth && (isAddressBar || viewId == null)) {
                if (!txt.isNullOrBlank() && InAppBrowserPolicy.isOAuthOrBankingFlow(txt)) {
                    isOAuth = true
                }
            }
            if (checkShortForm && !hasShortForm && node.isVisibleToUser &&
                InAppBrowserPolicy.isKnownShortFormFeedNodeId(viewId)
            ) {
                hasShortForm = true
            }
            if (checkPrivateTabs && !hasPrivateTab && !txt.isNullOrBlank() && GuardSuiteEnforcer.isPrivateTabHint(txt)) {
                hasPrivateTab = true
            }
            if (checkSettingsGuard && !settingsGuardHint && !txt.isNullOrBlank() &&
                GuardSuiteEnforcer.isSettingsGuardPageBlocked("", txt)
            ) {
                settingsGuardHint = true
            }
            if (checkKeywords && !hasKeyword && isAddressBar) {
                if (!txt.isNullOrBlank() && matcher.containsAny(txt)) {
                    hasKeyword = true
                }
            }
            if (checkShieldUrls && !hasBlockedShieldUrl && isAddressBar && !txt.isNullOrBlank()) {
                if (GuardSuitePolicy.isDomainBlockedByShield(shieldConfig, txt)) {
                    hasBlockedShieldUrl = true
                }
            }

            if (hasInAppBrowserNode || hasShortForm || hasPrivateTab || settingsGuardHint || hasBlockedShieldUrl || (isOAuth && !checkKeywords)) {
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
            hasInAppBrowserNode = hasInAppBrowserNode,
            hasPrivateTab = hasPrivateTab,
            hasBlockedShieldUrl = hasBlockedShieldUrl,
            settingsGuardHint = settingsGuardHint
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

    private fun handleForceStopAutomation() {
        val snap = ForceStopSessionController.snapshot()
        if (!snap.active) return
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0

        try {
            while (queue.isNotEmpty() && visited < MAX_INSPECTED_NODES) {
                val node = queue.removeFirst()
                visited++
                val text = node.text?.toString()
                val desc = node.contentDescription?.toString()
                val candidateLabel = if (!text.isNullOrBlank()) text else desc

                when (snap.phase) {
                    ForceStopHelperPolicy.Phase.OPENING_APP_INFO,
                    ForceStopHelperPolicy.Phase.TAPPING_FORCE_STOP -> {
                        if (ForceStopHelperPolicy.isForceStopLabel(candidateLabel)) {
                            val disabled = !node.isEnabled || isParentDisabled(node)
                            if (disabled) {
                                recycleRemaining(node, root, queue)
                                ForceStopSessionController.onOutcome(ForceStopHelperPolicy.Outcome.SKIPPED_DISABLED)
                                return
                            }
                            if (clickNodeOrParent(node)) {
                                recycleRemaining(node, root, queue)
                                ForceStopSessionController.onTappedForceStop()
                                return
                            }
                        }
                    }

                    ForceStopHelperPolicy.Phase.CONFIRMING_DIALOG -> {
                        if (ForceStopHelperPolicy.isConfirmButtonLabel(candidateLabel)) {
                            if (node.isEnabled && clickNodeOrParent(node)) {
                                recycleRemaining(node, root, queue)
                                ForceStopSessionController.onOutcome(ForceStopHelperPolicy.Outcome.STOPPED)
                                return
                            }
                        }
                    }

                    ForceStopHelperPolicy.Phase.IDLE -> {
                        recycleRemaining(node, root, queue)
                        return
                    }
                }

                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.addLast(it) }
                }
                recycleIfChild(node, root)
            }
        } finally {
            recycleRemaining(null, root, queue)
        }
    }

    private fun isParentDisabled(node: AccessibilityNodeInfo): Boolean {
        val parent = runCatching { node.parent }.getOrNull() ?: return false
        return try {
            !parent.isEnabled
        } finally {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                runCatching { parent.recycle() }
            }
        }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) {
            return true
        }
        val parent = runCatching { node.parent }.getOrNull() ?: return false
        return try {
            parent.isClickable && parent.isEnabled &&
                runCatching { parent.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        } finally {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                runCatching { parent.recycle() }
            }
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        private var activeInstance: java.lang.ref.WeakReference<KioskGuardAccessibilityService>? = null

        fun isConnected(): Boolean = activeInstance?.get() != null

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
        const val TAMPER_DEBOUNCE_MS = 30_000L
        const val IME_CACHE_TTL_MS = 60_000L

        val KNOWN_BROWSER_PACKAGES = setOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "org.mozilla.firefox",
            "org.mozilla.focus",
            "com.microsoft.emmx",
            "com.brave.browser",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.sec.android.app.sbrowser",
            "com.duckduckgo.mobile.android",
            "com.kiwibrowser.browser",
            "com.vivaldi.browser",
            "org.cromite.cromite"
        )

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
