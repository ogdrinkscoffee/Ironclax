package com.kiosk.launcher.service

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class KioskDnsVpnPacketTest {

    private fun buildDnsQueryPayload(domain: String, txId: Int = 0x1234): ByteArray {
        val labels = domain.split('.').filter { it.isNotEmpty() }
        val qnameLen = labels.sumOf { 1 + it.length } + 1
        val buf = ByteBuffer.allocate(12 + qnameLen + 4)
        buf.putShort(txId.toShort())
        buf.putShort(0x0100.toShort()) // Standard query, RD=1
        buf.putShort(1) // QDCOUNT=1
        buf.putShort(0) // ANCOUNT=0
        buf.putShort(0) // NSCOUNT=0
        buf.putShort(0) // ARCOUNT=0
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            buf.put(bytes.size.toByte())
            buf.put(bytes)
        }
        buf.put(0.toByte())
        buf.putShort(1) // QTYPE A
        buf.putShort(1) // QCLASS IN
        return buf.array()
    }

    @Test
    fun blocksAdultDomainsSubdomainsDohEndpointsAndCustomKeywords() {
        val keywords = setOf("reddit", "x") // "x" ignored (< 2 chars)

        assertTrue(KioskDnsVpnService.isDomainBlocked("pornhub.com", keywords))
        assertTrue(KioskDnsVpnService.isDomainBlocked("m.PornHub.com.", keywords))
        assertTrue(KioskDnsVpnService.isDomainBlocked("dns.google", keywords))
        assertTrue(KioskDnsVpnService.isDomainBlocked("mozilla.cloudflare-dns.com", keywords))
        assertTrue(KioskDnsVpnService.isDomainBlocked("old.reddit.com", keywords))

        assertFalse(KioskDnsVpnService.isDomainBlocked("example.com", keywords))
        assertFalse(KioskDnsVpnService.isDomainBlocked("wikipedia.org", keywords))
    }

    @Test
    fun parsesIpv4UdpDnsQueryBuildsNxDomainAndRoundTripsResponsePacket() {
        val srcIp = byteArrayOf(10, 8, 0, 2)
        val dstIp = byteArrayOf(10, 8, 0, 1)
        val srcPort = 54321
        val dstPort = 53
        val query = buildDnsQueryPayload("pornhub.com", txId = 0x42AF)

        val requestPacket = KioskDnsVpnService.buildIpv4UdpResponsePacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            udpPayload = query
        )

        val parsed = KioskDnsVpnService.parseIpv4UdpPacket(requestPacket)
        assertNotNull(parsed)
        assertArrayEquals(srcIp, parsed!!.srcIp)
        assertArrayEquals(dstIp, parsed.dstIp)
        assertEquals(srcPort, parsed.srcPort)
        assertEquals(dstPort, parsed.dstPort)
        assertEquals("pornhub.com", KioskDnsVpnService.extractDnsQuestionDomain(parsed.udpPayload))

        val nxDomain = KioskDnsVpnService.buildNxDomainDnsResponse(parsed.udpPayload)
        assertNotNull(nxDomain)
        assertEquals(0x42.toByte(), nxDomain!![0])
        assertEquals(0xAF.toByte(), nxDomain[1])
        assertTrue((nxDomain[2].toInt() and 0x80) != 0) // QR=1
        assertEquals(3, nxDomain[3].toInt() and 0x0f) // RCODE=3 (NXDOMAIN)
        assertEquals(0, nxDomain[6].toInt() or nxDomain[7].toInt()) // ANCOUNT=0

        val responsePacket = KioskDnsVpnService.buildIpv4UdpResponsePacket(
            srcIp = parsed.dstIp,
            dstIp = parsed.srcIp,
            srcPort = parsed.dstPort,
            dstPort = parsed.srcPort,
            udpPayload = nxDomain
        )
        val parsedResp = KioskDnsVpnService.parseIpv4UdpPacket(responsePacket)
        assertNotNull(parsedResp)
        assertEquals(dstPort, parsedResp!!.srcPort)
        assertEquals(srcPort, parsedResp.dstPort)
        assertEquals("pornhub.com", KioskDnsVpnService.extractDnsQuestionDomain(parsedResp.udpPayload))
    }
}
