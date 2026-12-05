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
