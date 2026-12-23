package com.kiosk.launcher.admin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppBrowserPolicyTest {

    private val ownPkg = "com.kiosk.launcher"

    @Test
    fun allowsEverythingWhenToggleIsOff() {
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = false,
                packageName = "com.android.chrome",
                className = "org.chromium.chrome.browser.customtabs.CustomTabActivity",
                ownPackage = ownPkg
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = false,
                packageName = "com.google.android.webview",
                className = "org.chromium.android_webview.devui.MainActivity",
                ownPackage = ownPkg
            )
        )
    }

    @Test
    fun blocksCustomTabsTwasWebViewsAndInAppBrowsersWhenToggleIsOn() {
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.android.chrome",
                className = "org.chromium.chrome.browser.customtabs.CustomTabActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.sec.android.app.sbrowser",
                className = "com.sec.android.app.sbrowser.customtabs.CustomTabActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.instagram.android",
                className = "com.facebook.browser.lite.BrowserLiteActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.reddit.frontpage",
                className = "com.reddit.frontpage.presentation.inappbrowser.InAppBrowserActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.Slack",
                className = "slack.features.webview.WebViewActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.google.android.webview",
                className = "android.app.Activity",
                ownPackage = ownPkg
            )
        )
    }

    @Test
    fun exemptsOwnLauncherNormalAppActivitiesAndSystemUi() {
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = ownPkg,
                className = "com.kiosk.launcher.ui.KioskBrowserActivity",
                ownPackage = ownPkg
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = ownPkg,
                className = "com.kiosk.launcher.ui.WebViewActivity",
                ownPackage = ownPkg
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.Slack",
                className = "slack.features.home.MainActivity",
                ownPackage = ownPkg
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.android.settings",
                className = "com.android.settings.Settings\$WebViewActivity",
                ownPackage = ownPkg
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.android.systemui",
                className = "com.android.systemui.qs.QSTileActivity",
                ownPackage = ownPkg
            )
        )
    }

    @Test
    fun detectsOAuthBankingShortFormNodesAndAddressBars() {
        assertTrue(InAppBrowserPolicy.isOAuthOrBankingFlow("https://accounts.google.com/o/oauth2/auth"))
        assertTrue(InAppBrowserPolicy.isOAuthOrBankingFlow("com.example.auth.OAuthWebViewActivity"))
        assertFalse(InAppBrowserPolicy.isOAuthOrBankingFlow("https://pornhub.com/watch"))

        assertTrue(InAppBrowserPolicy.isShortFormFeedPackage("com.zhiliaoapp.musically"))
        assertTrue(InAppBrowserPolicy.isShortFormFeedPackage("com.ss.android.ugc.trill"))
        assertFalse(InAppBrowserPolicy.isShortFormFeedPackage("org.mozilla.firefox"))

        assertTrue(InAppBrowserPolicy.isKnownShortFormFeedNodeId("com.google.android.youtube:id/reel_player_page_container"))
        assertTrue(InAppBrowserPolicy.isKnownShortFormFeedNodeId("com.instagram.android:id/clips_viewer_view_pager"))
        assertFalse(InAppBrowserPolicy.isKnownShortFormFeedNodeId("com.google.android.youtube:id/search_edit_text"))

        assertTrue(InAppBrowserPolicy.isBrowserAddressBarId("com.android.chrome:id/url_bar"))
        assertTrue(InAppBrowserPolicy.isBrowserAddressBarId("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"))
        assertFalse(InAppBrowserPolicy.isBrowserAddressBarId("com.android.chrome:id/tab_switcher_button"))
    }

    @Test
    fun blocksMetaAndWhatsAppInAppBrowsingAndEmbeddedWebViews() {
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.whatsapp",
                className = "com.whatsapp.inappbrowsing.WaInAppBrowsingActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.whatsapp",
                className = "com.whatsapp.WaWebViewActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.facebook.katana",
                className = "com.facebook.fbiab.SimpleWebViewActivity",
                ownPackage = ownPkg
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.whatsapp",
                className = "android.webkit.WebView",
                ownPackage = ownPkg
            )
        )
        assertTrue(InAppBrowserPolicy.isEmbeddedWebViewClass("android.webkit.WebView"))
        assertTrue(InAppBrowserPolicy.isEmbeddedWebViewClass("com.facebook.browser.lite.BrowserLiteWebView"))
        assertFalse(InAppBrowserPolicy.isEmbeddedWebViewClass("androidx.recyclerview.widget.RecyclerView"))

        assertTrue(InAppBrowserPolicy.isInAppBrowserNodeId("com.whatsapp:id/wa_in_app_toolbar"))
        assertTrue(InAppBrowserPolicy.isInAppBrowserNodeId("com.instagram.android:id/browser_lite_header"))
        assertFalse(InAppBrowserPolicy.isInAppBrowserNodeId("com.whatsapp:id/entry"))
    }

    @Test
    fun strictBrowserNodeBlockingRespectsToggleAndSystemExemptions() {
        assertTrue(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = "com.whatsapp",
                ownPackage = ownPkg,
                detectedBrowserNode = true
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = false,
                packageName = "com.whatsapp",
                ownPackage = ownPkg,
                detectedBrowserNode = true
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = "com.whatsapp",
                ownPackage = ownPkg,
                detectedBrowserNode = false
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = ownPkg,
                ownPackage = ownPkg,
                detectedBrowserNode = true
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = "com.android.systemui",
                ownPackage = ownPkg,
                detectedBrowserNode = true
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = "com.android.settings",
                ownPackage = ownPkg,
                detectedBrowserNode = true
            )
        )
    }

    @Test
    fun whitelistedAppsAreExemptFromWindowAndNodeBlocking() {
        val whitelist = setOf("com.Slack", "org.example.banking")

        assertTrue(InAppBrowserPolicy.isWhitelistedPackage("com.slack", whitelist))
        assertTrue(InAppBrowserPolicy.isWhitelistedPackage("  ORG.EXAMPLE.BANKING  ", whitelist))
        assertFalse(InAppBrowserPolicy.isWhitelistedPackage("com.instagram.android", whitelist))
        assertFalse(InAppBrowserPolicy.isWhitelistedPackage("com.slack", emptySet()))

        assertFalse(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.slack",
                className = "slack.features.webview.WebViewActivity",
                ownPackage = ownPkg,
                whitelistedPackages = whitelist
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockWindow(
                blockAllInAppBrowsers = true,
                packageName = "com.instagram.android",
                className = "com.facebook.browser.lite.BrowserLiteActivity",
                ownPackage = ownPkg,
                whitelistedPackages = whitelist
            )
        )
        assertFalse(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = "org.example.banking",
                ownPackage = ownPkg,
                detectedBrowserNode = true,
                whitelistedPackages = whitelist
            )
        )
        assertTrue(
            InAppBrowserPolicy.shouldBlockDetectedBrowserNode(
                blockAllInAppBrowsers = true,
                packageName = "com.whatsapp",
                ownPackage = ownPkg,
                detectedBrowserNode = true,
                whitelistedPackages = whitelist
            )
        )
    }

    @Test
    fun normalizeWhitelistDeduplicatesCaseInsensitivelyAndCapsSize() {
        val raw = mutableListOf("  com.Slack ", "com.slack", "", "   ", "org.wikipedia")
        for (i in 1..80) raw.add("com.example.app$i")

        val normalized = InAppBrowserPolicy.normalizeWhitelist(raw)
        assertTrue(normalized.size == InAppBrowserPolicy.MAX_WHITELIST_PACKAGES)
        assertTrue("com.Slack" in normalized)
        assertFalse("com.slack" in normalized)
        assertTrue("org.wikipedia" in normalized)
    }
}
