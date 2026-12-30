package com.kiosk.launcher.service

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.data.KioskPreferences
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight local loopback DNS VPN shield bound via DevicePolicyManager.setAlwaysOnVpnPackage.
 * Routes only DNS server 10.8.0.1/32 through the tunnel so normal HTTPS traffic pays zero VPN
 * latency penalty while enforcing keyword, adult-domain, and DoH-bypass DNS blocking locally.
 */
class KioskDnsVpnService : VpnService() {

    private var tunInterface: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var lastAuditMs = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = KioskPreferences(this)
        if (!prefs.vpnDnsEnabled || prefs.isAdminTemporarilyUnlocked() || !prefs.isKioskActiveNow()) {
            stopVpnLoop()
            stopSelf()
            return START_NOT_STICKY
        }
        startVpnLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        stopVpnLoop()
        super.onDestroy()
    }

    override fun onRevoke() {
        stopVpnLoop()
        super.onRevoke()
    }

    private fun startVpnLoop() {
        if (running.getAndSet(true)) return
        val builder = Builder()
            .setSession("Ironclax DNS Shield")
            .addAddress(LOCAL_VPN_ADDRESS, 32)
            .addDnsServer(LOCAL_DNS_SERVER)
            .addRoute(LOCAL_DNS_SERVER, 32)
            .setMtu(1500)

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
            running.set(false)
            return
        }
        tunInterface = pfd

        workerThread = Thread({
            runCatching { pumpDnsPackets(pfd) }
        }, "ironclax-dns-vpn").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopVpnLoop() {
        running.set(false)
        runCatching { tunInterface?.close() }
        tunInterface = null
        workerThread?.interrupt()
        workerThread = null
    }

    private fun pumpDnsPackets(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(2048)
        val prefs = KioskPreferences(this)

        while (running.get()) {
            val length = input.read(buffer)
            if (length <= 0) {
                Thread.sleep(20)
                continue
            }
            val packet = buffer.copyOf(length)
            val parsed = parseIpv4UdpPacket(packet) ?: continue
            if (parsed.dstPort != DNS_PORT) continue

            val qname = extractDnsQuestionDomain(parsed.udpPayload)
            val upstreamIp = upstreamDnsIpFor(prefs)

            val shieldPolicy = prefs.shieldSuitePolicy()
            val blockedByShield = qname != null &&
                com.kiosk.launcher.admin.GuardSuitePolicy.isDomainBlockedByShield(shieldPolicy, qname)
            val allowOverride = qname != null &&
                shieldPolicy.customAllowedUrls.any {
                    com.kiosk.launcher.admin.GuardSuitePolicy.wildcardMatches(it, qname)
                }

            val responsePayload: ByteArray = if (
                qname != null && !allowOverride && (
                    blockedByShield ||
                        isDomainBlocked(
                            domain = qname,
                            blockedKeywords = prefs.blockedKeywords(),
                            allowedDomains = prefs.domains()
                        )
                    )
            ) {
                val now = System.currentTimeMillis()
                if (now - lastAuditMs > 5_000L) {
                    lastAuditMs = now
                    prefs.appendAuditEvent("dns_blocked", "DNS VPN blocked: $qname")
                    prefs.recordBlockedEvent(now)
                }
                buildNxDomainDnsResponse(parsed.udpPayload) ?: continue
            } else {
                forwardUdpDnsQuery(parsed.udpPayload, upstreamIp) ?: continue
            }

            val ipResponse = buildIpv4UdpResponsePacket(
                srcIp = parsed.dstIp,
                dstIp = parsed.srcIp,
                srcPort = parsed.dstPort,
                dstPort = parsed.srcPort,
                udpPayload = responsePayload
            )
            synchronized(output) {
                output.write(ipResponse)
            }
        }
    }

    private fun upstreamDnsIpFor(prefs: KioskPreferences): String {
        val shield = prefs.shieldSuitePolicy()
        if (shield.safeSearchEnabled || shield.youtubeRestrictedMode) {
            return "185.228.168.168"
        }
        val mode = KioskNetworkPolicy.normalizeDnsMode(prefs.privateDnsMode)
        return when (mode) {
            KioskNetworkPolicy.DNS_MODE_CLOUDFLARE -> "1.1.1.3"
            else -> "185.228.168.168"
        }
    }

    private fun forwardUdpDnsQuery(query: ByteArray, upstreamIp: String): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 1500
            val address = InetAddress.getByName(upstreamIp)
            socket.send(DatagramPacket(query, query.size, address, DNS_PORT))
            val rx = ByteArray(1500)
            val rxPacket = DatagramPacket(rx, rx.size)
            socket.receive(rxPacket)
            rx.copyOf(rxPacket.length)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    companion object {
        private const val LOCAL_VPN_ADDRESS = "10.8.0.2"
        private const val LOCAL_DNS_SERVER = "10.8.0.1"
        private const val DNS_PORT = 53

        private val BUILTIN_BLOCKED_DOMAINS = setOf(
            "pornhub.com",
            "xvideos.com",
            "xnxx.com",
            "xhamster.com",
            "redtube.com",
            "youporn.com",
            "onlyfans.com",
            "chaturbate.com",
            "rule34.xxx",
            "nhentai.net",
            // Known public DoH endpoints that browsers use to bypass local DNS filters
            "dns.google",
            "mozilla.cloudflare-dns.com",
            "doh.opendns.com",
            "dns.quad9.net"
        )

        data class ParsedUdpPacket(
            val srcIp: ByteArray,
            val dstIp: ByteArray,
            val srcPort: Int,
            val dstPort: Int,
            val udpPayload: ByteArray
        )

        fun isDomainBlocked(
            domain: String,
            blockedKeywords: Set<String>,
            allowedDomains: Set<String> = emptySet()
        ): Boolean {
            val host = domain.trim().lowercase().trimEnd('.')
            if (host.isEmpty()) return false
            if (BUILTIN_BLOCKED_DOMAINS.any { host == it || host.endsWith(".$it") }) {
                return true
            }
            val cleanKeywords = blockedKeywords.map { it.trim().lowercase() }.filter { it.length >= 2 }
            if (cleanKeywords.any { kw -> host.contains(kw) }) {
                return true
            }
            // Explicit allowlist does not force block unless keywords match; keep non-explicit domains open unless keyword/adult hit.
            return false
        }

        fun extractDnsQuestionDomain(dnsPayload: ByteArray): String? {
            if (dnsPayload.size < 13) return null
            var pos = 12
            val labels = mutableListOf<String>()
            while (pos < dnsPayload.size) {
                val len = dnsPayload[pos].toInt() and 0xff
                if (len == 0) break
                if (len > 63 || pos + 1 + len > dnsPayload.size) return null
                labels.add(String(dnsPayload, pos + 1, len, Charsets.US_ASCII))
                pos += 1 + len
            }
            return if (labels.isEmpty()) null else labels.joinToString(".")
        }

        fun buildNxDomainDnsResponse(query: ByteArray): ByteArray? {
            if (query.size < 12) return null
            val resp = query.copyOf()
            // Flags: QR=1, RD copied, RA=1, RCODE=3 (NXDOMAIN)
            resp[2] = ((query[2].toInt() and 0x01) or 0x81).toByte()
            resp[3] = 0x83.toByte()
            // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
            resp[6] = 0
            resp[7] = 0
            resp[8] = 0
            resp[9] = 0
            resp[10] = 0
            resp[11] = 0
            return resp
        }

        fun parseIpv4UdpPacket(packet: ByteArray): ParsedUdpPacket? {
            if (packet.size < 28) return null
            val version = (packet[0].toInt() ushr 4) and 0x0f
            if (version != 4) return null
            val ihl = (packet[0].toInt() and 0x0f) * 4
            if (ihl < 20 || packet.size < ihl + 8) return null
            val protocol = packet[9].toInt() and 0xff
            if (protocol != 17) return null // UDP only
            val srcIp = packet.copyOfRange(12, 16)
            val dstIp = packet.copyOfRange(16, 20)
            val srcPort = ((packet[ihl].toInt() and 0xff) shl 8) or (packet[ihl + 1].toInt() and 0xff)
            val dstPort = ((packet[ihl + 2].toInt() and 0xff) shl 8) or (packet[ihl + 3].toInt() and 0xff)
            val payload = packet.copyOfRange(ihl + 8, packet.size)
            return ParsedUdpPacket(srcIp, dstIp, srcPort, dstPort, payload)
        }

        fun buildIpv4UdpResponsePacket(
            srcIp: ByteArray,
            dstIp: ByteArray,
            srcPort: Int,
            dstPort: Int,
            udpPayload: ByteArray
        ): ByteArray {
            val totalLen = 20 + 8 + udpPayload.size
            val buf = ByteBuffer.allocate(totalLen)
            buf.put(0x45.toByte()) // Version 4, IHL 5
            buf.put(0x00.toByte())
            buf.putShort(totalLen.toShort())
            buf.putShort(0) // ID
            buf.putShort(0x4000.toShort()) // Don't fragment
            buf.put(64.toByte()) // TTL
            buf.put(17.toByte()) // UDP
            buf.putShort(0) // IP checksum placeholder
            buf.put(srcIp)
            buf.put(dstIp)

            // UDP header
            buf.putShort(srcPort.toShort())
            buf.putShort(dstPort.toShort())
            buf.putShort((8 + udpPayload.size).toShort())
            buf.putShort(0) // UDP checksum 0 (optional in IPv4)
            buf.put(udpPayload)

            val raw = buf.array()
            val csum = ipv4Checksum(raw, 0, 20)
            raw[10] = ((csum ushr 8) and 0xff).toByte()
            raw[11] = (csum and 0xff).toByte()
            return raw
        }

        private fun ipv4Checksum(buf: ByteArray, offset: Int, length: Int): Int {
            var sum = 0
            var i = offset
            while (i < offset + length) {
                val word = ((buf[i].toInt() and 0xff) shl 8) or (buf[i + 1].toInt() and 0xff)
                sum += word
                while ((sum ushr 16) != 0) {
                    sum = (sum and 0xffff) + (sum ushr 16)
                }
                i += 2
            }
            return sum.inv() and 0xffff
        }
    }
}
