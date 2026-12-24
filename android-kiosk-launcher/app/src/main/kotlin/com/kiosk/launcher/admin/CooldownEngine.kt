package com.kiosk.launcher.admin

import android.os.SystemClock
import com.kiosk.launcher.data.KioskPreferences
import org.json.JSONObject
import java.util.UUID

/**
 * Enforces release friction modes before loosening protections or removing Device Owner:
 * - cooldown (default 24h / 1440m) using both wall-clock and monotonic elapsed time
 * - ironclad (blocks loosening while Device Owner or Kiosk is active)
 * - partner_cosign (requires verifying the Accountability Partner's single-use code)
 * - schedule_wifi (only allows loosening outside kiosk hours or on trusted Wi-Fi SSIDs)
 */
object CooldownEngine {

    const val ACTION_DISABLE_DEVICE_OWNER = "disable_device_owner"
    const val ACTION_WEAKEN_SHIELD = "weaken_shield"
    const val ACTION_DISABLE_DNS = "disable_dns"

    data class PendingDisable(
        val id: String,
        val actionType: String,
        val label: String,
        val requestedAtMs: Long,
        val requestedElapsedMs: Long,
        val readyAtMs: Long,
        val readyElapsedMs: Long,
        val mode: String
    ) {
        fun toJson(): String = JSONObject()
            .put("id", id)
            .put("actionType", actionType)
            .put("label", label)
            .put("requestedAtMs", requestedAtMs)
            .put("requestedElapsedMs", requestedElapsedMs)
            .put("readyAtMs", readyAtMs)
            .put("readyElapsedMs", readyElapsedMs)
            .put("mode", mode)
            .toString()

        companion object {
            fun fromJson(raw: String?): PendingDisable? {
                if (raw.isNullOrBlank()) return null
                return runCatching {
                    val obj = JSONObject(raw)
                    val id = obj.optString("id", "").ifBlank { return@runCatching null }
                    val actionType = obj.optString("actionType", ACTION_DISABLE_DEVICE_OWNER)
                    val label = obj.optString("label", "Protection unlock")
                    val reqWall = obj.optLong("requestedAtMs", 0L).coerceAtLeast(0L)
                    val reqElapsed = obj.optLong("requestedElapsedMs", 0L).coerceAtLeast(0L)
                    val readyWall = obj.optLong("readyAtMs", 0L).coerceAtLeast(0L)
                    val readyElapsed = obj.optLong("readyElapsedMs", 0L).coerceAtLeast(0L)
                    val mode = KioskPreferences.normalizeReleaseMode(obj.optString("mode"))
                    PendingDisable(
                        id = id,
                        actionType = actionType,
                        label = label,
                        requestedAtMs = reqWall,
                        requestedElapsedMs = reqElapsed,
                        readyAtMs = readyWall,
                        readyElapsedMs = readyElapsed,
                        mode = mode
                    )
                }.getOrNull()
            }
        }
    }

    sealed class GateOutcome {
        data class Allowed(val reason: String) : GateOutcome()
        data class PendingCooldown(val pending: PendingDisable, val remainingMs: Long) : GateOutcome()
        data class BlockedIronclad(val reason: String) : GateOutcome()
        data class RequiresPartnerCoSign(val reason: String) : GateOutcome()
        data class BlockedOutsideScheduleOrWifi(val reason: String) : GateOutcome()
    }

