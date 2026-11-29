package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KioskNetworkPolicyTest {

    @Test
    fun normalizeDnsHostValidatesAndCleansHostnames() {
        assertEquals("dns.quad9.net", KioskNetworkPolicy.normalizeDnsHost(" https://DNS.Quad9.Net/dns-query "))
        assertEquals("one.one.one.one", KioskNetworkPolicy.normalizeDnsHost("one.one.one.one"))
        assertNull(KioskNetworkPolicy.normalizeDnsHost("localhost"))
        assertNull(KioskNetworkPolicy.normalizeDnsHost("-bad..host"))
        assertNull(KioskNetworkPolicy.normalizeDnsHost(""))
    }

    @Test
    fun resolvedDnsHostHandlesPresetsAndAuto() {
        assertNull(KioskNetworkPolicy.resolvedDnsHost(KioskNetworkPolicy.DNS_MODE_AUTO, "one.one.one.one"))
        assertEquals(
            KioskNetworkPolicy.CLOUDFLARE_FAMILY_HOST,
            KioskNetworkPolicy.resolvedDnsHost(KioskNetworkPolicy.DNS_MODE_CLOUDFLARE, "")
        )
        assertEquals(
            "security.cloudflare-dns.com",
            KioskNetworkPolicy.resolvedDnsHost(KioskNetworkPolicy.DNS_MODE_CUSTOM, "security.cloudflare-dns.com")
        )
        assertNull(KioskNetworkPolicy.resolvedDnsHost(KioskNetworkPolicy.DNS_MODE_CUSTOM, "invalid host"))
    }

    @Test
    fun clampScreenTimeoutSnapsToSupportedPresets() {
        assertEquals(30_000L, KioskNetworkPolicy.clampScreenTimeoutMs(15_000L))
        assertEquals(120_000L, KioskNetworkPolicy.clampScreenTimeoutMs(115_000L))
        assertEquals(600_000L, KioskNetworkPolicy.clampScreenTimeoutMs(900_000L))
    }
}
