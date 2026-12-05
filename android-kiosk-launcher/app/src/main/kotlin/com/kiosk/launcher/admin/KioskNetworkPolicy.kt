package com.kiosk.launcher.admin

/**
 * Pure policy helpers for Private DNS enforcement and display screen-off timeout clamping.
 */
object KioskNetworkPolicy {

    const val DNS_MODE_AUTO = "auto"
    const val DNS_MODE_CLEANBROWSING = "cleanbrowsing"
    const val DNS_MODE_CLOUDFLARE = "cloudflare"
    const val DNS_MODE_CUSTOM = "host"
    const val DEFAULT_DNS_MODE = DNS_MODE_CLEANBROWSING
    const val CLEANBROWSING_FAMILY_HOST = "family-filter-dns.cleanbrowsing.org"
    const val CLOUDFLARE_FAMILY_HOST = "family.cloudflare-dns.com"

    val TIMEOUT_PRESETS_MS: List<Long> = listOf(
        30_000L,
        60_000L,
        120_000L,
        300_000L,
        600_000L
    )

    fun normalizeDnsMode(mode: String?): String = when (mode?.trim()?.lowercase()) {
        DNS_MODE_AUTO -> DNS_MODE_AUTO
        DNS_MODE_CLEANBROWSING -> DNS_MODE_CLEANBROWSING
        DNS_MODE_CLOUDFLARE -> DNS_MODE_CLOUDFLARE
        DNS_MODE_CUSTOM -> DNS_MODE_CUSTOM
        else -> DEFAULT_DNS_MODE
    }

    /** Normalizes the active (non-auto) DNS provider so toggling off/on restores the admin's choice. */
    fun normalizeActivePresetMode(mode: String?): String = when (mode?.trim()?.lowercase()) {
        DNS_MODE_CLOUDFLARE -> DNS_MODE_CLOUDFLARE
        DNS_MODE_CUSTOM -> DNS_MODE_CUSTOM
        else -> DNS_MODE_CLEANBROWSING
    }

    /**
     * Validates a Private DNS DoT hostname (no scheme, path, port, or spaces).
     * Returns cleaned lowercase hostname or null if invalid.
     */
    fun normalizeDnsHost(raw: String?): String? {
        val candidate = raw?.trim()?.lowercase()?.removePrefix("https://")?.removePrefix("http://")
            ?.substringBefore('/')?.substringBefore(':').orEmpty()
        if (candidate.isBlank() || candidate.length > 253 || '.' !in candidate) return null
        val labels = candidate.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 || it.startsWith('-') || it.endsWith('-') }) {
            return null
        }
        val validChars = Regex("^[a-z0-9-]+$")
        if (labels.any { !validChars.matches(it) }) return null
        return candidate
    }

    fun resolvedDnsHost(mode: String?, customHost: String?): String? = when (normalizeDnsMode(mode)) {
        DNS_MODE_CLEANBROWSING -> CLEANBROWSING_FAMILY_HOST
        DNS_MODE_CLOUDFLARE -> CLOUDFLARE_FAMILY_HOST
        DNS_MODE_CUSTOM -> normalizeDnsHost(customHost)
        else -> null
    }

    fun clampScreenTimeoutMs(timeoutMs: Long): Long =
        TIMEOUT_PRESETS_MS.minByOrNull { kotlin.math.abs(it - timeoutMs) } ?: 60_000L
}