    fun remainingCooldownMs(
        pending: PendingDisable,
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Long {
        val wallRemaining = (pending.readyAtMs - nowWallMs).coerceAtLeast(0L)
        val elapsedRemaining = if (
            pending.requestedElapsedMs > 0L &&
            pending.readyElapsedMs > pending.requestedElapsedMs &&
            nowElapsedMs >= pending.requestedElapsedMs
        ) {
            (pending.readyElapsedMs - nowElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        return maxOf(wallRemaining, elapsedRemaining)
    }

    fun currentPending(prefs: KioskPreferences): PendingDisable? =
        PendingDisable.fromJson(prefs.pendingProtectionDisableJson)

    fun cancelPending(prefs: KioskPreferences) {
        val existing = currentPending(prefs) ?: return
        prefs.pendingProtectionDisableJson = null
        prefs.appendAuditEvent(
            type = "cooldown_cancelled",
            detail = "Cancelled unlock cooldown (${existing.label}) and kept protection active"
        )
        prefs.logPolicy("Cancelled pending unlock — staying protected")
    }

    fun evaluateOrStartRelease(
        prefs: KioskPreferences,
        actionType: String,
        label: String,
        partnerCode: String? = null,
        currentWifiSsid: String? = null,
        isDeviceOwner: Boolean = true,
        nowWallMs: Long = System.currentTimeMillis(),
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): GateOutcome {
        if (!isDeviceOwner || prefs.kioskEnabled != true) {
            return GateOutcome.Allowed("Kiosk Mode is off")
        }

        return when (prefs.releaseMode) {
            KioskPreferences.RELEASE_MODE_IRONCLAD -> {
                prefs.appendAuditEvent("release_blocked", "Ironclad mode blocked: $label")
                GateOutcome.BlockedIronclad(
                    "Ironclad mode blocks disabling core shields or Device Owner while kiosk protection is active."
                )
            }

            KioskPreferences.RELEASE_MODE_PARTNER_COSIGN -> {
                if (!prefs.hasPartnerCoSignCode()) {
                    // Never soft-lock the user when no partner code has been configured.
                    prefs.releaseMode = KioskPreferences.RELEASE_MODE_COOLDOWN
                    prefs.appendAuditEvent("partner_cosign_recovered", "Reset unconfigured Partner Co-Sign to Cooldown: $label")
                    GateOutcome.Allowed("No partner co-sign code configured")
                } else {
                    val trimmed = CredentialInputPolicy.normalizeOnSubmit(partnerCode)
                    if (trimmed.isNotEmpty() && (prefs.checkPartnerCoSignCode(partnerCode.orEmpty()) || prefs.checkPartnerCoSignCode(trimmed))) {
                        prefs.clearPartnerCoSignCode()
                        prefs.pendingProtectionDisableJson = null
                        prefs.appendAuditEvent("partner_cosign_ok", "Partner co-sign approved: $label")
                        GateOutcome.Allowed("Partner co-sign verified")
                    } else {
                        prefs.appendAuditEvent("partner_cosign_denied", "Missing or invalid partner code for: $label")
                        GateOutcome.RequiresPartnerCoSign(
                            "Enter your accountability partner's single-use co-sign code to proceed."
                        )
                    }
                }
            }

            KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI -> {
                val outsideKioskHours = prefs.scheduleEnabled && !prefs.isWithinKioskHours(nowWallMs)
                val cleanSsid = currentWifiSsid?.trim()?.trim('"').orEmpty()
                val trustedSsids = prefs.trustedWifiSsids()
                val onTrustedWifi = cleanSsid.isNotEmpty() &&
                    trustedSsids.any { it.equals(cleanSsid, ignoreCase = true) }

                if (outsideKioskHours || onTrustedWifi) {
                    prefs.pendingProtectionDisableJson = null
                    prefs.appendAuditEvent("schedule_wifi_ok", "Allowed via schedule/trusted Wi-Fi: $label")
                    GateOutcome.Allowed("Allowed outside kiosk hours or on trusted Wi-Fi")
                } else {
                    prefs.appendAuditEvent("schedule_wifi_blocked", "Blocked outside schedule/trusted Wi-Fi: $label")
                    GateOutcome.BlockedOutsideScheduleOrWifi(
                        "Changes are only permitted outside scheduled kiosk hours or on a trusted Wi-Fi network."
                    )
                }
            }

            else -> {
                val delayMinutes = prefs.coolOffDelayMinutes
                if (delayMinutes <= 0) {
                    prefs.pendingProtectionDisableJson = null
                    return GateOutcome.Allowed("Instant cooldown selected")
                }

                val existing = currentPending(prefs)
                if (existing != null && existing.actionType == actionType) {
                    val remaining = remainingCooldownMs(existing, nowWallMs, nowElapsedMs)
                    if (remaining <= 0L) {
                        prefs.pendingProtectionDisableJson = null
                        prefs.appendAuditEvent("cooldown_completed", "Cooldown elapsed: $label")
                        return GateOutcome.Allowed("Cooldown completed")
                    }
                    return GateOutcome.PendingCooldown(existing, remaining)
                }

                val durationMs = delayMinutes * 60_000L
                val created = PendingDisable(
                    id = "cd-" + UUID.randomUUID().toString().take(8),
                    actionType = actionType,
                    label = label.take(120),
                    requestedAtMs = nowWallMs,
                    requestedElapsedMs = nowElapsedMs,
                    readyAtMs = nowWallMs + durationMs,
                    readyElapsedMs = nowElapsedMs + durationMs,
                    mode = KioskPreferences.RELEASE_MODE_COOLDOWN
                )
                prefs.pendingProtectionDisableJson = created.toJson()
                prefs.appendAuditEvent(
                    type = "cooldown_requested",
                    detail = "Started ${delayMinutes}m cooldown for: $label"
                )
                prefs.logPolicy("Cooldown started (${formatRemaining(durationMs)}): $label")
                GateOutcome.PendingCooldown(created, durationMs)
            }
        }
    }

    fun formatRemaining(ms: Long): String {
        val totalSeconds = ((ms.coerceAtLeast(0L) + 999L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours >= 24L -> "${hours / 24L}d ${hours % 24L}h"
            hours > 0L -> "${hours}h ${minutes}m"
            minutes > 0L -> "${minutes}m ${seconds}s"
            else -> "${seconds}s"
        }
    }
}
