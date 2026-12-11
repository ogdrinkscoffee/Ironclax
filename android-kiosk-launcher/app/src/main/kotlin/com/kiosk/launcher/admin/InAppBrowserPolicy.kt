package com.kiosk.launcher.admin

/**
 * Identifies embedded in-app browsers (Custom Tabs, Trusted Web Activities, and in-app WebView
 * browser screens launched inside external apps) so [KioskGuardAccessibilityService] can close
 * all of them whenever `blockAllInAppBrowsers` is enabled in Admin Settings.
 *
 * Kept pure Kotlin (zero Android framework dependencies) so detection rules are unit-testable.
 */
object InAppBrowserPolicy {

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
        "internalbrowser",
        "embeddedbrowser",
        "webviewactivity",
        "oauthwebview",
        "articlewebview",
        "articlebrowser",
        "linkbrowser",
        "linkpreviewactivity",
        "iabactivity",
        "miniwebview",
        "externalappbrowser",
        "browseroverlay",
        ".browseractivity"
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

    fun shouldBlockWindow(
        blockAllInAppBrowsers: Boolean,
        packageName: String,
        className: String,
        ownPackage: String
    ): Boolean {
        if (!blockAllInAppBrowsers) return false
        val pkg = packageName.trim()
        if (pkg.isEmpty() || pkg == ownPackage) return false
        if (pkg in PROTECTED_SYSTEM_PACKAGES || pkg.startsWith("com.android.systemui")) return false

        if (pkg in EXTERNAL_WEBVIEW_PACKAGES) return true

        val normalizedClass = className.trim().lowercase()
        if (normalizedClass.isEmpty()) return false
        return IN_APP_BROWSER_CLASS_HINTS.any { hint -> normalizedClass.contains(hint) }
    }
}
