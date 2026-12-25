package com.kiosk.launcher.admin

import com.kiosk.launcher.data.AppIconPresets
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports and imports non-secret kiosk policy, lock-screen styling, and allowlist configuration
 * as portable JSON. Never exports PIN hashes, salts, or tamper counters.
 */
object KioskConfigBackup {

    private const val FORMAT_VERSION = 1

    fun exportJson(prefs: KioskPreferences): String {
        val root = JSONObject().apply {
            put("format", "ironclax_kiosk_config")
            put("version", FORMAT_VERSION)
            put("kioskMode", prefs.kioskMode)
            put("allowAllApps", prefs.allowAllApps)
            put("holdToRemoveApps", prefs.holdToRemoveApps)
            put("disallowSafeBoot", prefs.disallowSafeBoot)
            put("disallowFactoryReset", prefs.disallowFactoryReset)
            put("disallowAddUser", prefs.disallowAddUser)
            put("disallowAppsControl", prefs.disallowAppsControl)
            put("statusBarLocked", prefs.statusBarLocked)
            put("keyguardDisabled", prefs.keyguardDisabled)
            put("cameraDisabled", prefs.cameraDisabled)
            put("screenCaptureDisabled", prefs.screenCaptureDisabled)
            put("usbLocked", prefs.usbLocked)
            put("dateTimeLocked", prefs.dateTimeLocked)
            put("wifiLocked", prefs.wifiLocked)
            put("bluetoothLocked", prefs.bluetoothLocked)
            put("adbLocked", prefs.adbLocked)
            put("privateDnsMode", prefs.privateDnsMode)
            put("privateDnsHost", prefs.privateDnsHost)
            put("stayAwake", prefs.stayAwake)
            put("screenTimeoutMs", prefs.screenTimeoutMs)
            put("guardEnabled", prefs.guardEnabled)
            put("showBrowserOnHome", prefs.showBrowserOnHome)
            put("blockUnsupportedBrowsers", prefs.blockUnsupportedBrowsers)
            put("blockAllInAppBrowsers", prefs.blockAllInAppBrowsers)
            put("blockPasswordClipboard", prefs.blockPasswordClipboard)
            put("blockShortFormFeeds", prefs.blockShortFormFeeds)
            put("adminUnlockMinutes", prefs.adminUnlockMinutes)
            put("themeMode", prefs.themeMode)
            put("appLocale", prefs.appLocale)
            put("buttonStyle", prefs.buttonStyle)
            put("minimalistIconsEnabled", prefs.minimalistIconsEnabled)
            put("globalIconStyle", prefs.globalIconStyle.id)
            put("globalIconShape", prefs.globalIconShape.id)
            put("globalIconAccent", prefs.globalIconAccent.orEmpty())
            put("appIconOverrides", JSONObject(AppIconPresets.encodeOverrides(prefs.appIconOverrides())))
            put("folderIconOverrides", JSONObject(AppIconPresets.encodeOverrides(prefs.folderIconOverrides())))
            put("customLockScreenEnabled", prefs.customLockScreenEnabled)
            put("lockTheme", prefs.lockTheme)
            put("lockAccent", prefs.lockAccent)
            put("lockClockStyle", prefs.lockClockStyle)
            put("lockCardStyle", prefs.lockCardStyle)
            put("lockCornerStyle", prefs.lockCornerStyle)
            put("lockClock24Hour", prefs.lockClock24Hour)
            put("lockShowSeconds", prefs.lockShowSeconds)
            put("lockShowCustomizeButton", prefs.lockShowCustomizeButton)
            put("lockUnlockMode", prefs.lockUnlockMode)
            put("lockIdleTimeoutSeconds", prefs.lockIdleTimeoutSeconds)
            put("lockCooldownSeconds", prefs.lockCooldownSeconds)
            put("lockScreenNote", prefs.lockScreenNote)
            put("lockWidgetSlots", LockScreenConfig.encodeSlots(prefs.lockWidgetSlots()))
            put("scheduleEnabled", prefs.scheduleEnabled)
            put("scheduleWindows", prefs.scheduleWindows)
            put("allowedPackages", JSONArray(prefs.allowedPackages().sorted()))
            put("domains", JSONArray(prefs.domains().sorted()))
            put("blockedKeywords", JSONArray(prefs.blockedKeywords().sorted()))
            put("inAppBrowserWhitelist", JSONArray(prefs.inAppBrowserWhitelist().sorted()))
        }
        return root.toString(2)
    }

