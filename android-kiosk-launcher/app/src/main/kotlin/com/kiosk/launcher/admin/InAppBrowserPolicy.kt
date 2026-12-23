package com.kiosk.launcher.admin

/**
 * Identifies embedded in-app browsers (Custom Tabs, Trusted Web Activities, and in-app WebView
 * browser screens launched inside external apps) so [KioskGuardAccessibilityService] can close
 * them whenever `blockAllInAppBrowsers` is enabled in Admin Settings, while exempting system
 * packages and any admin-whitelisted apps to prevent false positives.
 *
 * Kept pure Kotlin (zero Android framework dependencies) so detection rules are unit-testable.
 */
object InAppBrowserPolicy {

    const val MAX_WHITELIST_PACKAGES = 60
    private const val MAX_PACKAGE_LENGTH = 160

    private val EXTERNAL_WEBVIEW_PACKAGES: Set<String> = setOf(
        "com.google.android.webview",
        "com.android.webview"
    )

    private val PROTECTED_SYSTEM_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.settings"
    )

    /**
     * Window class substrings emitted by Custom Tabs, Auth Tabs, Trusted Web Activities, Meta's
     * BrowserLite / IAB screens, and standard in-app WebView browser activities across Android apps.
     */
    private val IN_APP_BROWSER_CLASS_HINTS: List<String> = listOf(
        "customtab",
        "authtabactivity",
        "trustedwebactivity",
        "twalauncheractivity",
        "webappactivity",
        "browserlite",
        "inappbrowser",
        "inappbrowsing",
        "wainapp",
        "wawebview",
        "fbiab",
        "internalbrowser",
        "embeddedbrowser",
        "webviewactivity",
        "simplewebview",
        "webviewcontainer",
        "webviewui",
        "oauthwebview",
        "articlewebview",
        "articlebrowser",
        "linkbrowser",
        "linkpreviewactivity",
        "iabactivity",
        "iabwrapper",
        "miniwebview",
        "externalappbrowser",
        "browseroverlay",
        ".browseractivity",
        ".webactivity"
    )

    private val EMBEDDED_WEBVIEW_CLASS_HINTS: List<String> = listOf(
        "android.webkit.webview",
        "webkit.webview",
        "chromium.content",
        "geckoview",
        "browserlitewebview",
        "securewebview"
    )

    private val IN_APP_BROWSER_NODE_ID_HINTS: List<String> = listOf(
        "iab_toolbar",
        "iab_header",
        "iab_url",
        "iab_webview",
        "fb_iab",
        "browser_lite",
        "browserlite",
        "in_app_browser",
        "in_app_browsing",
        "inappbrowser",
        "inappbrowsing",
        "wa_in_app",
        "webview_url",
        "webview_toolbar",
        "webview_header",
        "webview_title_url",
        "toolbar_url",
        "url_text",
        "open_in_browser",
        "browser_close_button",
        "custom_tab_toolbar",
        "chrome_custom_tab"
    )

    private val OAUTH_BANKING_HINTS: List<String> = listOf(
        "accounts.google.com",
        "login.microsoftonline.com",
        "login.live.com",
        "appleid.apple.com",
        "auth0.com",
        "okta.com",
        "duosecurity.com",
        "oauth2",
        "oauth/authorize",
        "openbanking",
        "chase.com",
        "bankofamerica.com",
        "wellsfargo.com",
        "paypal.com",
        "stripe.com",
        "wise.com",
        "revolut.com"
    )

    private val SHORT_FORM_FEED_PACKAGES: Set<String> = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    private val SHORT_FORM_FEED_NODE_IDS: List<String> = listOf(
        "reel_recycler",
        "reel_player",
        "shorts_shelf",
        "clips_viewer",
        "clips_tab",
        "clips_container",
        "reels_viewer",
        "fb_reels",
        "spotlight_container"
    )

    private val BROWSER_ADDRESS_BAR_IDS: List<String> = listOf(
        "url_bar",
        "location_bar",
        "search_box_text",
        "mozac_browser_toolbar_url_view",
        "address_bar",
        "omnibox"
    )

    fun isOAuthOrBankingFlow(urlOrClass: String?): Boolean {
        if (urlOrClass.isNullOrBlank()) return false
        val normalized = urlOrClass.trim().lowercase()
        if (normalized.contains("oauthwebview") || normalized.contains("authtabactivity")) {
            return true
        }
        return OAUTH_BANKING_HINTS.any { hint -> normalized.contains(hint) }
    }

    fun isShortFormFeedPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName.trim().lowercase() in SHORT_FORM_FEED_PACKAGES
    }

    fun isKnownShortFormFeedNodeId(viewIdResourceName: String?): Boolean {
        if (viewIdResourceName.isNullOrBlank()) return false
        val normalized = viewIdResourceName.trim().lowercase()
        return SHORT_FORM_FEED_NODE_IDS.any { id -> normalized.contains(id) }
    }

    fun isBrowserAddressBarId(viewIdResourceName: String?): Boolean {
        if (viewIdResourceName.isNullOrBlank()) return false
        val normalized = viewIdResourceName.trim().lowercase()
        return BROWSER_ADDRESS_BAR_IDS.any { id -> normalized.contains(id) }
    }

    fun isEmbeddedWebViewClass(className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        val normalized = className.trim().lowercase()
        return EMBEDDED_WEBVIEW_CLASS_HINTS.any { hint -> normalized.contains(hint) }
    }

    fun isInAppBrowserNodeId(viewIdResourceName: String?): Boolean {
        if (viewIdResourceName.isNullOrBlank()) return false
        val normalized = viewIdResourceName.trim().lowercase()
        return IN_APP_BROWSER_NODE_ID_HINTS.any { hint -> normalized.contains(hint) }
    }

    fun normalizeWhitelist(packages: Collection<String>): Set<String> {
        val seenLower = LinkedHashSet<String>()
        val result = LinkedHashSet<String>()
        for (raw in packages) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val key = trimmed.lowercase()
            if (seenLower.add(key)) {
                result.add(trimmed.take(MAX_PACKAGE_LENGTH))
                if (result.size >= MAX_WHITELIST_PACKAGES) break
            }
        }
        return result
    }

    fun isWhitelistedPackage(packageName: String, whitelistedPackages: Set<String>): Boolean {
        if (whitelistedPackages.isEmpty()) return false
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return false
        return whitelistedPackages.any { it.trim().lowercase() == pkg }
    }

    fun isExemptPackage(packageName: String, ownPackage: String): Boolean {
        val pkg = packageName.trim()
        return pkg.isEmpty() ||
            pkg == ownPackage ||
            pkg in PROTECTED_SYSTEM_PACKAGES ||
            pkg.startsWith("com.android.systemui")
    }

    fun shouldBlockWindow(
        blockAllInAppBrowsers: Boolean,
        packageName: String,
        className: String,
        ownPackage: String,
        whitelistedPackages: Set<String> = emptySet()
    ): Boolean {
        if (!blockAllInAppBrowsers) return false
        val pkg = packageName.trim()
        if (isExemptPackage(pkg, ownPackage)) return false
        if (isWhitelistedPackage(pkg, whitelistedPackages)) return false

        if (pkg in EXTERNAL_WEBVIEW_PACKAGES) return true

        val normalizedClass = className.trim().lowercase()
        if (normalizedClass.isEmpty()) return false
        return IN_APP_BROWSER_CLASS_HINTS.any { hint -> normalizedClass.contains(hint) } ||
            isEmbeddedWebViewClass(normalizedClass)
    }

    fun shouldBlockDetectedBrowserNode(
        blockAllInAppBrowsers: Boolean,
        packageName: String,
        ownPackage: String,
        detectedBrowserNode: Boolean,
        whitelistedPackages: Set<String> = emptySet()
    ): Boolean {
        if (!blockAllInAppBrowsers || !detectedBrowserNode) return false
        if (isExemptPackage(packageName, ownPackage)) return false
        return !isWhitelistedPackage(packageName, whitelistedPackages)
    }
}
