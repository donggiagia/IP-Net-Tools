package com.donggiagia.nettools.net

import android.content.Context
import android.net.wifi.WifiManager
import com.donggiagia.nettools.core.DnsMessage
import com.donggiagia.nettools.core.DnsType
import com.donggiagia.nettools.core.NetBios
import com.donggiagia.nettools.core.Upnp
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/** Hỏi cả mạng một lần để các thiết bị tự báo tên: mDNS (Apple, máy in, TV, Linux), SSDP/UPnP (TV, router, camera), NetBIOS (Windows). */
object Discovery {
    data class MdnsInfo(var name: String? = null, val services: MutableSet<String> = mutableSetOf())

    /** Khóa multicast: Android mặc định bỏ gói multicast để tiết kiệm pin. */
    fun <T> withMulticast(ctx: Context, block: () -> T): T {
        val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
        val lock = wifi?.createMulticastLock("nettools")?.apply { setReferenceCounted(false); acquire() }
        try { return block() } finally { lock?.release() }
    }

    private fun collect(sock: DatagramSocket, ms: Long, onPacket: (InetAddress, ByteArray) -> Unit) {
        val end = System.currentTimeMillis() + ms
        val buf = ByteArray(9000)
        while (true) {
            val left = end - System.currentTimeMillis(); if (left <= 0) break
            sock.soTimeout = left.toInt().coerceAtLeast(1)
            val pk = DatagramPacket(buf, buf.size)
            try { sock.receive(pk) } catch (e: SocketTimeoutException) { break } catch (e: Exception) { break }
            runCatching { onPacket(pk.address, pk.data.copyOf(pk.length)) }
        }
    }

    val SERVICE_TYPES = listOf(
        "_services._dns-sd._udp.local", "_ipp._tcp.local", "_printer._tcp.local", "_pdl-datastream._tcp.local", "_googlecast._tcp.local",
        "_airplay._tcp.local", "_raop._tcp.local", "_companion-link._tcp.local", "_apple-mobdev2._tcp.local", "_rtsp._tcp.local",
        "_onvif._tcp.local", "_smb._tcp.local", "_workstation._tcp.local", "_hap._tcp.local", "_spotify-connect._tcp.local",
        "_androidtvremote2._tcp.local", "_amzn-wplay._tcp.local", "_sonos._tcp.local", "_device-info._tcp.local", "_ssh._tcp.local",
    )

    /**
     * Gửi câu hỏi mDNS từ một cổng thường (không phải 5353), thiết bị sẽ trả lời thẳng về điện thoại.
     * Hỏi thêm tên ngược cho từng IP đã thấy (nhiều máy Apple, Linux trả lời tên .local).
     */
    fun mdns(ips: Collection<String>, waitMs: Long = 2500): Map<String, MdnsInfo> {
        val out = HashMap<String, MdnsInfo>()
        val group = InetAddress.getByName("224.0.0.251")
        DatagramSocket().use { sock ->
            fun send(name: String, type: Int) { val q = DnsMessage.query(name, type, id = 0, recursion = false, unicastResponse = true); sock.send(DatagramPacket(q, q.size, group, 5353)) }
            SERVICE_TYPES.forEach { runCatching { send(it, DnsType.PTR) } }
            ips.forEach { runCatching { send(DnsMessage.reverseName(it), DnsType.PTR) } }
            val extra = mutableSetOf<String>()
            collect(sock, waitMs) { from, data ->
                val ip = from.hostAddress ?: return@collect
                val info = out.getOrPut(ip) { MdnsInfo() }
                for (r in DnsMessage.parse(data).answers) {
                    when {
                        r.type == DnsType.PTR && r.name == "_services._dns-sd._udp.local" -> if (extra.add(r.value)) runCatching { send(r.value, DnsType.PTR) }
                        r.type == DnsType.PTR && r.name.endsWith(".in-addr.arpa") -> info.name = info.name ?: r.value
                        r.type == DnsType.PTR && r.name.startsWith("_") -> info.services.add(r.name)
                        r.type == DnsType.SRV -> info.name = info.name ?: r.value.substringBefore(':')
                        r.type == DnsType.A && r.value == ip -> info.name = info.name ?: r.name
                    }
                }
            }
        }
        return out
    }