    sealed class ImportResult {
        data class Success(val appliedFields: Int) : ImportResult()
        data class Invalid(val reason: String) : ImportResult()
    }

    fun importJson(raw: String?, prefs: KioskPreferences): ImportResult {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ImportResult.Invalid("Empty backup JSON")
        val obj = runCatching { JSONObject(text) }.getOrNull()
            ?: return ImportResult.Invalid("Malformed JSON")
        if (obj.optString("format") != "ironclax_kiosk_config") {
            return ImportResult.Invalid("Unsupported backup format")
        }

        var count = 0
        fun applyBool(key: String, setter: (Boolean) -> Unit) {
            if (obj.has(key)) {
                setter(obj.optBoolean(key))
                count++
            }
        }

        obj.optString("kioskMode").takeIf {
            it == KioskPreferences.MODE_MULTI ||
                it == KioskPreferences.MODE_SINGLE ||
                it == KioskPreferences.MODE_BROWSER
        }?.let {
            prefs.kioskMode = it
            count++
        }

        applyBool("allowAllApps") { prefs.allowAllApps = it }
        applyBool("holdToRemoveApps") { prefs.holdToRemoveApps = it }
        applyBool("disallowSafeBoot") { prefs.disallowSafeBoot = it }
        applyBool("disallowFactoryReset") { prefs.disallowFactoryReset = it }
        applyBool("disallowAddUser") { prefs.disallowAddUser = it }
        applyBool("disallowAppsControl") { prefs.disallowAppsControl = it }
        applyBool("statusBarLocked") { prefs.statusBarLocked = it }
        applyBool("keyguardDisabled") { prefs.keyguardDisabled = it }
        applyBool("cameraDisabled") { prefs.cameraDisabled = it }
        applyBool("screenCaptureDisabled") { prefs.screenCaptureDisabled = it }
        applyBool("usbLocked") { prefs.usbLocked = it }
        applyBool("dateTimeLocked") { prefs.dateTimeLocked = it }
        applyBool("wifiLocked") { prefs.wifiLocked = it }
        applyBool("bluetoothLocked") { prefs.bluetoothLocked = it }
        applyBool("adbLocked") { prefs.adbLocked = it }
        applyBool("stayAwake") { prefs.stayAwake = it }
        applyBool("guardEnabled") { prefs.guardEnabled = it }
        applyBool("showBrowserOnHome") { prefs.showBrowserOnHome = it }
        applyBool("blockUnsupportedBrowsers") { prefs.blockUnsupportedBrowsers = it }
        applyBool("blockAllInAppBrowsers") { prefs.blockAllInAppBrowsers = it }
        applyBool("blockPasswordClipboard") { prefs.blockPasswordClipboard = it }
        applyBool("blockShortFormFeeds") { prefs.blockShortFormFeeds = it }
        applyBool("customLockScreenEnabled") { prefs.customLockScreenEnabled = it }
        applyBool("lockClock24Hour") { prefs.lockClock24Hour = it }
        applyBool("lockShowSeconds") { prefs.lockShowSeconds = it }
        applyBool("lockShowCustomizeButton") { prefs.lockShowCustomizeButton = it }
        applyBool("scheduleEnabled") { prefs.scheduleEnabled = it }

        if (obj.has("privateDnsMode")) {
            prefs.privateDnsMode = KioskNetworkPolicy.normalizeDnsMode(obj.optString("privateDnsMode"))
            count++
        }
        if (obj.has("privateDnsHost")) {
            prefs.privateDnsHost = KioskNetworkPolicy.normalizeDnsHost(obj.optString("privateDnsHost")).orEmpty()
            count++
        }
        if (obj.has("screenTimeoutMs")) {
            prefs.screenTimeoutMs = KioskNetworkPolicy.clampScreenTimeoutMs(obj.optLong("screenTimeoutMs"))
            count++
        }
        if (obj.has("adminUnlockMinutes")) {
            prefs.adminUnlockMinutes = obj.optInt("adminUnlockMinutes", KioskPreferences.DEFAULT_ADMIN_UNLOCK_MINUTES)
            count++
        }
        if (obj.has("themeMode")) {
            prefs.themeMode = AppearancePolicy.normalizeThemeMode(obj.optString("themeMode"))
            count++
        }
        if (obj.has("appLocale")) {
            prefs.appLocale = AppearancePolicy.normalizeLocale(obj.optString("appLocale"))
            count++
        }
        if (obj.has("buttonStyle")) {
            prefs.buttonStyle = AppearancePolicy.normalizeButtonStyle(obj.optString("buttonStyle"))
            count++
        }
        applyBool("minimalistIconsEnabled") { prefs.minimalistIconsEnabled = it }
        if (obj.has("globalIconStyle")) {
            prefs.globalIconStyle = AppIconPresets.IconStyleMode.fromId(obj.optString("globalIconStyle"))
            count++
        }
        if (obj.has("globalIconShape")) {
            prefs.globalIconShape = AppIconPresets.IconShape.fromId(obj.optString("globalIconShape"))
            count++
        }
        if (obj.has("globalIconAccent")) {
            prefs.globalIconAccent = obj.optString("globalIconAccent").takeIf { it.isNotBlank() }
            count++
        }
        obj.optJSONObject("appIconOverrides")?.let { mapObj ->
            prefs.setAppIconOverrides(AppIconPresets.decodeOverrides(mapObj.toString()))
            count++
        }
        obj.optJSONObject("folderIconOverrides")?.let { mapObj ->
            prefs.setFolderIconOverrides(AppIconPresets.decodeOverrides(mapObj.toString()))
            count++
        }
        if (obj.has("lockTheme")) {
            prefs.lockTheme = LockScreenConfig.LockTheme.fromId(obj.optString("lockTheme")).id
            count++
        }
        if (obj.has("lockAccent")) {
            prefs.lockAccent = LockScreenConfig.LockAccent.fromId(obj.optString("lockAccent")).id
            count++
        }
        if (obj.has("lockClockStyle")) {
            prefs.lockClockStyle = LockScreenConfig.LockClockStyle.fromId(obj.optString("lockClockStyle")).id
            count++
        }
        if (obj.has("lockCardStyle")) {
            prefs.lockCardStyle = LockScreenConfig.LockCardStyle.fromId(obj.optString("lockCardStyle")).id
            count++
        }
        if (obj.has("lockCornerStyle")) {
            prefs.lockCornerStyle = LockScreenConfig.LockCornerStyle.fromId(obj.optString("lockCornerStyle")).id
            count++
        }
        if (obj.has("lockUnlockMode")) {
            prefs.lockUnlockMode = LockUnlockPolicy.normalizeMode(obj.optString("lockUnlockMode"))
            count++
        }
        if (obj.has("lockIdleTimeoutSeconds")) {
            prefs.lockIdleTimeoutSeconds = LockScreenIdlePolicy.normalizeTimeoutSeconds(
                obj.optInt("lockIdleTimeoutSeconds", LockScreenIdlePolicy.TIMEOUT_OFF)
            )
            count++
        }
        if (obj.has("lockCooldownSeconds")) {
            prefs.lockCooldownSeconds = LockCooldownPolicy.normalizeCooldownSeconds(
                obj.optInt("lockCooldownSeconds", LockCooldownPolicy.DEFAULT_COOLDOWN_SECONDS)
            )
            count++
        }
        if (obj.has("lockScreenNote")) {
            prefs.lockScreenNote = obj.optString("lockScreenNote")
            count++
        }
        if (obj.has("lockWidgetSlots")) {
            prefs.setLockWidgetSlots(LockScreenConfig.decodeSlots(obj.optString("lockWidgetSlots")))
            count++
        }
        if (obj.has("scheduleWindows")) {
            prefs.scheduleWindows = obj.optString("scheduleWindows")
            count++
        }
        obj.optJSONArray("allowedPackages")?.let { arr ->
            val current = prefs.allowedPackages()
            val next = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
            current.filter { it !in next }.forEach { prefs.setAppAllowed(it, false) }
            next.forEach { prefs.setAppAllowed(it, true) }
            count++
        }
        obj.optJSONArray("domains")?.let { arr ->
            val next = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
            prefs.setDomains(next)
            count++
        }
        obj.optJSONArray("blockedKeywords")?.let { arr ->
            val next = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
            prefs.setBlockedKeywords(next)
            count++
        }
        obj.optJSONArray("inAppBrowserWhitelist")?.let { arr ->
            val next = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            prefs.setInAppBrowserWhitelist(next)
            count++
        }
        return ImportResult.Success(count)
    }
}
