package com.kiosk.launcher.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import com.kiosk.launcher.admin.AdminSectionPolicy
import com.kiosk.launcher.admin.AppTimerPolicy
import com.kiosk.launcher.admin.DigitalDetoxPolicy
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.admin.LockCooldownPolicy
import com.kiosk.launcher.admin.LockScreenIdlePolicy
import com.kiosk.launcher.admin.MindfulPausePolicy
import com.kiosk.launcher.schedule.KioskSchedule
import com.kiosk.launcher.schedule.KioskWindow
import com.kiosk.launcher.schedule.ScheduleParse
import java.security.SecureRandom
import java.util.Calendar
import java.util.UUID

data class PolicyEvent(val time: Long, val label: String)

data class KioskFolder(
    val id: String,
    val name: String,
    val packageNames: List<String>,
    val isLocked: Boolean = false
)

data class DailyUsageEntry(
    val date: String,
    val screenTimeSeconds: Int,
    val blockedEvents: Int
)

/**
 * All persisted kiosk state. Everything is local: the app works offline and
 * never needs an account.
 */
class KioskPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE)

    @Volatile
    private var applyingRemotePolicy: Boolean = false

    // ------------------------------------------------------------------ raw JSON
    fun raw(key: String): String? = prefs.getString(key, null)

    fun putRaw(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun wipeAllData() {
        prefs.edit().clear().commit()
    }

    // --------------------------------------------------------- passcode (4..50)
    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val editor = prefs.edit()
            .putString(KEY_PIN_SALT, PinHash.toHex(salt))
            .putString(KEY_PIN_HASH, digest(pin, salt))
            .putInt(KEY_FAILED_PIN, 0)
            .putLong(KEY_PIN_LOCKED_UNTIL, 0L)
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun checkPin(pin: String): Boolean {
        if (pin.length < MIN_PIN_LENGTH || pin.length > MAX_PIN_LENGTH || pin.isBlank()) return false
        val stored = prefs.getString(KEY_PIN_HASH, null) ?: return pin == DEFAULT_PIN
        val salt = PinHash.hexToBytes(prefs.getString(KEY_PIN_SALT, "") ?: "")
        return digest(pin, salt) == stored
    }

    var failedPinAttempts: Int
        get() = prefs.getInt(KEY_FAILED_PIN, 0)
        set(value) { prefs.edit().putInt(KEY_FAILED_PIN, value).apply() }

    var pinLockedUntilMs: Long
        get() = prefs.getLong(KEY_PIN_LOCKED_UNTIL, 0L)
        set(value) { prefs.edit().putLong(KEY_PIN_LOCKED_UNTIL, value).apply() }

    fun pinLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val diff = pinLockedUntilMs - nowMs
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    fun recordFailedPinAttempt(nowMs: Long = System.currentTimeMillis()): Int {
        val next = failedPinAttempts + 1
        if (next >= MAX_FAILED_PIN_ATTEMPTS) {
            failedPinAttempts = 0
            pinLockedUntilMs = nowMs + PIN_LOCKOUT_MS
            tamperWarningsCount += 1
            logPolicy("Tamper Warning: repeated failed passcode attempts (30s lockout)")
            return 30
        }
        failedPinAttempts = next
        return 0
    }

    fun resetPinFailures() {
        prefs.edit()
            .putInt(KEY_FAILED_PIN, 0)
            .putLong(KEY_PIN_LOCKED_UNTIL, 0L)
            .apply()
    }

    fun adminPinSaltAndHash(): Pair<String, String> {
        var salt = prefs.getString(KEY_PIN_SALT, null)
        var hash = prefs.getString(KEY_PIN_HASH, null)
        if (salt.isNullOrBlank() || hash.isNullOrBlank() || salt.length < 16 || hash.length != 64) {
            val newSalt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            salt = PinHash.toHex(newSalt)
            hash = digest(DEFAULT_PIN, newSalt)
            prefs.edit()
                .putString(KEY_PIN_SALT, salt)
                .putString(KEY_PIN_HASH, hash)
                .apply()
        }
        return salt to hash
    }

    fun applySyncedPinHash(saltHex: String, hashHex: String) {
        if (saltHex.length < 16 || hashHex.length != 64) return
        prefs.edit()
            .putString(KEY_PIN_SALT, saltHex)
            .putString(KEY_PIN_HASH, hashHex.lowercase())
            .apply()
    }

    // --------------------------------------------------- app access passcode
    fun hasAppAccessPin(): Boolean = !prefs.getString(KEY_APP_PIN_HASH, null).isNullOrBlank()

    fun setAppAccessPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_APP_PIN_SALT, PinHash.toHex(salt))
            .putString(KEY_APP_PIN_HASH, digest(pin, salt))
            .putInt(KEY_APP_PIN_FAILED, 0)
            .putLong(KEY_APP_PIN_LOCKED_UNTIL, 0L)
            .apply()
    }

    fun clearAppAccessPin() {
        prefs.edit()
            .remove(KEY_APP_PIN_SALT)
            .remove(KEY_APP_PIN_HASH)
            .putInt(KEY_APP_PIN_FAILED, 0)
            .putLong(KEY_APP_PIN_LOCKED_UNTIL, 0L)
            .apply()
    }

    fun checkAppAccessPin(pin: String): Boolean {
        if (pin.length < MIN_PIN_LENGTH || pin.length > MAX_PIN_LENGTH || pin.isBlank()) return false
        val stored = prefs.getString(KEY_APP_PIN_HASH, null) ?: return checkPin(pin)
        val salt = PinHash.hexToBytes(prefs.getString(KEY_APP_PIN_SALT, "") ?: "")
        return digest(pin, salt) == stored
    }

    fun appPinLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val diff = prefs.getLong(KEY_APP_PIN_LOCKED_UNTIL, 0L) - nowMs
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    /**
     * Same 5-attempt / 30 second rule as the admin passcode, but counted separately: guessing at
     * an app password must never lock the admin out of Admin settings.
     */
    fun recordFailedAppPinAttempt(nowMs: Long = System.currentTimeMillis()): Int {
        val next = prefs.getInt(KEY_APP_PIN_FAILED, 0) + 1
        if (next >= MAX_FAILED_PIN_ATTEMPTS) {
            prefs.edit()
                .putInt(KEY_APP_PIN_FAILED, 0)
                .putLong(KEY_APP_PIN_LOCKED_UNTIL, nowMs + PIN_LOCKOUT_MS)
                .apply()
            tamperWarningsCount += 1
            logPolicy("Repeated failed protected-app passcode attempts (30s lockout)")
            return (PIN_LOCKOUT_MS / 1000L).toInt()
        }
        prefs.edit().putInt(KEY_APP_PIN_FAILED, next).apply()
        return 0
    }

    fun resetAppPinFailures() {
        prefs.edit()
            .putInt(KEY_APP_PIN_FAILED, 0)
            .putLong(KEY_APP_PIN_LOCKED_UNTIL, 0L)
            .apply()
    }

    private fun digest(pin: String, salt: ByteArray): String = PinHash.digest(pin, salt)

    // Legacy method aliases kept for helper compatibility.
    fun hasAppPin(): Boolean = hasAppAccessPin()
    fun setAppPin(pin: String) = setAppAccessPin(pin)
    fun clearAppPin() = clearAppAccessPin()
    fun checkAppPin(pin: String): Boolean = checkAppAccessPin(pin)

    /** Packages the admin marked "Require Password", independent of the password itself. */
    fun protectedPackages(): Set<String> = passwordProtectedPackages()

    fun setAppProtected(packageName: String, protected: Boolean) =
        setAppPasswordRequired(packageName, protected)

    fun isAppProtected(packageName: String): Boolean =
        isAppPasswordRequired(packageName)

    // ---------------------------------------------------------------------- mode
    var kioskMode: String
        get() = prefs.getString(KEY_MODE, MODE_MULTI) ?: MODE_MULTI
        set(value) {
            val editor = prefs.edit().putString(KEY_MODE, value)
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    /** Closed by default: only packages an admin picks are launchable. */
    var allowAllApps: Boolean
        get() = bool(KEY_ALLOW_ALL, false)
        set(value) = setBool(KEY_ALLOW_ALL, value)

    /** Enabled by default: holding an app icon for 10 seconds on the kiosk screen removes it. */
    var holdToRemoveApps: Boolean
        get() = bool(KEY_HOLD_TO_REMOVE_APPS, true)
        set(value) = setBool(KEY_HOLD_TO_REMOVE_APPS, value)

    var hasCompletedOnboarding: Boolean
        get() = bool(KEY_ONBOARDING_COMPLETED, false)
        set(value) = setBool(KEY_ONBOARDING_COMPLETED, value)

    var workspaceTutorialSeen: Boolean
        get() = bool(KEY_WORKSPACE_TUTORIAL_COMPLETED_V2, false)
        set(value) = setBool(KEY_WORKSPACE_TUTORIAL_COMPLETED_V2, value)

    var previewSetupBannerDismissed: Boolean
        get() = bool(KEY_PREVIEW_BANNER_DISMISSED, false)
        set(value) = setBool(KEY_PREVIEW_BANNER_DISMISSED, value)

    var themeMode: String
        get() = com.kiosk.launcher.admin.AppearancePolicy.normalizeThemeMode(
            prefs.getString(KEY_THEME_MODE, com.kiosk.launcher.admin.AppearancePolicy.DEFAULT_THEME_MODE)
        )
        set(value) {
            prefs.edit().putString(
                KEY_THEME_MODE,
                com.kiosk.launcher.admin.AppearancePolicy.normalizeThemeMode(value)
            ).apply()
        }

    var appLocale: String
        get() = com.kiosk.launcher.admin.AppearancePolicy.normalizeLocale(
            prefs.getString(KEY_APP_LOCALE, com.kiosk.launcher.admin.AppearancePolicy.DEFAULT_LOCALE)
        )
        set(value) {
            prefs.edit().putString(
                KEY_APP_LOCALE,
                com.kiosk.launcher.admin.AppearancePolicy.normalizeLocale(value)
            ).apply()
        }

    /** Flat 2D button style enforced across the Android launcher. */
    var buttonStyle: String
        get() = com.kiosk.launcher.admin.AppearancePolicy.normalizeButtonStyle(
            prefs.getString(KEY_BUTTON_STYLE, com.kiosk.launcher.admin.AppearancePolicy.DEFAULT_BUTTON_STYLE)
        )
        set(value) {
            prefs.edit().putString(
                KEY_BUTTON_STYLE,
                com.kiosk.launcher.admin.AppearancePolicy.normalizeButtonStyle(value)
            ).apply()
        }

    /**
     * Automatic minimalist icon & folder adjuster. Independent from per-app [appIconOverrides].
     */
    var minimalistIconsEnabled: Boolean
        get() = bool(KEY_MINIMALIST_ICONS, false)
        set(value) = setBool(KEY_MINIMALIST_ICONS, value)

    /** Global style applied to auto-minimalized icons and defaulted for new custom icons. */
    var globalIconStyle: AppIconPresets.IconStyleMode
        get() = AppIconPresets.IconStyleMode.fromId(prefs.getString(KEY_GLOBAL_ICON_STYLE, null))
        set(value) {
            prefs.edit().putString(KEY_GLOBAL_ICON_STYLE, value.id).apply()
        }

    /** Global tile shape applied to auto-minimalized icons and defaulted for new custom icons. */
    var globalIconShape: AppIconPresets.IconShape
        get() = AppIconPresets.IconShape.fromId(prefs.getString(KEY_GLOBAL_ICON_SHAPE, null))
        set(value) {
            prefs.edit().putString(KEY_GLOBAL_ICON_SHAPE, value.id).apply()
        }

    /** Optional global accent color id (null = follow active theme accent). */
    var globalIconAccent: String?
        get() = prefs.getString(KEY_GLOBAL_ICON_ACCENT, null)
            ?.takeIf { it.isNotBlank() }
            ?.let { LockScreenConfig.LockAccent.fromId(it).id }
        set(value) {
            val clean = value?.takeIf { it.isNotBlank() }
                ?.let { LockScreenConfig.LockAccent.fromId(it).id }
            val editor = prefs.edit()
            if (clean == null) editor.remove(KEY_GLOBAL_ICON_ACCENT)
            else editor.putString(KEY_GLOBAL_ICON_ACCENT, clean)
            editor.apply()
        }

    fun clearAllCustomIcons() {
        clearAllAppIconOverrides()
        clearAllFolderIconOverrides()
    }

    fun appIconOverrides(): Map<String, AppIconPresets.AppIconOverride> =
        AppIconPresets.decodeOverrides(prefs.getString(KEY_APP_ICON_OVERRIDES, null))

    fun appIconOverride(packageName: String): AppIconPresets.AppIconOverride? =
        appIconOverrides()[packageName]

    fun setAppIconOverride(packageName: String, override: AppIconPresets.AppIconOverride?) {
        if (packageName.isBlank()) return
        val next = appIconOverrides().toMutableMap()
        if (override == null) {
            next.remove(packageName)
        } else {
            next[packageName] = override.normalized()
        }
        putRaw(KEY_APP_ICON_OVERRIDES, AppIconPresets.encodeOverrides(next))
    }

    fun setAppIconOverrides(overrides: Map<String, AppIconPresets.AppIconOverride>) {
        putRaw(KEY_APP_ICON_OVERRIDES, AppIconPresets.encodeOverrides(overrides))
    }

    fun clearAllAppIconOverrides() {
        prefs.edit().remove(KEY_APP_ICON_OVERRIDES).apply()
    }

    fun folderIconOverrides(): Map<String, AppIconPresets.AppIconOverride> =
        AppIconPresets.decodeOverrides(prefs.getString(KEY_FOLDER_ICON_OVERRIDES, null))

    fun folderIconOverride(folderId: String): AppIconPresets.AppIconOverride? =
        folderIconOverrides()[folderId]

    fun setFolderIconOverride(folderId: String, override: AppIconPresets.AppIconOverride?) {
        if (folderId.isBlank()) return
        val next = folderIconOverrides().toMutableMap()
        if (override == null) {
            next.remove(folderId)
        } else {
            next[folderId] = override.normalized()
        }
        putRaw(KEY_FOLDER_ICON_OVERRIDES, AppIconPresets.encodeOverrides(next))
    }

    fun setFolderIconOverrides(overrides: Map<String, AppIconPresets.AppIconOverride>) {
        putRaw(KEY_FOLDER_ICON_OVERRIDES, AppIconPresets.encodeOverrides(overrides))
    }

    fun clearAllFolderIconOverrides() {
        prefs.edit().remove(KEY_FOLDER_ICON_OVERRIDES).apply()
    }

    // Toggleable strong UserManager restrictions (Device Owner)
    var disallowSafeBoot: Boolean
        get() = bool(KEY_DISALLOW_SAFE_BOOT, true)
        set(value) = setBool(KEY_DISALLOW_SAFE_BOOT, value)

    var disallowFactoryReset: Boolean
        get() = bool(KEY_DISALLOW_FACTORY_RESET, true)
        set(value) = setBool(KEY_DISALLOW_FACTORY_RESET, value)

    var disallowAddUser: Boolean
        get() = bool(KEY_DISALLOW_ADD_USER, true)
        set(value) = setBool(KEY_DISALLOW_ADD_USER, value)

    var disallowAppsControl: Boolean
        get() = bool(KEY_DISALLOW_APPS_CONTROL, false)
        set(value) = setBool(KEY_DISALLOW_APPS_CONTROL, value)

    // Hardware & tamper locks (opt-in so calling, status bar, lock screen, USB & screenshots work by default)
    var statusBarLocked: Boolean
        get() = bool(KEY_STATUS_BAR, false)
        set(value) = setBool(KEY_STATUS_BAR, value)

    var keyguardDisabled: Boolean
        get() = bool(KEY_KEYGUARD, false)
        set(value) = setBool(KEY_KEYGUARD, value)

    var cameraDisabled: Boolean
        get() = bool(KEY_CAMERA, false)
        set(value) = setBool(KEY_CAMERA, value)

    var screenCaptureDisabled: Boolean
        get() = bool(KEY_SCREENSHOTS, false)
        set(value) = setBool(KEY_SCREENSHOTS, value)

    var usbLocked: Boolean
        get() = bool(KEY_USB, false)
        set(value) = setBool(KEY_USB, value)

    var dateTimeLocked: Boolean
        get() = bool(KEY_DATE_TIME, false)
        set(value) = setBool(KEY_DATE_TIME, value)

    var stayAwake: Boolean
        get() = bool(KEY_STAY_AWAKE, false)
        set(value) = setBool(KEY_STAY_AWAKE, value)

    var wifiLocked: Boolean
        get() = bool(KEY_WIFI_LOCKED, false)
        set(value) = setBool(KEY_WIFI_LOCKED, value)

    var bluetoothLocked: Boolean
        get() = bool(KEY_BLUETOOTH_LOCKED, false)
        set(value) = setBool(KEY_BLUETOOTH_LOCKED, value)

    var adbLocked: Boolean
        get() = bool(KEY_ADB_LOCKED, false)
        set(value) = setBool(KEY_ADB_LOCKED, value)

    var unknownSourcesLocked: Boolean
        get() = bool(KEY_UNKNOWN_SOURCES_LOCKED, true)
        set(value) = setBool(KEY_UNKNOWN_SOURCES_LOCKED, value)

    var vpnDnsEnabled: Boolean
        get() = bool(KEY_VPN_DNS_ENABLED, false)
        set(value) = setBool(KEY_VPN_DNS_ENABLED, value)

    var essentialUtilityExemptions: Boolean
        get() = bool(KEY_ESSENTIAL_UTILITY_EXEMPTIONS, true)
        set(value) = setBool(KEY_ESSENTIAL_UTILITY_EXEMPTIONS, value)

    var monochromeLauncher: Boolean
        get() = bool(KEY_MONOCHROME_LAUNCHER, false)
        set(value) = setBool(KEY_MONOCHROME_LAUNCHER, value)

    /** Release friction mode: "cooldown" (Timer off default), "ironclad", "partner_cosign", or "schedule_wifi". */
    var releaseMode: String
        get() = normalizeReleaseMode(prefs.getString(KEY_RELEASE_MODE, RELEASE_MODE_COOLDOWN))
        set(value) {
            val editor = prefs.edit().putString(KEY_RELEASE_MODE, normalizeReleaseMode(value))
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    /** Cooldown duration in minutes for protection loosening / safe exit. Default 0 (Timer off). */
    var coolOffDelayMinutes: Int
        get() = clampCoolOffMinutes(prefs.getInt(KEY_COOL_OFF_DELAY_MINUTES, DEFAULT_COOL_OFF_MINUTES))
        set(value) {
            val editor = prefs.edit().putInt(KEY_COOL_OFF_DELAY_MINUTES, clampCoolOffMinutes(value))
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    var releaseFrictionResetVersion: Int
        get() = prefs.getInt(KEY_RELEASE_FRICTION_RESET_VERSION, 0)
        set(value) { prefs.edit().putInt(KEY_RELEASE_FRICTION_RESET_VERSION, value).apply() }

    var releaseFrictionResetNoticeDismissed: Boolean
        get() = bool(KEY_RELEASE_FRICTION_RESET_NOTICE_DISMISSED, true)
        set(value) = setBool(KEY_RELEASE_FRICTION_RESET_NOTICE_DISMISSED, value)

    /**
     * Runs strictly once per device for this update: resets Release Friction back to
     * Cooldown with Timer off (0m), clears any pending unlock timer and stored partner
     * co-sign code, and flags the one-time notice banner.
     *
     * Returns true if the reset ran now, false if it had already been applied.
     */
    fun applyReleaseFrictionResetV1Once(): Boolean {
        if (!com.kiosk.launcher.admin.ReleaseFrictionPolicy.shouldRunOneTimeReset(releaseFrictionResetVersion)) {
            return false
        }
        val hadNonDefault =
            releaseMode != RELEASE_MODE_COOLDOWN ||
                coolOffDelayMinutes != 0 ||
                !pendingProtectionDisableJson.isNullOrBlank() ||
                hasPartnerCoSignCode()
        prefs.edit()
            .putString(KEY_RELEASE_MODE, RELEASE_MODE_COOLDOWN)
            .putInt(KEY_COOL_OFF_DELAY_MINUTES, 0)
            .remove(KEY_PENDING_PROTECTION_DISABLE)
            .remove(KEY_PARTNER_COSIGN_HASH)
            .remove(KEY_PARTNER_COSIGN_SALT)
            .putInt(KEY_RELEASE_FRICTION_RESET_VERSION, com.kiosk.launcher.admin.ReleaseFrictionPolicy.RESET_MIGRATION_VERSION)
            .putBoolean(KEY_RELEASE_FRICTION_RESET_NOTICE_DISMISSED, !hadNonDefault)
            .commit()
        if (hadNonDefault) {
            appendAuditEvent(
                type = "release_friction_reset",
                detail = "One-time update reset: Release Friction set to Cooldown (Timer off)"
            )
            logPolicy("Release Friction reset to Timer off for this update")
        }
        return true
    }

    var pendingProtectionDisableJson: String?
        get() = prefs.getString(KEY_PENDING_PROTECTION_DISABLE, null)
        set(value) {
            val editor = prefs.edit()
            if (value.isNullOrBlank()) editor.remove(KEY_PENDING_PROTECTION_DISABLE)
            else editor.putString(KEY_PENDING_PROTECTION_DISABLE, value)
            editor.apply()
        }

    fun trustedWifiSsids(): Set<String> =
        prefs.getStringSet(KEY_TRUSTED_WIFI_SSIDS, emptySet())?.toSet() ?: emptySet()

    fun setTrustedWifiSsids(ssids: Set<String>) {
        val clean = ssids.map { it.trim().take(64) }.filter { it.isNotEmpty() }.toSet()
        val editor = prefs.edit().putStringSet(KEY_TRUSTED_WIFI_SSIDS, clean)
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun hasPartnerCoSignCode(): Boolean =
        !prefs.getString(KEY_PARTNER_COSIGN_HASH, null).isNullOrBlank()

    fun setPartnerCoSignCode(code: String) {
        val clean = code.trim()
        if (clean.length < 4) return
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_PARTNER_COSIGN_SALT, PinHash.toHex(salt))
            .putString(KEY_PARTNER_COSIGN_HASH, digest(clean, salt))
            .apply()
    }

    fun clearPartnerCoSignCode() {
        prefs.edit()
            .remove(KEY_PARTNER_COSIGN_SALT)
            .remove(KEY_PARTNER_COSIGN_HASH)
            .apply()
    }

    fun partnerCoSignHashRaw(): String = prefs.getString(KEY_PARTNER_COSIGN_HASH, "") ?: ""

    fun checkPartnerCoSignCode(code: String): Boolean {
        val clean = code.trim()
        val stored = prefs.getString(KEY_PARTNER_COSIGN_HASH, null) ?: return false
        val salt = PinHash.hexToBytes(prefs.getString(KEY_PARTNER_COSIGN_SALT, "") ?: "")
        return digest(clean, salt) == stored
    }

    var lastAnchorWallMs: Long
        get() = prefs.getLong(KEY_ANCHOR_WALL_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_ANCHOR_WALL_MS, value).apply() }

    var lastAnchorElapsedMs: Long
        get() = prefs.getLong(KEY_ANCHOR_ELAPSED_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_ANCHOR_ELAPSED_MS, value).apply() }

    var privateDnsMode: String
        get() = com.kiosk.launcher.admin.KioskNetworkPolicy.normalizeDnsMode(
            prefs.getString(
                KEY_PRIVATE_DNS_MODE,
                com.kiosk.launcher.admin.KioskNetworkPolicy.DEFAULT_DNS_MODE
            )
        )
        set(value) {
            val normalized = com.kiosk.launcher.admin.KioskNetworkPolicy.normalizeDnsMode(value)
            val editor = prefs.edit().putString(KEY_PRIVATE_DNS_MODE, normalized)
            if (normalized != com.kiosk.launcher.admin.KioskNetworkPolicy.DNS_MODE_AUTO) {
                editor.putString(
                    KEY_PRIVATE_DNS_LAST_PRESET,
                    com.kiosk.launcher.admin.KioskNetworkPolicy.normalizeActivePresetMode(normalized)
                )
            }
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    var privateDnsLastPreset: String
        get() = com.kiosk.launcher.admin.KioskNetworkPolicy.normalizeActivePresetMode(
            prefs.getString(
                KEY_PRIVATE_DNS_LAST_PRESET,
                com.kiosk.launcher.admin.KioskNetworkPolicy.DNS_MODE_CLEANBROWSING
            )
        )
        set(value) {
            prefs.edit().putString(
                KEY_PRIVATE_DNS_LAST_PRESET,
                com.kiosk.launcher.admin.KioskNetworkPolicy.normalizeActivePresetMode(value)
            ).apply()
        }

    val isPrivateDnsEnabled: Boolean
        get() = privateDnsMode != com.kiosk.launcher.admin.KioskNetworkPolicy.DNS_MODE_AUTO

    var privateDnsHost: String
        get() = prefs.getString(KEY_PRIVATE_DNS_HOST, "") ?: ""
        set(value) {
            val editor = prefs.edit().putString(KEY_PRIVATE_DNS_HOST, value.trim())
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    var privateDnsLastApplyResult: Int
        get() = prefs.getInt(KEY_PRIVATE_DNS_LAST_RESULT, -1)
        set(value) {
            prefs.edit().putInt(KEY_PRIVATE_DNS_LAST_RESULT, value).apply()
        }

    var screenTimeoutMs: Long
        get() = com.kiosk.launcher.admin.KioskNetworkPolicy.clampScreenTimeoutMs(
            prefs.getLong(KEY_SCREEN_TIMEOUT_MS, 60_000L)
        )
        set(value) {
            prefs.edit().putLong(
                KEY_SCREEN_TIMEOUT_MS,
                com.kiosk.launcher.admin.KioskNetworkPolicy.clampScreenTimeoutMs(value)
            ).apply()
        }

    var guardEnabled: Boolean
        get() = bool(KEY_GUARD, false)
        set(value) = setBool(KEY_GUARD, value)

    // Custom lock screen replacement settings (opt-in)
    var customLockScreenEnabled: Boolean
        get() = bool(KEY_CUSTOM_LOCK_SCREEN, false)
        set(value) = setBool(KEY_CUSTOM_LOCK_SCREEN, value)

    var lockWidgetBattery: Boolean
        get() = bool(KEY_LOCK_WIDGET_BATTERY, true)
        set(value) = setBool(KEY_LOCK_WIDGET_BATTERY, value)

    var lockWidgetStats: Boolean
        get() = bool(KEY_LOCK_WIDGET_STATS, true)
        set(value) = setBool(KEY_LOCK_WIDGET_STATS, value)

    var lockWidgetNote: Boolean
        get() = bool(KEY_LOCK_WIDGET_NOTE, true)
        set(value) = setBool(KEY_LOCK_WIDGET_NOTE, value)

    var lockScreenNote: String
        get() = prefs.getString(KEY_LOCK_SCREEN_NOTE, "") ?: ""
        set(value) { prefs.edit().putString(KEY_LOCK_SCREEN_NOTE, value.trim()).apply() }

    var lockTheme: String
        get() {
            val raw = prefs.getString(KEY_LOCK_THEME, LockScreenConfig.LockTheme.MIDNIGHT.id)
                ?: LockScreenConfig.LockTheme.MIDNIGHT.id
            return when (raw) {
                "amoled", "amoled_pure" -> {
                    prefs.edit()
                        .putBoolean(KEY_AMOLED_ENABLED, true)
                        .putString(KEY_LOCK_THEME, LockScreenConfig.LockTheme.MIDNIGHT.id)
                        .apply()
                    LockScreenConfig.LockTheme.MIDNIGHT.id
                }
                "warm_paper" -> {
                    prefs.edit()
                        .putString(KEY_LOCK_THEME, LockScreenConfig.LockTheme.MIDNIGHT.id)
                        .apply()
                    LockScreenConfig.LockTheme.MIDNIGHT.id
                }
                else -> LockScreenConfig.LockTheme.fromId(raw).id
            }
        }
        set(value) {
            prefs.edit().putString(KEY_LOCK_THEME, LockScreenConfig.LockTheme.fromId(value).id).apply()
        }

    var amoledEnabled: Boolean
        get() = bool(KEY_AMOLED_ENABLED, false)
        set(value) = setBool(KEY_AMOLED_ENABLED, value)

    var collapsedPanelKeys: Set<String>
        get() = prefs.getStringSet(KEY_COLLAPSED_PANEL_KEYS, emptySet())?.toSet() ?: emptySet()
        set(value) { prefs.edit().putStringSet(KEY_COLLAPSED_PANEL_KEYS, value.toSet()).apply() }

    fun isPanelCollapsed(key: String): Boolean = collapsedPanelKeys.contains(key)

    fun setPanelCollapsed(key: String, collapsed: Boolean) {
        val next = collapsedPanelKeys.toMutableSet()
        if (collapsed) next.add(key) else next.remove(key)
        collapsedPanelKeys = next
    }

    var lockAccent: String
        get() = prefs.getString(KEY_LOCK_ACCENT, LockScreenConfig.LockAccent.TEAL.id)
            ?: LockScreenConfig.LockAccent.TEAL.id
        set(value) { prefs.edit().putString(KEY_LOCK_ACCENT, value).apply() }

    var materialYouEnabled: Boolean
        get() = bool(KEY_MATERIAL_YOU_ENABLED, false)
        set(value) = setBool(KEY_MATERIAL_YOU_ENABLED, value)

    var homeLayoutMode: String
        get() = com.kiosk.launcher.admin.HomeLayoutPolicy.normalizeLayoutMode(
            prefs.getString(KEY_HOME_LAYOUT_MODE, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_LAYOUT_MODE)
        )
        set(value) {
            prefs.edit().putString(
                KEY_HOME_LAYOUT_MODE,
                com.kiosk.launcher.admin.HomeLayoutPolicy.normalizeLayoutMode(value)
            ).apply()
        }

    var homeIconSizeDp: Int
        get() = com.kiosk.launcher.admin.HomeLayoutPolicy.clampIconSizeDp(
            prefs.getInt(KEY_HOME_ICON_SIZE_DP, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_ICON_SIZE_DP)
        )
        set(value) {
            prefs.edit().putInt(
                KEY_HOME_ICON_SIZE_DP,
                com.kiosk.launcher.admin.HomeLayoutPolicy.clampIconSizeDp(value)
            ).apply()
        }

    var homeGridColumns: Int
        get() = com.kiosk.launcher.admin.HomeLayoutPolicy.clampColumns(
            prefs.getInt(KEY_HOME_GRID_COLUMNS, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_COLUMNS)
        )
        set(value) {
            prefs.edit().putInt(
                KEY_HOME_GRID_COLUMNS,
                com.kiosk.launcher.admin.HomeLayoutPolicy.clampColumns(value)
            ).apply()
        }

    var homeGridVisibleRows: Int
        get() = com.kiosk.launcher.admin.HomeLayoutPolicy.clampVisibleRows(
            prefs.getInt(KEY_HOME_GRID_VISIBLE_ROWS, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_VISIBLE_ROWS)
        )
        set(value) {
            prefs.edit().putInt(
                KEY_HOME_GRID_VISIBLE_ROWS,
                com.kiosk.launcher.admin.HomeLayoutPolicy.clampVisibleRows(value)
            ).apply()
        }

    var homeRowDensity: String
        get() = com.kiosk.launcher.admin.HomeLayoutPolicy.normalizeDensity(
            prefs.getString(KEY_HOME_ROW_DENSITY, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_ROW_DENSITY)
        )
        set(value) {
            prefs.edit().putString(
                KEY_HOME_ROW_DENSITY,
                com.kiosk.launcher.admin.HomeLayoutPolicy.normalizeDensity(value)
            ).apply()
        }

    var appScaleFactor: Float
        get() = com.kiosk.launcher.admin.HomeLayoutPolicy.clampAppScale(
            prefs.getFloat(KEY_APP_SCALE_FACTOR, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_APP_SCALE)
        )
        set(value) {
            prefs.edit().putFloat(
                KEY_APP_SCALE_FACTOR,
                com.kiosk.launcher.admin.HomeLayoutPolicy.clampAppScale(value)
            ).apply()
        }

    var hiddenHomePackages: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN_HOME_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) { prefs.edit().putStringSet(KEY_HIDDEN_HOME_PACKAGES, value.toSet()).apply() }

    fun setAppHiddenOnHome(packageName: String, hidden: Boolean) {
        val next = hiddenHomePackages.toMutableSet()
        if (hidden) next.add(packageName) else next.remove(packageName)
        hiddenHomePackages = next
    }

    var hiddenAppsRequirePin: Boolean
        get() = bool(KEY_HIDDEN_APPS_REQUIRE_PIN, false)
        set(value) = setBool(KEY_HIDDEN_APPS_REQUIRE_PIN, value)

    var alwaysShowHiddenAppsButton: Boolean
        get() = bool(KEY_ALWAYS_SHOW_HIDDEN_BTN, false)
        set(value) = setBool(KEY_ALWAYS_SHOW_HIDDEN_BTN, value)

    var showHomeRecoveryStreak: Boolean
        get() = bool(KEY_HOME_SHOW_STREAK, true)
        set(value) = setBool(KEY_HOME_SHOW_STREAK, value)

    var showHomeAppSearch: Boolean
        get() = bool(KEY_HOME_SHOW_SEARCH, true)
        set(value) = setBool(KEY_HOME_SHOW_SEARCH, value)

    var showHomeAppCount: Boolean
        get() = bool(KEY_HOME_SHOW_APP_COUNT, true)
        set(value) = setBool(KEY_HOME_SHOW_APP_COUNT, value)

    var showHomeReorderButton: Boolean
        get() = bool(KEY_HOME_SHOW_REORDER, true)
        set(value) = setBool(KEY_HOME_SHOW_REORDER, value)

    var showHomeClock: Boolean
        get() = bool(KEY_HOME_SHOW_CLOCK, true)
        set(value) = setBool(KEY_HOME_SHOW_CLOCK, value)

    var showHomeBattery: Boolean
        get() = bool(KEY_HOME_SHOW_BATTERY, true)
        set(value) = setBool(KEY_HOME_SHOW_BATTERY, value)

    var showHomeRamCleaner: Boolean
        get() = bool(KEY_HOME_SHOW_RAM, true)
        set(value) = setBool(KEY_HOME_SHOW_RAM, value)

    var showHomeDate: Boolean
        get() = bool(KEY_HOME_SHOW_DATE, true)
        set(value) = setBool(KEY_HOME_SHOW_DATE, value)

    var showHomeThemeToggle: Boolean
        get() = bool(KEY_HOME_SHOW_THEME_TOGGLE, true)
        set(value) = setBool(KEY_HOME_SHOW_THEME_TOGGLE, value)

    var showHomeLocaleToggle: Boolean
        get() = bool(KEY_HOME_SHOW_LOCALE_TOGGLE, true)
        set(value) = setBool(KEY_HOME_SHOW_LOCALE_TOGGLE, value)

    var showHomeQuickControls: Boolean
        get() = bool(KEY_HOME_SHOW_QUICK_CONTROLS, true)
        set(value) = setBool(KEY_HOME_SHOW_QUICK_CONTROLS, value)

    var showHomeFocusButton: Boolean
        get() = bool(KEY_HOME_SHOW_FOCUS_BTN, true)
        set(value) = setBool(KEY_HOME_SHOW_FOCUS_BTN, value)

    var showHomeAdminButton: Boolean
        get() = bool(KEY_HOME_SHOW_ADMIN_BTN, true)
        set(value) = setBool(KEY_HOME_SHOW_ADMIN_BTN, value)

    var showHomePanicButton: Boolean
        get() = bool(KEY_HOME_SHOW_PANIC_BTN, true)
        set(value) = setBool(KEY_HOME_SHOW_PANIC_BTN, value)

    fun resetHomeLayoutAndScale() {
        prefs.edit()
            .putString(KEY_HOME_LAYOUT_MODE, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_LAYOUT_MODE)
            .putInt(KEY_HOME_ICON_SIZE_DP, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_ICON_SIZE_DP)
            .putInt(KEY_HOME_GRID_COLUMNS, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_COLUMNS)
            .putInt(KEY_HOME_GRID_VISIBLE_ROWS, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_VISIBLE_ROWS)
            .putString(KEY_HOME_ROW_DENSITY, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_ROW_DENSITY)
            .putFloat(KEY_APP_SCALE_FACTOR, com.kiosk.launcher.admin.HomeLayoutPolicy.DEFAULT_APP_SCALE)
            .putBoolean(KEY_HOME_SHOW_STREAK, true)
            .putBoolean(KEY_HOME_SHOW_SEARCH, true)
            .putBoolean(KEY_HOME_SHOW_APP_COUNT, true)
            .putBoolean(KEY_HOME_SHOW_REORDER, true)
            .putBoolean(KEY_SHOW_BROWSER_ON_HOME, true)
            .putBoolean(KEY_HOME_SHOW_CLOCK, true)
            .putBoolean(KEY_HOME_SHOW_BATTERY, true)
            .putBoolean(KEY_HOME_SHOW_RAM, true)
            .putBoolean(KEY_HOME_SHOW_DATE, true)
            .putBoolean(KEY_HOME_SHOW_THEME_TOGGLE, true)
            .putBoolean(KEY_HOME_SHOW_LOCALE_TOGGLE, true)
            .putBoolean(KEY_HOME_SHOW_QUICK_CONTROLS, true)
            .putBoolean(KEY_HOME_SHOW_FOCUS_BTN, true)
            .putBoolean(KEY_HOME_SHOW_ADMIN_BTN, true)
            .putBoolean(KEY_HOME_SHOW_PANIC_BTN, true)
            .apply()
    }

    var lockClockStyle: String
        get() = prefs.getString(KEY_LOCK_CLOCK_STYLE, LockScreenConfig.LockClockStyle.EDITORIAL.id)
            ?: LockScreenConfig.LockClockStyle.EDITORIAL.id
        set(value) { prefs.edit().putString(KEY_LOCK_CLOCK_STYLE, value).apply() }

    var lockCardStyle: String
        get() = prefs.getString(KEY_LOCK_CARD_STYLE, LockScreenConfig.LockCardStyle.FROSTED.id)
            ?: LockScreenConfig.LockCardStyle.FROSTED.id
        set(value) { prefs.edit().putString(KEY_LOCK_CARD_STYLE, value).apply() }

    var lockCornerStyle: String
        get() = prefs.getString(KEY_LOCK_CORNER_STYLE, LockScreenConfig.LockCornerStyle.ROUNDED.id)
            ?: LockScreenConfig.LockCornerStyle.ROUNDED.id
        set(value) { prefs.edit().putString(KEY_LOCK_CORNER_STYLE, value).apply() }

    var lockClock24Hour: Boolean
        get() = bool(KEY_LOCK_CLOCK_24H, true)
        set(value) = setBool(KEY_LOCK_CLOCK_24H, value)

    var lockShowSeconds: Boolean
        get() = bool(KEY_LOCK_SHOW_SECONDS, false)
        set(value) = setBool(KEY_LOCK_SHOW_SECONDS, value)

    var lockShowCustomizeButton: Boolean
        get() = bool(KEY_LOCK_SHOW_CUSTOMIZE_BTN, true)
        set(value) = setBool(KEY_LOCK_SHOW_CUSTOMIZE_BTN, value)

    var lockUnlockMode: String
        get() = com.kiosk.launcher.admin.LockUnlockPolicy.normalizeMode(
            prefs.getString(KEY_LOCK_UNLOCK_MODE, com.kiosk.launcher.admin.LockUnlockPolicy.MODE_SWIPE)
        )
        set(value) {
            prefs.edit().putString(
                KEY_LOCK_UNLOCK_MODE,
                com.kiosk.launcher.admin.LockUnlockPolicy.normalizeMode(value)
            ).apply()
        }

    fun hasLockPasscode(): Boolean = !prefs.getString(KEY_LOCK_PASS_HASH, null).isNullOrBlank()

    fun setLockPasscode(secret: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_LOCK_PASS_SALT, PinHash.toHex(salt))
            .putString(KEY_LOCK_PASS_HASH, digest(secret, salt))
            .putInt(KEY_LOCK_PASS_FAILED, 0)
            .putLong(KEY_LOCK_PASS_LOCKED_UNTIL, 0L)
            .apply()
    }

    fun clearLockPasscode() {
        prefs.edit()
            .remove(KEY_LOCK_PASS_SALT)
            .remove(KEY_LOCK_PASS_HASH)
            .putInt(KEY_LOCK_PASS_FAILED, 0)
            .putLong(KEY_LOCK_PASS_LOCKED_UNTIL, 0L)
            .apply()
    }

    fun checkLockPasscode(secret: String): Boolean {
        if (secret.length < MIN_PIN_LENGTH || secret.length > MAX_PIN_LENGTH || secret.isBlank()) return false
        val stored = prefs.getString(KEY_LOCK_PASS_HASH, null) ?: return checkPin(secret)
        val salt = PinHash.hexToBytes(prefs.getString(KEY_LOCK_PASS_SALT, "") ?: "")
        return digest(secret, salt) == stored
    }

    fun lockPasscodeLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val diff = prefs.getLong(KEY_LOCK_PASS_LOCKED_UNTIL, 0L) - nowMs
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    fun recordFailedLockPasscodeAttempt(nowMs: Long = System.currentTimeMillis()): Int {
        val next = prefs.getInt(KEY_LOCK_PASS_FAILED, 0) + 1
        if (next >= LockCooldownPolicy.MAX_FAILED_ATTEMPTS) {
            val lockoutCount = prefs.getInt(KEY_LOCK_PASS_LOCKOUT_COUNT, 0)
            val durationSeconds = LockCooldownPolicy.computeLockoutSeconds(
                configuredSeconds = lockCooldownSeconds,
                lockoutCount = lockoutCount
            )
            if (durationSeconds <= 0) {
                prefs.edit().putInt(KEY_LOCK_PASS_FAILED, 0).apply()
                tamperWarningsCount += 1
                logPolicy("Repeated failed lock screen unlock attempts")
                return 0
            }
            prefs.edit()
                .putInt(KEY_LOCK_PASS_FAILED, 0)
                .putInt(KEY_LOCK_PASS_LOCKOUT_COUNT, (lockoutCount + 1).coerceAtMost(10))
                .putLong(KEY_LOCK_PASS_LOCKED_UNTIL, nowMs + durationSeconds * 1000L)
                .apply()
            tamperWarningsCount += 1
            logPolicy("Repeated failed lock screen unlock attempts (${durationSeconds}s lockout)")
            return durationSeconds
        }
        prefs.edit().putInt(KEY_LOCK_PASS_FAILED, next).apply()
        return 0
    }

    fun resetLockPasscodeFailures() {
        prefs.edit()
            .putInt(KEY_LOCK_PASS_FAILED, 0)
            .putInt(KEY_LOCK_PASS_LOCKOUT_COUNT, 0)
            .putLong(KEY_LOCK_PASS_LOCKED_UNTIL, 0L)
            .apply()
    }

    var lockIdleTimeoutSeconds: Int
        get() = LockScreenIdlePolicy.normalizeTimeoutSeconds(
            prefs.getInt(KEY_LOCK_IDLE_TIMEOUT_SECONDS, LockScreenIdlePolicy.TIMEOUT_OFF)
        )
        set(value) {
            prefs.edit()
                .putInt(KEY_LOCK_IDLE_TIMEOUT_SECONDS, LockScreenIdlePolicy.normalizeTimeoutSeconds(value))
                .apply()
        }

    var lockCooldownSeconds: Int
        get() = LockCooldownPolicy.normalizeCooldownSeconds(
            prefs.getInt(KEY_LOCK_COOLDOWN_SECONDS, LockCooldownPolicy.DEFAULT_COOLDOWN_SECONDS)
        )
        set(value) {
            prefs.edit()
                .putInt(KEY_LOCK_COOLDOWN_SECONDS, LockCooldownPolicy.normalizeCooldownSeconds(value))
                .apply()
        }

    var homeWallpaperPath: String
        get() = prefs.getString(KEY_HOME_WALLPAPER_PATH, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_HOME_WALLPAPER_PATH, value.trim()).apply()
        }

    fun externalWidgetId(slotIndex: Int): Int {
        val idx = slotIndex.coerceIn(0, 1)
        return prefs.getInt(KEY_EXT_WIDGET_ID_PREFIX + idx, -1)
    }

    fun setExternalWidgetId(slotIndex: Int, appWidgetId: Int) {
        val idx = slotIndex.coerceIn(0, 1)
        prefs.edit().putInt(KEY_EXT_WIDGET_ID_PREFIX + idx, appWidgetId).apply()
    }

    fun externalWidgetProvider(slotIndex: Int): String {
        val idx = slotIndex.coerceIn(0, 1)
        return prefs.getString(KEY_EXT_WIDGET_PROVIDER_PREFIX + idx, "") ?: ""
    }

    fun setExternalWidgetProvider(slotIndex: Int, flattenedComponent: String) {
        val idx = slotIndex.coerceIn(0, 1)
        prefs.edit().putString(KEY_EXT_WIDGET_PROVIDER_PREFIX + idx, flattenedComponent.trim()).apply()
    }

    fun externalWidgetRequireUnlock(slotIndex: Int): Boolean {
        val idx = slotIndex.coerceIn(0, 1)
        return prefs.getBoolean(KEY_EXT_WIDGET_REQUIRE_UNLOCK_PREFIX + idx, true)
    }

    fun setExternalWidgetRequireUnlock(slotIndex: Int, required: Boolean) {
        val idx = slotIndex.coerceIn(0, 1)
        prefs.edit().putBoolean(KEY_EXT_WIDGET_REQUIRE_UNLOCK_PREFIX + idx, required).apply()
    }

    fun clearExternalWidget(slotIndex: Int) {
        val idx = slotIndex.coerceIn(0, 1)
        prefs.edit()
            .remove(KEY_EXT_WIDGET_ID_PREFIX + idx)
            .remove(KEY_EXT_WIDGET_PROVIDER_PREFIX + idx)
            .apply()
    }

    fun lockWidgetSlots(): List<LockScreenConfig.LockWidgetSlot> {
        val fallback = LockScreenConfig.defaultSlots(
            batteryEnabled = lockWidgetBattery,
            statsEnabled = lockWidgetStats,
            noteEnabled = lockWidgetNote
        )
        return LockScreenConfig.decodeSlots(prefs.getString(KEY_LOCK_WIDGET_SLOTS, null), fallback)
    }

    fun setLockWidgetSlots(slots: List<LockScreenConfig.LockWidgetSlot>) {
        val encoded = LockScreenConfig.encodeSlots(slots)
        val battery = slots.firstOrNull { it.type == LockScreenConfig.LockWidgetType.BATTERY }?.enabled ?: true
        val stats = slots.firstOrNull { it.type == LockScreenConfig.LockWidgetType.STREAK }?.enabled ?: true
        val note = slots.firstOrNull { it.type == LockScreenConfig.LockWidgetType.NOTE }?.enabled ?: true
        prefs.edit()
            .putString(KEY_LOCK_WIDGET_SLOTS, encoded)
            .putBoolean(KEY_LOCK_WIDGET_BATTERY, battery)
            .putBoolean(KEY_LOCK_WIDGET_STATS, stats)
            .putBoolean(KEY_LOCK_WIDGET_NOTE, note)
            .apply()
    }

    /**
     * Explicit record that this device was set up as a kiosk. Null only on installs that
     * predate the flag; the next cold start resolves it once with [migrateKioskState].
     * Kept separate from Home ownership so an upgrade can tell a real kiosk from a phone
     * an older build pinned by force.
     */
    var kioskEnabled: Boolean?
        get() = if (prefs.contains(KEY_KIOSK_ENABLED)) {
            prefs.getBoolean(KEY_KIOSK_ENABLED, false)
        } else {
            null
        }
        set(value) {
            val editor = prefs.edit()
            if (value == null) editor.remove(KEY_KIOSK_ENABLED)
            else editor.putBoolean(KEY_KIOSK_ENABLED, value)
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    /**
     * Resolves the explicit kiosk state for installs that predate it. [homeIsKiosk] is
     * whether Android already resolves Home to this app: the only evidence an older build
     * leaves that the device was actually running as a kiosk. Writes the result so the
     * decision is made exactly once.
     */
    fun migrateKioskState(homeIsKiosk: Boolean): KioskActivation.Decision {
        val legacyDeclined = if (prefs.contains(KEY_HOME_LAUNCHER_DECLINED)) {
            prefs.getBoolean(KEY_HOME_LAUNCHER_DECLINED, true)
        } else {
            null
        }
        val decision = KioskActivation.resolve(kioskEnabled, legacyDeclined, homeIsKiosk)
        if (!decision.migrated) return decision

        kioskEnabled = decision.enabled
        prefs.edit().remove(KEY_HOME_LAUNCHER_DECLINED).apply()
        logPolicy(
            when (decision.source) {
                KioskActivation.Source.HOME_OWNER -> "Kiosk state: on (already the Home app)"
                KioskActivation.Source.NEVER_OPTED_IN -> "Kiosk state: off (never opted in)"
                else -> "Kiosk state: ${if (decision.enabled) "on" else "off"}"
            }
        )
        return decision
    }

    // Browser & shield toggles
    var showBrowserOnHome: Boolean
        get() = bool(KEY_SHOW_BROWSER_ON_HOME, true)
        set(value) = setBool(KEY_SHOW_BROWSER_ON_HOME, value)

    var blockUnsupportedBrowsers: Boolean
        get() = bool(KEY_BLOCK_UNSUPPORTED_BROWSERS, true)
        set(value) = setBool(KEY_BLOCK_UNSUPPORTED_BROWSERS, value)

    var blockAllInAppBrowsers: Boolean
        get() = bool(KEY_BLOCK_ALL_IN_APP_BROWSERS, false)
        set(value) = setBool(KEY_BLOCK_ALL_IN_APP_BROWSERS, value)

    var blockPasswordClipboard: Boolean
        get() = bool(KEY_BLOCK_PASSWORD_CLIPBOARD, false)
        set(value) = setBool(KEY_BLOCK_PASSWORD_CLIPBOARD, value)

    var blockShortFormFeeds: Boolean
        get() = bool(KEY_BLOCK_SHORT_FEEDS, true)
        set(value) = setBool(KEY_BLOCK_SHORT_FEEDS, value)

    // --------------------------------------------------- panic & temporary admin
    var panicLockUntilMs: Long
        get() = prefs.getLong(KEY_PANIC_LOCK_UNTIL, 0L)
        set(value) { prefs.edit().putLong(KEY_PANIC_LOCK_UNTIL, value).apply() }

    var panicCount: Int
        get() = prefs.getInt(KEY_PANIC_COUNT, 0)
        set(value) { prefs.edit().putInt(KEY_PANIC_COUNT, value).apply() }

    var tamperWarningsCount: Int
        get() = prefs.getInt(KEY_TAMPER_WARNINGS, 0)
        set(value) { prefs.edit().putInt(KEY_TAMPER_WARNINGS, value).apply() }

    var adminUnlockedUntilMs: Long
        get() = prefs.getLong(KEY_ADMIN_UNLOCKED_UNTIL, 0L)
        set(value) { prefs.edit().putLong(KEY_ADMIN_UNLOCKED_UNTIL, value).apply() }

    fun isPanicLocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        panicLockUntilMs > nowMs

    fun panicRemainingMinutes(nowMs: Long = System.currentTimeMillis()): Int {
        val diff = panicLockUntilMs - nowMs
        return if (diff > 0L) ((diff + 59_999L) / 60_000L).toInt() else 0
    }

    fun triggerPanicLockdown(durationMinutes: Int = PANIC_DURATION_MINUTES) {
        val now = System.currentTimeMillis()
        panicLockUntilMs = now + durationMinutes * 60_000L
        panicCount += 1
        adminUnlockedUntilMs = 0L
        markLocalPolicyUpdated(now)
        logPolicy("Panic lockdown engaged (${durationMinutes}m), clipboard wiped")
    }

    fun clearPanicLockdown() {
        panicLockUntilMs = 0L
        markLocalPolicyUpdated()
        logPolicy("Panic lockdown cleared by Admin")
    }

    fun isAdminTemporarilyUnlocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        adminUnlockedUntilMs > nowMs

    fun adminUnlockRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val diff = adminUnlockedUntilMs - nowMs
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    /** Duration the admin window opens for, adjustable in Admin. */
    var adminUnlockMinutes: Int
        get() = prefs.getInt(KEY_ADMIN_UNLOCK_MINUTES, DEFAULT_ADMIN_UNLOCK_MINUTES)
            .coerceIn(MIN_ADMIN_UNLOCK_MINUTES, MAX_ADMIN_UNLOCK_MINUTES)
        set(value) {
            prefs.edit()
                .putInt(
                    KEY_ADMIN_UNLOCK_MINUTES,
                    value.coerceIn(MIN_ADMIN_UNLOCK_MINUTES, MAX_ADMIN_UNLOCK_MINUTES)
                )
                .apply()
        }

    fun grantTemporaryAdminWindow(minutes: Int = adminUnlockMinutes) {
        adminUnlockedUntilMs = System.currentTimeMillis() + minutes * 60_000L
        logPolicy("Temporary admin window opened (${minutes}m)")
    }

    /** Ends the window early; callers re-apply policy afterwards. */
    fun endTemporaryAdminWindow() {
        if (adminUnlockedUntilMs == 0L) return
        adminUnlockedUntilMs = 0L
        logPolicy("Temporary admin window closed")
    }

    /** Event log for kiosk administration; also used by the in-app updater. */
    var updateFeedUrl: String
        get() = prefs.getString(KEY_UPDATE_FEED, "") ?: ""
        set(value) { prefs.edit().putString(KEY_UPDATE_FEED, value.trim()).apply() }

    // ----------------------------------------------------------- in-app update
    /** True while the installer is open and its package must stay reachable. */
    var installingUpdate: Boolean
        get() = bool(KEY_INSTALLING_UPDATE, false)
        set(value) = setBool(KEY_INSTALLING_UPDATE, value)

    fun isInstallingUpdate(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!installingUpdate) return false
        // A crashed installer session must not leave the launcher permanently unpinned.
        val started = prefs.getLong(KEY_UPDATE_STARTED_AT, 0L)
        if (started > 0L && nowMs - started > UPDATE_INSTALL_TIMEOUT_MS) {
            installingUpdate = false
            return false
        }
        return true
    }

    fun beginUpdateInstall() {
        installingUpdate = true
        prefs.edit().putLong(KEY_UPDATE_STARTED_AT, System.currentTimeMillis()).apply()
    }

    fun finishUpdateInstall() {
        installingUpdate = false
    }

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) { prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply() }

    /** Version code the admin skipped with "later", so the card can stay quiet. */
    var skippedUpdateVersionCode: Int
        get() = prefs.getInt(KEY_SKIPPED_UPDATE_CODE, 0)
        set(value) { prefs.edit().putInt(KEY_SKIPPED_UPDATE_CODE, value).apply() }

    var lastAppliedVersionCode: Int
        get() = prefs.getInt(KEY_LAST_APPLIED_VERSION_CODE, 0)
        set(value) { prefs.edit().putInt(KEY_LAST_APPLIED_VERSION_CODE, value).apply() }

    var v204EmergencyResetCompleted: Boolean
        get() = prefs.getBoolean(KEY_V204_RESET_COMPLETED, false)
        set(value) { prefs.edit().putBoolean(KEY_V204_RESET_COMPLETED, value).apply() }

    var v205EmergencyResetCompleted: Boolean
        get() = prefs.getBoolean(KEY_V205_RESET_COMPLETED, false)
        set(value) { prefs.edit().putBoolean(KEY_V205_RESET_COMPLETED, value).commit() }

    var pendingV205UninstallLaunch: Boolean
        get() = prefs.getBoolean(KEY_V205_PENDING_UNINSTALL, false)
        set(value) { prefs.edit().putBoolean(KEY_V205_PENDING_UNINSTALL, value).commit() }

    /**
     * True if any setting, allowlist, passcode, or log key other than [KEY_LAST_APPLIED_VERSION_CODE]
     * exists yet — used to distinguish an upgrade from an older version without a version marker
     * from a genuinely blank fresh install.
     */
    fun hasAnyPersistedState(): Boolean = runCatching {
        prefs.all.keys.any { it != KEY_LAST_APPLIED_VERSION_CODE }
    }.getOrDefault(false)

    fun setLastAppliedVersionCodeNow(versionCode: Int) {
        if (versionCode > 0) {
            prefs.edit().putInt(KEY_LAST_APPLIED_VERSION_CODE, versionCode).commit()
        }
    }

    /**
     * Synchronously wipes all persisted kiosk preferences, allowlists, passcodes, schedules,
     * appearance overrides, and self-improvement data so an app update cleanly applies fresh
     * defaults, while preserving optional [preservedKioskEnabled] opt-in continuity and recording
     * [versionCode] so the reset happens once per upgrade.
     */
    fun clearAllForUpdate(versionCode: Int, preservedKioskEnabled: Boolean? = null) {
        val editor = prefs.edit().clear()
        if (preservedKioskEnabled != null) {
            editor.putBoolean(KEY_KIOSK_ENABLED, preservedKioskEnabled)
        }
        if (versionCode > 0) {
            editor.putInt(KEY_LAST_APPLIED_VERSION_CODE, versionCode)
        }
        editor.commit()
    }

    // ----------------------------------------------------------------- allowlist
    fun allowedPackages(): Set<String> =
        prefs.getStringSet(KEY_ALLOWED, emptySet())?.toSet() ?: emptySet()

    fun setAppAllowed(packageName: String, allowed: Boolean) {
        val next = allowedPackages().toMutableSet()
        if (allowed) next.add(packageName) else next.remove(packageName)
        val editor = prefs.edit().putStringSet(KEY_ALLOWED, next)
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun setAllowedPackages(value: Set<String>) {
        val editor = prefs.edit().putStringSet(KEY_ALLOWED, value.toMutableSet())
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun clearAllowedPackagesForScope(weekend: Boolean = false) {
        allowAllApps = false
        if (scheduleEnabled) {
            val key = if (weekend) KEY_WEEKEND_ALLOWED else KEY_WEEKDAY_ALLOWED
            val editor = prefs.edit().putStringSet(key, emptySet<String>())
            stampPolicyIfLocal(editor)
            editor.apply()
        } else {
            setAllowedPackages(emptySet())
        }
    }

    /**
     * Removes an app directly from the kiosk screen (allowlist, folders, home order, and
     * lock-screen quick-launch dock). If "Allow every app" is on and [visiblePackagesSnapshot]
     * is supplied, transitions cleanly to an explicit allowlist containing the remaining apps.
     */
    fun removeAppFromKioskScreen(
        packageName: String,
        visiblePackagesSnapshot: Collection<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (packageName.isBlank()) return false

        if (allowAllApps) {
            val remaining = visiblePackagesSnapshot
                .filter { it.isNotBlank() && it != packageName }
                .toSet()
            if (remaining.isNotEmpty() || visiblePackagesSnapshot.isNotEmpty()) {
                if (scheduleEnabled) {
                    val weekday = (weekdayPackages().ifEmpty { remaining } - packageName).toMutableSet()
                    val weekend = (weekendPackages().ifEmpty { remaining } - packageName).toMutableSet()
                    prefs.edit()
                        .putStringSet(KEY_WEEKDAY_ALLOWED, weekday)
                        .putStringSet(KEY_WEEKEND_ALLOWED, weekend)
                        .apply()
                } else {
                    prefs.edit().putStringSet(KEY_ALLOWED, remaining.toMutableSet()).apply()
                }
                allowAllApps = false
            } else {
                setAppAllowed(packageName, false)
                setDayAllowed(packageName, false, weekend = false)
                setDayAllowed(packageName, false, weekend = true)
            }
        } else if (scheduleEnabled) {
            if (isWithinKioskHours(nowMs)) {
                setDayAllowed(packageName, false, KioskSchedule.isWeekend(nowMs))
            } else {
                setDayAllowed(packageName, false, weekend = false)
                setDayAllowed(packageName, false, weekend = true)
            }
        } else {
            setAppAllowed(packageName, false)
        }

        val updatedFolders = mutableListOf<KioskFolder>()
        val removedFolderIds = mutableSetOf<String>()
        for (folder in homeFolders()) {
            val filtered = folder.packageNames.filter { it != packageName }
            if (filtered.isEmpty()) {
                removedFolderIds.add("folder:${folder.id}")
            } else {
                updatedFolders.add(folder.copy(packageNames = filtered))
            }
        }
        saveHomeFolders(updatedFolders)

        val currentOrder = homeItemsOrder
        if (currentOrder.isNotEmpty()) {
            homeItemsOrder = currentOrder.filter { it != "app:$packageName" && it !in removedFolderIds }
        }

        val quickApps = lockScreenQuickApps()
        if (packageName in quickApps) {
            setLockScreenQuickApps(quickApps.filter { it != packageName })
        }
        return true
    }

    /**
     * Everything the grid, the lock screen dock and the launch gate ask before an app opens.
     * With a schedule on, an app is allowed outside the kiosk windows regardless of the lists,
     * because the device is a normal phone then. An unreadable schedule keeps the kiosk strict
     * (see [isWithinKioskHours]) rather than quietly turning the restrictions off.
     */
    fun isAllowed(packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (allowAllApps) return true
        if (!scheduleEnabled) return allowedPackages().contains(packageName)
        if (!isWithinKioskHours(nowMs)) return true
        return allowedPackagesForDay(KioskSchedule.isWeekend(nowMs)).contains(packageName)
    }

    // ------------------------------------------------------------------ schedule
    /** Master switch for time-based kiosk mode; off keeps the plain single allowlist. */
    var scheduleEnabled: Boolean
        get() = bool(KEY_SCHEDULE_ENABLED, false)
        set(value) = setBool(KEY_SCHEDULE_ENABLED, value)

    /** The schedule text exactly as the admin typed it, one window per line. */
    var scheduleWindows: String
        get() = prefs.getString(KEY_SCHEDULE_WINDOWS, "") ?: ""
        set(value) {
            val editor = prefs.edit().putString(KEY_SCHEDULE_WINDOWS, value.trim())
            stampPolicyIfLocal(editor)
            editor.apply()
        }

    fun scheduleWindowsParsed(): ScheduleParse = KioskSchedule.parse(scheduleWindows)

    private fun parsedWindows(): List<KioskWindow>? =
        (scheduleWindowsParsed() as? ScheduleParse.Parsed)?.windows

    /**
     * True when kiosk mode may be enforced right now.
     *
     * A schedule with no windows, or one the parser cannot read, counts as kiosk time: a typo must
     * not hand a pinned device back as a normal phone. Outside a real window it is false, which is
     * what turns the device into a normal phone.
     */
    fun isWithinKioskHours(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!scheduleEnabled) return true
        val windows = parsedWindows() ?: return true
        if (windows.isEmpty()) return true
        return KioskSchedule.isKioskTime(windows, nowMs)
    }

    /** True when the kiosk is both opted in and inside its scheduled hours. */
    fun isKioskActiveNow(nowMs: Long = System.currentTimeMillis()): Boolean =
        kioskEnabled == true && isWithinKioskHours(nowMs)

    fun weekdayPackages(): Set<String> =
        prefs.getStringSet(KEY_WEEKDAY_ALLOWED, emptySet())?.toSet() ?: emptySet()

    fun weekendPackages(): Set<String> =
        prefs.getStringSet(KEY_WEEKEND_ALLOWED, emptySet())?.toSet() ?: emptySet()

    fun allowedPackagesForDay(weekend: Boolean): Set<String> =
        if (weekend) weekendPackages() else weekdayPackages()

    fun setDayAllowed(packageName: String, allowed: Boolean, weekend: Boolean) {
        val next = allowedPackagesForDay(weekend).toMutableSet()
        if (allowed) next.add(packageName) else next.remove(packageName)
        val editor = prefs.edit()
            .putStringSet(if (weekend) KEY_WEEKEND_ALLOWED else KEY_WEEKDAY_ALLOWED, next)
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun isDayAllowed(packageName: String, weekend: Boolean): Boolean =
        allowedPackagesForDay(weekend).contains(packageName)

    /** The list that applies right now; lock task packages must follow it, not the legacy set. */
    fun allowedPackagesNow(nowMs: Long = System.currentTimeMillis()): Set<String> =
        if (!scheduleEnabled) allowedPackages()
        else allowedPackagesForDay(KioskSchedule.isWeekend(nowMs))

    /** True when the app is on any list, which is what the per-app password row keys off. */
    fun isAllowlistedAnywhere(packageName: String): Boolean =
        allowedPackages().contains(packageName) ||
            weekdayPackages().contains(packageName) ||
            weekendPackages().contains(packageName)

    /**
     * Seeds the weekday and weekend lists from the old single allowlist the first time a schedule
     * is turned on, so enabling it never silently empties what the kiosk may run.
     */
    fun seedDayListsFromLegacyAllowlist() {
        if (weekdayPackages().isNotEmpty() || weekendPackages().isNotEmpty()) return
        val legacy = allowedPackages()
        if (legacy.isEmpty()) return
        prefs.edit()
            .putStringSet(KEY_WEEKDAY_ALLOWED, legacy.toMutableSet())
            .putStringSet(KEY_WEEKEND_ALLOWED, legacy.toMutableSet())
            .apply()
    }

    /** Last kiosk state a schedule check applied, so a boundary is logged once, not per resume. */
    var scheduleObservedActive: Boolean
        get() = bool(KEY_SCHEDULE_OBSERVED, false)
        set(value) = setBool(KEY_SCHEDULE_OBSERVED, value)

    // ------------------------------------------------------- custom lock screen
    var customLockScreen: Boolean
        get() = customLockScreenEnabled
        set(value) { customLockScreenEnabled = value }

    /** Admin-picked dock apps, kept in the order the admin saved them. */
    fun quickLaunchPackages(): List<String> = lockScreenQuickApps()

    fun setQuickLaunchPackages(packages: List<String>) = setLockScreenQuickApps(packages)

    /**
     * Set while the screen is off, so a receiver that starts in a fresh process still
     * knows the custom lock screen is owed. An unlock clears it.
     */
    var lockScreenPending: Boolean
        get() = bool(KEY_LOCK_SCREEN_PENDING, false)
        set(value) = setBool(KEY_LOCK_SCREEN_PENDING, value)

    // ------------------------------------------------------------ watchdog liveness
    /**
     * True only while one of this app's own screens is in front. It is cleared when the last one
     * pauses, so a value still set after the process is gone means the kiosk died on screen.
     */
    var kioskUiVisible: Boolean
        get() = bool(KEY_KIOSK_UI_VISIBLE, false)
        set(value) = setBool(KEY_KIOSK_UI_VISIBLE, value)

    /** Refreshed by the application every 30 seconds; silence means the process is gone. */
    var launcherHeartbeatMs: Long
        get() = prefs.getLong(KEY_LAUNCHER_HEARTBEAT, 0L)
        set(value) { prefs.edit().putLong(KEY_LAUNCHER_HEARTBEAT, value).apply() }

    /** Flushed synchronously from the uncaught exception handler so the crash retry restores immediately. */
    fun recordProcessCrashForWatchdog() {
        prefs.edit().putLong(KEY_LAUNCHER_HEARTBEAT, 0L).commit()
    }

    fun passwordProtectedPackages(): Set<String> {
        val primary = prefs.getStringSet(KEY_APP_PASSWORD_PACKAGES, null)
        if (primary != null) return primary.toSet()
        return prefs.getStringSet(KEY_LEGACY_PROTECTED_PACKAGES, emptySet())?.toSet() ?: emptySet()
    }

    fun isAppPasswordRequired(packageName: String): Boolean =
        com.kiosk.launcher.admin.AppPasswordPolicy.requiresPassword(
            packageName,
            passwordProtectedPackages()
        )

    fun setAppPasswordRequired(packageName: String, required: Boolean) {
        val next = passwordProtectedPackages().toMutableSet()
        if (required) next.add(packageName) else next.remove(packageName)
        val editor = prefs.edit()
            .putStringSet(KEY_APP_PASSWORD_PACKAGES, next)
            .remove(KEY_LEGACY_PROTECTED_PACKAGES)
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun setPasswordProtectedPackages(packages: Set<String>) {
        val editor = prefs.edit()
            .putStringSet(KEY_APP_PASSWORD_PACKAGES, packages.toMutableSet())
            .remove(KEY_LEGACY_PROTECTED_PACKAGES)
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun lockScreenQuickApps(): List<String> {
        val raw = prefs.getString(KEY_LOCK_QUICK_APPS, null)
        if (raw != null) {
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { i ->
                    array.optString(i)?.takeIf { it.isNotBlank() }
                }.distinct()
            }.getOrDefault(emptyList())
        }
        return LockScreenShortcuts.decode(prefs.getString(KEY_LOCK_SCREEN_QUICK_LAUNCH, null))
    }

    fun setLockScreenQuickApps(packages: List<String>) {
        val array = JSONArray()
        packages.distinct()
            .take(com.kiosk.launcher.admin.AppPasswordPolicy.MAX_QUICK_LAUNCH_APPS)
            .forEach { array.put(it) }
        putRaw(KEY_LOCK_QUICK_APPS, array.toString())
    }

    // ---------------------------------------------------- mindful launch pause
    fun mindfulPauseSeconds(packageName: String): Int {
        val map = allMindfulPauseSeconds()
        return MindfulPausePolicy.clamp(map[packageName] ?: 0)
    }

    fun setMindfulPauseSeconds(packageName: String, seconds: Int) {
        val clean = MindfulPausePolicy.clamp(seconds)
        val current = allMindfulPauseSeconds().toMutableMap()
        if (clean > 0) {
            current[packageName] = clean
        } else {
            current.remove(packageName)
        }
        val obj = JSONObject()
        current.forEach { (pkg, sec) -> obj.put(pkg, sec) }
        putRaw(KEY_MINDFUL_PAUSE_SECONDS, obj.toString())
    }

    fun allMindfulPauseSeconds(): Map<String, Int> {
        val raw = prefs.getString(KEY_MINDFUL_PAUSE_SECONDS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val sec = MindfulPausePolicy.clamp(obj.optInt(pkg, 0))
                if (sec > 0) {
                    result[pkg] = sec
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    // --------------------------------------------------------- uninstall blocks
    /**
     * Packages this app currently holds an uninstall block on. Recording them is what
     * lets a later pass release an app whose block was applied by an older build.
     */
    fun uninstallBlockedPackages(): Set<String> =
        prefs.getStringSet(KEY_UNINSTALL_BLOCKED, emptySet())?.toSet() ?: emptySet()

    fun setUninstallBlockedPackages(value: Set<String>) {
        prefs.edit().putStringSet(KEY_UNINSTALL_BLOCKED, value.toMutableSet()).apply()
    }

    /**
     * True once the one-time release sweep for blocks left by older builds has run. After
     * that a release pass only touches the recorded packages, so cold starts with the
     * kiosk off no longer walk the whole package list.
     */
    var uninstallReleaseSwept: Boolean
        get() = bool(KEY_UNINSTALL_RELEASE_SWEPT, false)
        set(value) = setBool(KEY_UNINSTALL_RELEASE_SWEPT, value)

    // ------------------------------------------------------------------- browser
    fun domains(): Set<String> =
        prefs.getStringSet(KEY_DOMAINS, DEFAULT_DOMAINS)?.toSet() ?: DEFAULT_DOMAINS

    fun setDomains(value: Set<String>) {
        val editor = prefs.edit().putStringSet(KEY_DOMAINS, value.toMutableSet())
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun blockedKeywords(): Set<String> =
        prefs.getStringSet(KEY_BLOCKED_KEYWORDS, DEFAULT_BLOCKED_KEYWORDS)?.toSet()
            ?: DEFAULT_BLOCKED_KEYWORDS

    fun setBlockedKeywords(value: Set<String>) {
        val editor = prefs.edit().putStringSet(KEY_BLOCKED_KEYWORDS, value.toMutableSet())
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    fun inAppBrowserWhitelist(): Set<String> =
        InAppBrowserPolicy.normalizeWhitelist(
            prefs.getStringSet(KEY_IN_APP_BROWSER_WHITELIST, emptySet()).orEmpty()
        )

    fun setInAppBrowserWhitelist(value: Collection<String>) {
        val normalized = InAppBrowserPolicy.normalizeWhitelist(value)
        val editor = prefs.edit().putStringSet(KEY_IN_APP_BROWSER_WHITELIST, normalized.toMutableSet())
        stampPolicyIfLocal(editor)
        editor.apply()
    }

    // -------------------------------------------------------------------- streak
    var streak: Int
        get() = prefs.getInt(KEY_STREAK, 0)
        set(value) { prefs.edit().putInt(KEY_STREAK, value).apply() }

    var bestStreak: Int
        get() = prefs.getInt(KEY_BEST, 0)
        set(value) { prefs.edit().putInt(KEY_BEST, value).apply() }

    var lastCleanDay: Long
        get() = prefs.getLong(KEY_LAST_CLEAN, 0L)
        set(value) { prefs.edit().putLong(KEY_LAST_CLEAN, value).apply() }

    /** Local calendar epoch-day so midnight rollovers honor the device timezone. */
    fun today(): Long = localEpochDay()

    /** Returns false when today was already logged. */
    fun markTodayClean(): Boolean {
        val day = today()
        if (lastCleanDay == day) return false
        streak = if (lastCleanDay == day - 1L) streak + 1 else 1
        if (streak > bestStreak) bestStreak = streak
        lastCleanDay = day
        return true
    }

    // --------------------------------------------------- daily usage & blocks
    fun dailyUsageHistory(): List<DailyUsageEntry> {
        val rawJson = raw(KEY_DAILY_USAGE_HISTORY) ?: return emptyList()
        return try {
            val array = JSONArray(rawJson)
            val byDate = linkedMapOf<String, DailyUsageEntry>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val date = obj.optString("date", "").trim()
                if (!DAILY_DATE_REGEX.matches(date)) continue
                val screenSecs = obj.optInt("screenTimeSeconds", 0)
                    .coerceIn(0, MAX_DAILY_SCREEN_TIME_SECONDS)
                val blocks = obj.optInt("blockedEvents", 0)
                    .coerceIn(0, MAX_DAILY_BLOCK_EVENTS)
                val existing = byDate[date]
                byDate[date] = if (existing == null) {
                    DailyUsageEntry(date, screenSecs, blocks)
                } else {
                    DailyUsageEntry(
                        date = date,
                        screenTimeSeconds = maxOf(existing.screenTimeSeconds, screenSecs),
                        blockedEvents = maxOf(existing.blockedEvents, blocks)
                    )
                }
            }
            byDate.values.sortedBy { it.date }.takeLast(MAX_DAILY_USAGE_HISTORY_DAYS)
        } catch (e: Exception) {
            android.util.Log.w("KioskPreferences", "Failed to parse daily usage history: ${e.message}")
            emptyList()
        }
    }

    private fun saveDailyUsageHistory(entries: List<DailyUsageEntry>) {
        val normalized = normalizeDailyUsageEntries(entries)
        val array = JSONArray()
        normalized.forEach { entry ->
            array.put(
                JSONObject()
                    .put("date", entry.date)
                    .put("screenTimeSeconds", entry.screenTimeSeconds)
                    .put("blockedEvents", entry.blockedEvents)
            )
        }
        putRaw(KEY_DAILY_USAGE_HISTORY, array.toString())
    }

    fun todayBlockedEvents(nowMs: Long = System.currentTimeMillis()): Int {
        val today = localDateIso(nowMs)
        return dailyUsageHistory().firstOrNull { it.date == today }?.blockedEvents ?: 0
    }

    fun recordBlockedEvent(nowMs: Long = System.currentTimeMillis()): Int {
        val today = localDateIso(nowMs)
        val current = dailyUsageHistory().associateBy { it.date }.toMutableMap()
        val existing = current[today]
        val nextCount = ((existing?.blockedEvents ?: 0) + 1).coerceIn(0, MAX_DAILY_BLOCK_EVENTS)
        current[today] = DailyUsageEntry(
            date = today,
            screenTimeSeconds = existing?.screenTimeSeconds ?: 0,
            blockedEvents = nextCount
        )
        saveDailyUsageHistory(current.values.toList())
        return nextCount
    }

    fun recordScreenTimeSeconds(seconds: Int, nowMs: Long = System.currentTimeMillis()) {
        val today = localDateIso(nowMs)
        val clamped = seconds.coerceIn(0, MAX_DAILY_SCREEN_TIME_SECONDS)
        val current = dailyUsageHistory().associateBy { it.date }.toMutableMap()
        val existing = current[today]
        val nextSecs = maxOf(existing?.screenTimeSeconds ?: 0, clamped)
        if (existing != null && existing.screenTimeSeconds == nextSecs) return
        current[today] = DailyUsageEntry(
            date = today,
            screenTimeSeconds = nextSecs,
            blockedEvents = existing?.blockedEvents ?: 0
        )
        saveDailyUsageHistory(current.values.toList())
    }

    fun mergeDailyUsageHistory(incoming: List<DailyUsageEntry>) {
        if (incoming.isEmpty()) return
        val merged = normalizeDailyUsageEntries(dailyUsageHistory() + incoming)
        saveDailyUsageHistory(merged)
    }

    // --------------------------------------------------------------- policy log
    fun policyEvents(): List<PolicyEvent> {
        val raw = raw(KEY_POLICY_LOG) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let {
                    PolicyEvent(it.optLong("t"), it.optString("l"))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun logPolicy(label: String) {
        val events = policyEvents().toMutableList()
        val previous = events.firstOrNull()
        if (previous != null && previous.label == label &&
            System.currentTimeMillis() - previous.time < 5_000
        ) {
            return
        }
        events.add(0, PolicyEvent(System.currentTimeMillis(), label))
        val array = JSONArray()
        events.take(20).forEach { array.put(JSONObject().put("t", it.time).put("l", it.label)) }
        putRaw(KEY_POLICY_LOG, array.toString())
    }

    fun auditEvents(): List<JSONObject> {
        val raw = raw(KEY_AUDIT_EVENTS) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    fun appendAuditEvent(type: String, detail: String) {
        val cleanType = type.trim().take(40).ifEmpty { "policy" }
        val cleanDetail = detail.trim().take(240)
        if (cleanDetail.isEmpty()) return
        val existing = auditEvents().toMutableList()
        val now = System.currentTimeMillis()
        val event = JSONObject()
            .put("id", "evt-" + now + "-" + existing.size)
            .put("type", cleanType)
            .put("detail", cleanDetail)
            .put("atMs", now)
        existing.add(0, event)
        val array = JSONArray()
        existing.take(60).forEach { array.put(it) }
        putRaw(KEY_AUDIT_EVENTS, array.toString())
    }

    // ------------------------------------------------------------------ helpers
    private fun bool(key: String, default: Boolean) = prefs.getBoolean(key, default)

    private fun setBool(key: String, value: Boolean) {
        val editor = prefs.edit().putBoolean(key, value)
        if (key !in NON_POLICY_BOOL_KEYS) {
            stampPolicyIfLocal(editor)
        }
        editor.apply()
    }

    private fun stampPolicyIfLocal(editor: SharedPreferences.Editor) {
        if (!applyingRemotePolicy) {
            editor.putLong(KEY_LOCAL_POLICY_UPDATED_MS, nextPolicyStamp())
        }
    }

    private fun nextPolicyStamp(nowMs: Long = System.currentTimeMillis()): Long {
        val current = localPolicyUpdatedAtMs
        val cleanNow = nowMs.coerceAtLeast(1L)
        return if (cleanNow > current) cleanNow else current + 1L
    }

    var localPolicyUpdatedAtMs: Long
        get() = prefs.getLong(KEY_LOCAL_POLICY_UPDATED_MS, 0L).coerceAtLeast(0L)
        set(value) { prefs.edit().putLong(KEY_LOCAL_POLICY_UPDATED_MS, value.coerceAtLeast(0L)).apply() }

    fun markLocalPolicyUpdated(nowMs: Long = System.currentTimeMillis()) {
        if (applyingRemotePolicy) return
        prefs.edit().putLong(KEY_LOCAL_POLICY_UPDATED_MS, nextPolicyStamp(nowMs)).apply()
    }

    fun recordRemotePolicyApplied(remoteUpdatedMs: Long) {
        val stamped = maxOf(localPolicyUpdatedAtMs, remoteUpdatedMs.coerceAtLeast(0L))
        prefs.edit().putLong(KEY_LOCAL_POLICY_UPDATED_MS, stamped).apply()
    }

    fun <T> runRemotePolicyApply(remoteUpdatedMs: Long, block: () -> T): T {
        val prev = applyingRemotePolicy
        applyingRemotePolicy = true
        return try {
            block()
        } finally {
            applyingRemotePolicy = prev
            recordRemotePolicyApplied(remoteUpdatedMs)
        }
    }


    // --------------------------------------------------- home folders & layout
    fun homeFolders(): List<KioskFolder> {
        val raw = prefs.getString(KEY_HOME_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id") ?: return@mapNotNull null
                val name = obj.optString("name") ?: "Folder"
                val isLocked = obj.optBoolean("isLocked", false)
                val pkgsArray = obj.optJSONArray("packageNames") ?: JSONArray()
                val pkgs = (0 until pkgsArray.length()).mapNotNull { j -> pkgsArray.optString(j) }
                KioskFolder(id = id, name = name, packageNames = pkgs, isLocked = isLocked)
            }
        }.getOrDefault(emptyList())
    }

    fun saveHomeFolders(folders: List<KioskFolder>) {
        val array = JSONArray()
        for (f in folders) {
            val obj = JSONObject()
            obj.put("id", f.id)
            obj.put("name", f.name)
            obj.put("isLocked", f.isLocked)
            val pkgsArray = JSONArray()
            f.packageNames.distinct().forEach { pkgsArray.put(it) }
            obj.put("packageNames", pkgsArray)
            array.put(obj)
        }
        putRaw(KEY_HOME_FOLDERS, array.toString())
    }

    fun createFolder(name: String, packageNames: List<String>, isLocked: Boolean = false): KioskFolder {
        val id = "folder_" + System.currentTimeMillis()
        val folder = KioskFolder(id, name, packageNames, isLocked)
        val updated = homeFolders() + folder
        saveHomeFolders(updated)
        return folder
    }

    fun updateFolder(folderId: String, name: String, packageNames: List<String>, isLocked: Boolean) {
        val updated = homeFolders().map {
            if (it.id == folderId) KioskFolder(folderId, name, packageNames, isLocked) else it
        }
        saveHomeFolders(updated)
    }

    fun isFolderProtected(folderId: String): Boolean {
        val folder = homeFolders().firstOrNull { it.id == folderId }
        return folder?.isLocked == true
    }

    fun setFolderProtected(folderId: String, locked: Boolean) {
        val updated = homeFolders().map {
            if (it.id == folderId) it.copy(isLocked = locked) else it
        }
        saveHomeFolders(updated)
    }

    fun deleteFolder(folderId: String) {
        val updated = homeFolders().filter { it.id != folderId }
        saveHomeFolders(updated)
        homeItemsOrder = homeItemsOrder.filter { it != "folder:$folderId" }
        setFolderIconOverride(folderId, null)
    }

    var homeItemsOrder: List<String>
        get() {
            val raw = prefs.getString(KEY_HOME_ITEMS_ORDER, null) ?: return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { array.optString(it) }
            }.getOrDefault(emptyList())
        }
        set(value) {
            val array = JSONArray()
            value.forEach { array.put(it) }
            putRaw(KEY_HOME_ITEMS_ORDER, array.toString())
        }

    // --------------------------------------------------- digital detox & admin sections
    var digitalDetoxStartedMs: Long
        get() = prefs.getLong(KEY_DETOX_STARTED_MS, 0L).coerceAtLeast(0L)
        set(value) { prefs.edit().putLong(KEY_DETOX_STARTED_MS, value.coerceAtLeast(0L)).apply() }

    var digitalDetoxUntilMs: Long
        get() = prefs.getLong(KEY_DETOX_UNTIL_MS, 0L).coerceAtLeast(0L)
        set(value) { prefs.edit().putLong(KEY_DETOX_UNTIL_MS, value.coerceAtLeast(0L)).apply() }

    var digitalDetoxDurationMinutes: Int
        get() = DigitalDetoxPolicy.clampMinutes(
            prefs.getInt(KEY_DETOX_DURATION_MINUTES, DigitalDetoxPolicy.DEFAULT_MINUTES)
        )
        set(value) {
            prefs.edit()
                .putInt(KEY_DETOX_DURATION_MINUTES, DigitalDetoxPolicy.clampMinutes(value))
                .apply()
        }

    var digitalDetoxShowOnHome: Boolean
        get() = bool(KEY_DETOX_SHOW_ON_HOME, true)
        set(value) = setBool(KEY_DETOX_SHOW_ON_HOME, value)

    fun isDigitalDetoxActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        DigitalDetoxPolicy.isActive(digitalDetoxUntilMs, nowMs)

    fun digitalDetoxRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        DigitalDetoxPolicy.remainingMs(digitalDetoxUntilMs, nowMs)

    fun startDigitalDetox(
        durationMinutes: Int = digitalDetoxDurationMinutes,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val clamped = DigitalDetoxPolicy.clampMinutes(durationMinutes)
        val until = DigitalDetoxPolicy.computeUntilMs(nowMs, clamped)
        prefs.edit()
            .putInt(KEY_DETOX_DURATION_MINUTES, clamped)
            .putLong(KEY_DETOX_STARTED_MS, nowMs)
            .putLong(KEY_DETOX_UNTIL_MS, until)
            .apply()
        return until
    }

    fun clearDigitalDetox() {
        prefs.edit()
            .putLong(KEY_DETOX_STARTED_MS, 0L)
            .putLong(KEY_DETOX_UNTIL_MS, 0L)
            .apply()
    }

    fun adminSectionOrder(): List<String> {
        val raw = prefs.getString(KEY_ADMIN_SECTION_ORDER, null) ?: return AdminSectionPolicy.DEFAULT_ORDER
        val saved = runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optString(it) }
        }.getOrDefault(emptyList())
        return AdminSectionPolicy.normalizeOrder(saved)
    }

    fun setAdminSectionOrder(order: List<String>) {
        val normalized = AdminSectionPolicy.normalizeOrder(order)
        val array = JSONArray()
        normalized.forEach { array.put(it) }
        putRaw(KEY_ADMIN_SECTION_ORDER, array.toString())
    }

    fun hiddenAdminSections(): Set<String> =
        AdminSectionPolicy.normalizeHidden(
            prefs.getStringSet(KEY_ADMIN_HIDDEN_SECTIONS, emptySet()).orEmpty()
        )

    fun setHiddenAdminSections(hidden: Set<String>) {
        val normalized = AdminSectionPolicy.normalizeHidden(hidden)
        prefs.edit().putStringSet(KEY_ADMIN_HIDDEN_SECTIONS, normalized.toSet()).apply()
    }

    fun getSecure(key: String, default: String = ""): String {
        val raw = prefs.getString(key, null) ?: return default
        return SecurePrefCipher.decrypt(raw)
    }

    fun putSecure(key: String, value: String) {
        val encrypted = SecurePrefCipher.encrypt(value)
        prefs.edit().putString(key, encrypted).apply()
    }

    // --------------------------------------------------- optional cloud sync
    val cloudDeviceId: String
        get() {
            val existing = prefs.getString(KEY_CLOUD_DEVICE_ID, null).orEmpty()
            val validExisting = sanitizeCloudDeviceId(existing)
            if (validExisting != null) return validExisting
            val generated = "android-" + UUID.randomUUID().toString()
                .replace(Regex("[^a-zA-Z0-9_-]"), "")
                .take(24)
            prefs.edit().putString(KEY_CLOUD_DEVICE_ID, generated).apply()
            return generated
        }

    var cloudLastSyncedAtMs: Long
        get() = prefs.getLong(KEY_CLOUD_LAST_SYNCED_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_CLOUD_LAST_SYNCED_MS, value.coerceAtLeast(0L)).apply() }

    var cloudLastPulledAtMs: Long
        get() = prefs.getLong(KEY_CLOUD_LAST_PULLED_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_CLOUD_LAST_PULLED_MS, value.coerceAtLeast(0L)).apply() }

    var cloudAccountEmail: String
        get() = prefs.getString(KEY_CLOUD_ACCOUNT_EMAIL, "") ?: ""
        set(value) { prefs.edit().putString(KEY_CLOUD_ACCOUNT_EMAIL, value.trim().take(254)).apply() }

    var cloudLastError: String
        get() = prefs.getString(KEY_CLOUD_LAST_ERROR, "") ?: ""
        set(value) { prefs.edit().putString(KEY_CLOUD_LAST_ERROR, value.trim().take(240)).apply() }

    fun appTimerPolicy(): AppTimerPolicy.PolicyConfig =
        AppTimerPolicy.policyFromJson(prefs.getString(KEY_APP_TIMER_POLICY_JSON, null))

    fun saveAppTimerPolicy(config: AppTimerPolicy.PolicyConfig) {
        prefs.edit().putString(KEY_APP_TIMER_POLICY_JSON, AppTimerPolicy.policyToJson(config)).apply()
        markLocalPolicyUpdated()
    }

    fun appTimerRuntime(nowMs: Long = System.currentTimeMillis()): AppTimerPolicy.RuntimeState {
        val resetHour = appTimerPolicy().resetHour
        return AppTimerPolicy.runtimeFromJson(prefs.getString(KEY_APP_TIMER_RUNTIME_JSON, null), nowMs, resetHour)
    }

    fun saveAppTimerRuntime(state: AppTimerPolicy.RuntimeState) {
        prefs.edit().putString(KEY_APP_TIMER_RUNTIME_JSON, AppTimerPolicy.runtimeToJson(state)).apply()
    }

    fun timerSuspendedPackages(): Set<String> =
        prefs.getStringSet(KEY_TIMER_SUSPENDED_PACKAGES, emptySet())?.toSet().orEmpty()

    fun setTimerSuspendedPackages(packages: Set<String>) {
        val cleaned = packages.mapNotNull(AppTimerPolicy::sanitizePackageId).toSet()
        prefs.edit().putStringSet(KEY_TIMER_SUSPENDED_PACKAGES, cleaned).apply()
    }

    fun guardSuspendedPackages(): Set<String> =
        prefs.getStringSet(KEY_GUARD_SUSPENDED_PACKAGES, emptySet())?.toSet().orEmpty()

    fun setGuardSuspendedPackages(packages: Set<String>) {
        val cleaned = packages.mapNotNull(AppTimerPolicy::sanitizePackageId).toSet()
        prefs.edit().putStringSet(KEY_GUARD_SUSPENDED_PACKAGES, cleaned).apply()
    }

    var lastTimerTickPackage: String
        get() = prefs.getString(KEY_TIMER_LAST_TICK_PKG, "") ?: ""
        set(value) { prefs.edit().putString(KEY_TIMER_LAST_TICK_PKG, value.trim().take(160)).apply() }

    var lastTimerTickElapsedMs: Long
        get() = prefs.getLong(KEY_TIMER_LAST_TICK_ELAPSED_MS, 0L)
        set(value) { prefs.edit().putLong(KEY_TIMER_LAST_TICK_ELAPSED_MS, value.coerceAtLeast(0L)).apply() }

    fun allowedSchedulePolicy(): com.kiosk.launcher.admin.GuardSuitePolicy.AllowedScheduleConfig =
        com.kiosk.launcher.admin.GuardSuitePolicy.allowedScheduleFromMap(
            com.kiosk.launcher.admin.GuardSuitePolicy.fromJsonMap(prefs.getString(KEY_ALLOWED_SCHEDULE_JSON, null))
        )

    fun saveAllowedSchedulePolicy(config: com.kiosk.launcher.admin.GuardSuitePolicy.AllowedScheduleConfig) {
        val json = com.kiosk.launcher.admin.GuardSuitePolicy.toJson(
            com.kiosk.launcher.admin.GuardSuitePolicy.allowedScheduleToMap(config)
        )
        prefs.edit().putString(KEY_ALLOWED_SCHEDULE_JSON, json).apply()
        markLocalPolicyUpdated()
    }

    fun blockScreenPolicy(): com.kiosk.launcher.admin.GuardSuitePolicy.BlockScreenConfig =
        com.kiosk.launcher.admin.GuardSuitePolicy.blockScreenFromMap(
            com.kiosk.launcher.admin.GuardSuitePolicy.fromJsonMap(prefs.getString(KEY_BLOCK_SCREEN_JSON, null))
        )

    fun saveBlockScreenPolicy(config: com.kiosk.launcher.admin.GuardSuitePolicy.BlockScreenConfig) {
        val json = com.kiosk.launcher.admin.GuardSuitePolicy.toJson(
            com.kiosk.launcher.admin.GuardSuitePolicy.blockScreenToMap(config)
        )
        prefs.edit().putString(KEY_BLOCK_SCREEN_JSON, json).apply()
        markLocalPolicyUpdated()
    }

    fun focusProfilesPolicy(): com.kiosk.launcher.admin.GuardSuitePolicy.FocusProfilesConfig =
        com.kiosk.launcher.admin.GuardSuitePolicy.focusProfilesFromMap(
            com.kiosk.launcher.admin.GuardSuitePolicy.fromJsonMap(prefs.getString(KEY_FOCUS_PROFILES_JSON, null))
        )

    fun saveFocusProfilesPolicy(config: com.kiosk.launcher.admin.GuardSuitePolicy.FocusProfilesConfig) {
        val json = com.kiosk.launcher.admin.GuardSuitePolicy.toJson(
            com.kiosk.launcher.admin.GuardSuitePolicy.focusProfilesToMap(config)
        )
        prefs.edit().putString(KEY_FOCUS_PROFILES_JSON, json).apply()
        markLocalPolicyUpdated()
    }

    fun shieldSuitePolicy(): com.kiosk.launcher.admin.GuardSuitePolicy.ShieldSuiteConfig =
        com.kiosk.launcher.admin.GuardSuitePolicy.shieldSuiteFromMap(
            com.kiosk.launcher.admin.GuardSuitePolicy.fromJsonMap(prefs.getString(KEY_SHIELD_SUITE_JSON, null))
        )

    fun saveShieldSuitePolicy(config: com.kiosk.launcher.admin.GuardSuitePolicy.ShieldSuiteConfig) {
        val json = com.kiosk.launcher.admin.GuardSuitePolicy.toJson(
            com.kiosk.launcher.admin.GuardSuitePolicy.shieldSuiteToMap(config)
        )
        prefs.edit().putString(KEY_SHIELD_SUITE_JSON, json).apply()
        markLocalPolicyUpdated()
    }

    fun guardSuiteRuntime(): com.kiosk.launcher.usage.GuardSuiteEnforcer.RuntimeState =
        com.kiosk.launcher.usage.GuardSuiteEnforcer.runtimeFromJson(prefs.getString(KEY_GUARD_SUITE_RUNTIME_JSON, null))

    fun saveGuardSuiteRuntime(state: com.kiosk.launcher.usage.GuardSuiteEnforcer.RuntimeState) {
        prefs.edit().putString(KEY_GUARD_SUITE_RUNTIME_JSON, com.kiosk.launcher.usage.GuardSuiteEnforcer.runtimeToJson(state)).apply()
    }

    companion object {
        const val DEFAULT_PIN = "1234"
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 50
        const val MAX_FAILED_PIN_ATTEMPTS = 5
        const val PIN_LOCKOUT_MS = 30_000L
        const val PANIC_DURATION_MINUTES = 15

        const val DEFAULT_ADMIN_UNLOCK_MINUTES = 5
        const val MIN_ADMIN_UNLOCK_MINUTES = 1
        const val MAX_ADMIN_UNLOCK_MINUTES = 120
        const val ADMIN_UNLOCK_STEP_MINUTES = 5
        const val UPDATE_INSTALL_TIMEOUT_MS = 10 * 60_000L

        const val MODE_MULTI = "multi"
        const val MODE_SINGLE = "single"
        const val MODE_BROWSER = "browser"

        fun localEpochDay(nowMs: Long = System.currentTimeMillis()): Long {
            val cal = Calendar.getInstance()
            val offsetMs = cal.timeZone.getOffset(nowMs)
            return (nowMs + offsetMs) / 86_400_000L
        }

        fun localDateIso(nowMs: Long = System.currentTimeMillis()): String {
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)
            return String.format(java.util.Locale.US, "%04d-%02d-%02d", year, month, day)
        }

        fun normalizeDailyUsageEntries(entries: List<DailyUsageEntry>): List<DailyUsageEntry> {
            val byDate = linkedMapOf<String, DailyUsageEntry>()
            for (raw in entries) {
                val date = raw.date.trim()
                if (!DAILY_DATE_REGEX.matches(date)) continue
                val secs = raw.screenTimeSeconds.coerceIn(0, MAX_DAILY_SCREEN_TIME_SECONDS)
                val blocks = raw.blockedEvents.coerceIn(0, MAX_DAILY_BLOCK_EVENTS)
                val prev = byDate[date]
                byDate[date] = if (prev == null) {
                    DailyUsageEntry(date, secs, blocks)
                } else {
                    DailyUsageEntry(
                        date = date,
                        screenTimeSeconds = maxOf(prev.screenTimeSeconds, secs),
                        blockedEvents = maxOf(prev.blockedEvents, blocks)
                    )
                }
            }
            return byDate.values.sortedBy { it.date }.takeLast(MAX_DAILY_USAGE_HISTORY_DAYS)
        }

        private const val KEY_HOME_FOLDERS = "home_folders_json"
        private const val KEY_HOME_ITEMS_ORDER = "home_items_order_json"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_FAILED_PIN = "failed_pin_attempts"
        private const val KEY_PIN_LOCKED_UNTIL = "pin_locked_until_ms"
        private const val KEY_APP_PIN_HASH = "app_pin_hash"
        private const val KEY_APP_PIN_SALT = "app_pin_salt"
        private const val KEY_APP_PIN_FAILED = "app_pin_failed_attempts"
        private const val KEY_APP_PIN_LOCKED_UNTIL = "app_pin_locked_until_ms"
        private const val KEY_LEGACY_PROTECTED_PACKAGES = "protected_packages"
        private const val KEY_APP_PASSWORD_PACKAGES = "app_password_packages"
        private const val KEY_CUSTOM_LOCK_SCREEN = "custom_lock_screen_enabled"
        private const val KEY_LOCK_WIDGET_BATTERY = "lock_widget_battery"
        private const val KEY_LOCK_WIDGET_STATS = "lock_widget_stats"
        private const val KEY_LOCK_WIDGET_NOTE = "lock_widget_note"
        private const val KEY_LOCK_SCREEN_NOTE = "lock_screen_note"
        private const val KEY_LOCK_THEME = "lock_screen_theme"
        private const val KEY_LOCK_ACCENT = "lock_screen_accent"
        private const val KEY_LOCK_CLOCK_STYLE = "lock_screen_clock_style"
        private const val KEY_LOCK_CARD_STYLE = "lock_screen_card_style"
        private const val KEY_LOCK_CORNER_STYLE = "lock_screen_corner_style"
        private const val KEY_LOCK_CLOCK_24H = "lock_screen_clock_24h"
        private const val KEY_LOCK_SHOW_SECONDS = "lock_screen_show_seconds"
        private const val KEY_LOCK_SHOW_CUSTOMIZE_BTN = "lock_screen_show_customize_btn"
        private const val KEY_LOCK_UNLOCK_MODE = "lock_screen_unlock_mode"
        private const val KEY_LOCK_PASS_HASH = "lock_screen_pass_hash"
        private const val KEY_LOCK_PASS_SALT = "lock_screen_pass_salt"
        private const val KEY_LOCK_PASS_FAILED = "lock_screen_pass_failed_attempts"
        private const val KEY_LOCK_PASS_LOCKED_UNTIL = "lock_screen_pass_locked_until_ms"
        private const val KEY_LOCK_PASS_LOCKOUT_COUNT = "lock_screen_pass_lockout_count"
        private const val KEY_LOCK_IDLE_TIMEOUT_SECONDS = "lock_screen_idle_timeout_seconds"
        private const val KEY_LOCK_COOLDOWN_SECONDS = "lock_screen_cooldown_seconds"
        private const val KEY_HOME_WALLPAPER_PATH = "home_wallpaper_path"
        private const val KEY_EXT_WIDGET_ID_PREFIX = "lock_ext_widget_id_"
        private const val KEY_EXT_WIDGET_PROVIDER_PREFIX = "lock_ext_widget_provider_"
        private const val KEY_EXT_WIDGET_REQUIRE_UNLOCK_PREFIX = "lock_ext_widget_require_unlock_"
        private const val KEY_LOCK_WIDGET_SLOTS = "lock_screen_widget_slots"
        private const val KEY_LOCK_QUICK_APPS = "lock_screen_quick_apps"
        private const val KEY_LOCK_SCREEN_QUICK_LAUNCH = "lock_screen_quick_launch"
        private const val KEY_LOCK_SCREEN_PENDING = "lock_screen_pending"
        private const val KEY_KIOSK_UI_VISIBLE = "kiosk_ui_visible"
        private const val KEY_LAUNCHER_HEARTBEAT = "launcher_heartbeat_ms"
        private const val KEY_MODE = "kiosk_mode"
        private const val KEY_ALLOW_ALL = "allow_all_apps"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_DOMAINS = "browser_domains"
        private const val KEY_BLOCKED_KEYWORDS = "blocked_keywords"
        private const val KEY_DISALLOW_SAFE_BOOT = "disallow_safe_boot"
        private const val KEY_DISALLOW_FACTORY_RESET = "disallow_factory_reset"
        private const val KEY_DISALLOW_ADD_USER = "disallow_add_user"
        private const val KEY_DISALLOW_APPS_CONTROL = "disallow_apps_control"
        private const val KEY_STATUS_BAR = "lock_status_bar"
        private const val KEY_KEYGUARD = "lock_keyguard"
        private const val KEY_CAMERA = "lock_camera"
        private const val KEY_SCREENSHOTS = "lock_screenshots"
        private const val KEY_USB = "lock_usb"
        private const val KEY_DATE_TIME = "lock_date_time"
        private const val KEY_STAY_AWAKE = "stay_awake"
        private const val KEY_WIFI_LOCKED = "lock_wifi"
        private const val KEY_BLUETOOTH_LOCKED = "lock_bluetooth"
        private const val KEY_ADB_LOCKED = "lock_adb_debugging"
        private const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
        private const val KEY_PRIVATE_DNS_LAST_PRESET = "private_dns_last_preset"
        private const val KEY_PRIVATE_DNS_HOST = "private_dns_host"
        private const val KEY_PRIVATE_DNS_LAST_RESULT = "private_dns_last_result"
        private const val KEY_SCREEN_TIMEOUT_MS = "screen_timeout_ms"
        private const val KEY_GUARD = "guard_enabled"
        private const val KEY_KIOSK_ENABLED = "kiosk_enabled"
        /** Written by 1.3.1 only; read once by [migrateKioskState]. */
        private const val KEY_HOME_LAUNCHER_DECLINED = "home_launcher_declined"
        private const val KEY_UNINSTALL_BLOCKED = "uninstall_blocked_packages"
        private const val KEY_UNINSTALL_RELEASE_SWEPT = "uninstall_release_swept"
        private const val KEY_SCHEDULE_ENABLED = "schedule_enabled"
        private const val KEY_SCHEDULE_WINDOWS = "schedule_windows"
        private const val KEY_WEEKDAY_ALLOWED = "weekday_allowed_packages"
        private const val KEY_WEEKEND_ALLOWED = "weekend_allowed_packages"
        private const val KEY_SCHEDULE_OBSERVED = "schedule_observed_active"
        private const val KEY_SHOW_BROWSER_ON_HOME = "show_browser_on_home"
        private const val KEY_BLOCK_UNSUPPORTED_BROWSERS = "block_unsupported_browsers"
        private const val KEY_BLOCK_ALL_IN_APP_BROWSERS = "block_all_in_app_browsers"
        private const val KEY_IN_APP_BROWSER_WHITELIST = "in_app_browser_whitelist"
        private const val KEY_BLOCK_PASSWORD_CLIPBOARD = "block_password_clipboard"
        private const val KEY_BLOCK_SHORT_FEEDS = "block_short_form_feeds"
        private const val KEY_PANIC_LOCK_UNTIL = "panic_lock_until_ms"
        private const val KEY_PANIC_COUNT = "panic_count"
        private const val KEY_TAMPER_WARNINGS = "tamper_warnings_count"
        private const val KEY_ADMIN_UNLOCKED_UNTIL = "admin_unlocked_until_ms"
        private const val KEY_ADMIN_UNLOCK_MINUTES = "admin_unlock_minutes"
        private const val KEY_INSTALLING_UPDATE = "installing_update"
        private const val KEY_UPDATE_STARTED_AT = "update_started_at_ms"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"
        private const val KEY_SKIPPED_UPDATE_CODE = "skipped_update_code"
        private const val KEY_LAST_APPLIED_VERSION_CODE = "last_applied_version_code"
        private const val KEY_UPDATE_FEED = "update_feed_url"
        private const val KEY_STREAK = "streak"
        private const val KEY_BEST = "best_streak"
        private const val KEY_LAST_CLEAN = "last_clean_day"
        private const val KEY_POLICY_LOG = "policy_log"
        private const val KEY_DETOX_STARTED_MS = "digital_detox_started_ms"
        private const val KEY_DETOX_UNTIL_MS = "digital_detox_until_ms"
        private const val KEY_DETOX_DURATION_MINUTES = "digital_detox_duration_minutes"
        private const val KEY_DETOX_SHOW_ON_HOME = "digital_detox_show_on_home"
        private const val KEY_ADMIN_SECTION_ORDER = "admin_section_order_json"
        private const val KEY_ADMIN_HIDDEN_SECTIONS = "admin_hidden_sections"
        private const val KEY_HOLD_TO_REMOVE_APPS = "hold_to_remove_apps"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_APP_LOCALE = "app_locale"
        private const val KEY_BUTTON_STYLE = "button_style"
        private const val KEY_MINDFUL_PAUSE_SECONDS = "mindful_pause_seconds_json"
        private const val KEY_MINIMALIST_ICONS = "minimalist_icons_enabled"
        private const val KEY_GLOBAL_ICON_STYLE = "global_icon_style"
        private const val KEY_GLOBAL_ICON_SHAPE = "global_icon_shape"
        private const val KEY_GLOBAL_ICON_ACCENT = "global_icon_accent"
        private const val KEY_APP_ICON_OVERRIDES = "app_icon_overrides_json"
        private const val KEY_FOLDER_ICON_OVERRIDES = "folder_icon_overrides_json"
        private const val KEY_UNKNOWN_SOURCES_LOCKED = "lock_unknown_sources_globally"
        private const val KEY_VPN_DNS_ENABLED = "vpn_dns_enabled"
        private const val KEY_ESSENTIAL_UTILITY_EXEMPTIONS = "essential_utility_exemptions"
        private const val KEY_MONOCHROME_LAUNCHER = "monochrome_launcher_enabled"
        private const val KEY_RELEASE_MODE = "release_mode"
        private const val KEY_COOL_OFF_DELAY_MINUTES = "cool_off_delay_minutes"
        private const val KEY_PENDING_PROTECTION_DISABLE = "pending_protection_disable_json"
        private const val KEY_TRUSTED_WIFI_SSIDS = "trusted_wifi_ssids"
        private const val KEY_PARTNER_COSIGN_HASH = "partner_cosign_hash"
        private const val KEY_PARTNER_COSIGN_SALT = "partner_cosign_salt"
        private const val KEY_RELEASE_FRICTION_RESET_VERSION = "release_friction_reset_version"
        private const val KEY_RELEASE_FRICTION_RESET_NOTICE_DISMISSED = "release_friction_reset_notice_dismissed"
        private const val KEY_ANCHOR_WALL_MS = "monotonic_anchor_wall_ms"
        private const val KEY_ANCHOR_ELAPSED_MS = "monotonic_anchor_elapsed_ms"
        private const val KEY_AUDIT_EVENTS = "audit_events_json"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_WORKSPACE_TUTORIAL_COMPLETED_V2 = "workspace_tutorial_completed_v2"
        private const val KEY_PREVIEW_BANNER_DISMISSED = "preview_banner_dismissed"
        private const val KEY_V204_RESET_COMPLETED = "v204_emergency_reset_completed"
        private const val KEY_V205_RESET_COMPLETED = "v205_emergency_reset_completed"
        private const val KEY_V205_PENDING_UNINSTALL = "v205_pending_uninstall_launch"
        private const val KEY_DAILY_USAGE_HISTORY = "daily_usage_history_json"
        private const val KEY_CLOUD_DEVICE_ID = "cloud_device_id"
        private const val KEY_CLOUD_LAST_SYNCED_MS = "cloud_last_synced_ms"
        private const val KEY_CLOUD_LAST_PULLED_MS = "cloud_last_pulled_ms"
        private const val KEY_CLOUD_ACCOUNT_EMAIL = "cloud_account_email"
        private const val KEY_CLOUD_LAST_ERROR = "cloud_last_error"
        private const val KEY_LOCAL_POLICY_UPDATED_MS = "local_policy_updated_ms"
        private const val KEY_MATERIAL_YOU_ENABLED = "material_you_enabled"
        private const val KEY_AMOLED_ENABLED = "amoled_enabled"
        private const val KEY_COLLAPSED_PANEL_KEYS = "collapsed_panel_keys"
        private const val KEY_HOME_LAYOUT_MODE = "home_layout_mode"
        private const val KEY_HOME_ICON_SIZE_DP = "home_icon_size_dp"
        private const val KEY_HOME_GRID_COLUMNS = "home_grid_columns"
        private const val KEY_HOME_GRID_VISIBLE_ROWS = "home_grid_visible_rows"
        private const val KEY_HOME_ROW_DENSITY = "home_row_density"
        private const val KEY_APP_SCALE_FACTOR = "app_scale_factor"
        private const val KEY_HIDDEN_HOME_PACKAGES = "hidden_home_packages"
        private const val KEY_HIDDEN_APPS_REQUIRE_PIN = "hidden_apps_require_pin"
        private const val KEY_ALWAYS_SHOW_HIDDEN_BTN = "always_show_hidden_apps_btn"
        private const val KEY_HOME_SHOW_STREAK = "home_show_recovery_streak"
        private const val KEY_HOME_SHOW_SEARCH = "home_show_app_search"
        private const val KEY_HOME_SHOW_APP_COUNT = "home_show_app_count"
        private const val KEY_HOME_SHOW_REORDER = "home_show_reorder_btn"
        private const val KEY_HOME_SHOW_CLOCK = "home_show_clock"
        private const val KEY_HOME_SHOW_BATTERY = "home_show_battery"
        private const val KEY_HOME_SHOW_RAM = "home_show_ram_cleaner"
        private const val KEY_HOME_SHOW_DATE = "home_show_date"
        private const val KEY_HOME_SHOW_THEME_TOGGLE = "home_show_theme_toggle"
        private const val KEY_HOME_SHOW_LOCALE_TOGGLE = "home_show_locale_toggle"
        private const val KEY_HOME_SHOW_QUICK_CONTROLS = "home_show_quick_controls"
        private const val KEY_HOME_SHOW_FOCUS_BTN = "home_show_focus_btn"
        private const val KEY_HOME_SHOW_ADMIN_BTN = "home_show_admin_btn"
        private const val KEY_HOME_SHOW_PANIC_BTN = "home_show_panic_btn"
        private const val KEY_APP_TIMER_POLICY_JSON = "app_timer_policy_json"
        private const val KEY_APP_TIMER_RUNTIME_JSON = "app_timer_runtime_json"
        private const val KEY_TIMER_SUSPENDED_PACKAGES = "timer_suspended_packages"
        private const val KEY_GUARD_SUSPENDED_PACKAGES = "guard_suspended_packages"
        private const val KEY_TIMER_LAST_TICK_PKG = "app_timer_last_tick_pkg"
        private const val KEY_TIMER_LAST_TICK_ELAPSED_MS = "app_timer_last_tick_elapsed_ms"
        private const val KEY_ALLOWED_SCHEDULE_JSON = "allowed_schedule_policy_json"
        private const val KEY_BLOCK_SCREEN_JSON = "block_screen_policy_json"
        private const val KEY_FOCUS_PROFILES_JSON = "focus_profiles_policy_json"
        private const val KEY_SHIELD_SUITE_JSON = "shield_suite_policy_json"
        private const val KEY_GUARD_SUITE_RUNTIME_JSON = "guard_suite_runtime_json"

        private val NON_POLICY_BOOL_KEYS = setOf(
            KEY_INSTALLING_UPDATE,
            KEY_ONBOARDING_COMPLETED,
            KEY_WORKSPACE_TUTORIAL_COMPLETED_V2,
            KEY_PREVIEW_BANNER_DISMISSED,
            KEY_LOCK_SCREEN_PENDING,
            KEY_KIOSK_UI_VISIBLE,
            KEY_SCHEDULE_OBSERVED,
            KEY_UNINSTALL_RELEASE_SWEPT,
            KEY_RELEASE_FRICTION_RESET_NOTICE_DISMISSED,
            KEY_V204_RESET_COMPLETED,
            KEY_V205_RESET_COMPLETED,
            KEY_V205_PENDING_UNINSTALL,
            KEY_AMOLED_ENABLED
        )

        fun sanitizeCloudDeviceId(raw: String?): String? {
            val cleaned = raw?.trim().orEmpty().replace(Regex("[^a-zA-Z0-9_-]"), "-")
            return if (cleaned.isNotEmpty()) cleaned.take(128) else null
        }

        const val MAX_DAILY_USAGE_HISTORY_DAYS = 14
        const val MAX_DAILY_SCREEN_TIME_SECONDS = 86_400
        const val MAX_DAILY_BLOCK_EVENTS = 100_000
        private val DAILY_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        const val RELEASE_MODE_COOLDOWN = "cooldown"
        const val RELEASE_MODE_IRONCLAD = "ironclad"
        const val RELEASE_MODE_PARTNER_COSIGN = "partner_cosign"
        const val RELEASE_MODE_SCHEDULE_WIFI = "schedule_wifi"
        const val DEFAULT_COOL_OFF_MINUTES = 0

        fun normalizeReleaseMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
            RELEASE_MODE_IRONCLAD -> RELEASE_MODE_IRONCLAD
            RELEASE_MODE_PARTNER_COSIGN -> RELEASE_MODE_PARTNER_COSIGN
            RELEASE_MODE_SCHEDULE_WIFI -> RELEASE_MODE_SCHEDULE_WIFI
            else -> RELEASE_MODE_COOLDOWN
        }

        fun clampCoolOffMinutes(minutes: Int): Int = when {
            minutes <= 0 -> 0
            minutes <= 720 -> 720
            minutes <= 1440 -> 1440
            minutes <= 4320 -> 4320
            minutes <= 10080 -> 10080
            else -> 43200
        }

        private val DEFAULT_DOMAINS = setOf("wikipedia.org", "khanacademy.org")
        private val DEFAULT_BLOCKED_KEYWORDS = setOf("porn", "xxx", "nsfw", "onlyfans", "hentai", "xvideos", "xnxx")
    }
}