    /** SSDP: hỏi "ai là thiết bị UPnP", rồi đọc file mô tả để lấy tên, hãng, model. */
    fun ssdp(waitMs: Long = 2500): Map<String, Upnp.Info> {
        val locations = HashMap<String, String>()
        DatagramSocket().use { sock ->
            val msg = Upnp.MSEARCH.toByteArray()
            val group = InetAddress.getByName("239.255.255.250")
            repeat(2) { runCatching { sock.send(DatagramPacket(msg, msg.size, group, 1900)) } }
            collect(sock, waitMs) { from, data ->
                val ip = from.hostAddress ?: return@collect
                val loc = Upnp.headers(String(data))["LOCATION"] ?: return@collect
                // Chỉ đọc file mô tả nằm đúng trên máy vừa trả lời.
                if (runCatching { URL(loc).host }.getOrNull() == ip) locations.putIfAbsent(ip, loc)
            }
        }
        return locations.mapNotNull { (ip, loc) -> runCatching { ip to Upnp.parseDescription(httpGet(loc, 64 * 1024).body) }.getOrNull() }.toMap()
    }

    /** NetBIOS: gửi một câu hỏi tới mỗi IP, máy Windows trả lời tên máy và MAC thật. */
    fun netbios(ips: Collection<String>, waitMs: Long = 1500): Map<String, NetBios.Result> {
        val out = HashMap<String, NetBios.Result>()
        DatagramSocket().use { sock ->
            val q = NetBios.query()
            ips.forEach { ip -> runCatching { sock.send(DatagramPacket(q, q.size, InetAddress.getByName(ip), 137)) } }
            collect(sock, waitMs) { from, data -> NetBios.parse(data)?.let { out[from.hostAddress!!] = it } }
        }
        return out
    }

    data class HttpResult(val code: Int, val body: String, val server: String?, val title: String?)

    fun httpGet(url: String, maxBytes: Int = 16 * 1024, timeoutMs: Int = 1500): HttpResult {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "CongCuMang/0.1")
        try {
            val code = c.responseCode
            val stream = if (code < 400) c.inputStream else c.errorStream
            val bytes = stream?.use { s -> val b = ByteArray(maxBytes); var n = 0; while (n < maxBytes) { val r = s.read(b, n, maxBytes - n); if (r < 0) break; n += r }; b.copyOf(n) } ?: ByteArray(0)
            val body = String(bytes, Charsets.UTF_8)
            val title = Regex("<title[^>]*>\\s*([^<]{1,80})", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim()
            return HttpResult(code, body, c.getHeaderField("Server"), title)
        } finally { c.disconnect() }
    }

    /** Hỏi router tên máy theo IP (router thường nhớ tên máy lúc cấp IP qua DHCP). */
    fun ptrFromRouter(gateway: String, ips: Collection<String>, waitMs: Long = 1500): Map<String, String> {
        val out = HashMap<String, String>()
        val ids = HashMap<Int, String>()
        DatagramSocket().use { sock ->
            val gw = InetAddress.getByName(gateway)
            ips.forEachIndexed { i, ip -> val id = 0x2000 + i; ids[id] = ip
                val q = DnsMessage.query(DnsMessage.reverseName(ip), DnsType.PTR, id = id); runCatching { sock.send(DatagramPacket(q, q.size, gw, 53)) } }
            collect(sock, waitMs) { _, data ->
                val r = DnsMessage.parse(data); val ip = ids[r.id] ?: return@collect
                r.answers.firstOrNull { it.type == DnsType.PTR }?.let { out[ip] = it.value }
            }
        }
        return out
    }
}
