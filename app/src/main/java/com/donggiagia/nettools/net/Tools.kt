package com.donggiagia.nettools.net

import com.donggiagia.nettools.core.DnsMessage
import com.donggiagia.nettools.core.DnsRecord
import com.donggiagia.nettools.core.DnsResponse
import com.donggiagia.nettools.core.DnsType
import com.donggiagia.nettools.core.PingParse
import com.donggiagia.nettools.core.Ports
import com.donggiagia.nettools.core.SslCheck
import com.donggiagia.nettools.core.Whois
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.IDN
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/** Các công cụ kiểu ping.eu, chạy thẳng trên điện thoại. */
object Tools {

    /** Nhận "https://Example.com/menu" và trả "example.com". */
    fun cleanHost(input: String): String {
        var s = input.trim().lowercase().replace(Regex("^[a-z]+://"), "").substringBefore('/').substringBefore('?').trimEnd('.')
        if (s.count { it == ':' } == 1) s = s.substringBefore(':')
        require(s.isNotEmpty()) { "Anh nhập tên miền hoặc IP trước nha" }
        return if (s.all { it.isDigit() || it == '.' || it == ':' }) s else IDN.toASCII(s)
    }

    // ---- Ping và traceroute ----

    data class PingResult(val target: String, val lines: List<PingParse.Reply>, val summary: PingParse.Summary, val raw: String)

    suspend fun ping(host: String, count: Int = 4): PingResult = withContext(Dispatchers.IO) {
        val h = cleanHost(host)
        val out = Probe.ping(h, count, 2)
        PingResult(h, out.lines().mapNotNull { PingParse.reply(it) }, PingParse.summary(out), out)
    }

    data class Hop(val ttl: Int, val ip: String?, val ms: Double?, val name: String?)

    suspend fun traceroute(host: String, maxHops: Int = 30, onHop: (Hop) -> Unit): List<Hop> = withContext(Dispatchers.IO) {
        val h = cleanHost(host)
        val target = InetAddress.getByName(h).hostAddress
        val hops = ArrayList<Hop>()
        for (ttl in 1..maxHops) {
            val r = PingParse.hop(Probe.ping(h, 1, 2, ttl))
            val name = r?.from?.let { ip -> runCatching { reverse(ip).firstOrNull() }.getOrNull() }
            val hop = Hop(ttl, r?.from, r?.ms, name)
            hops += hop; onHop(hop)
            if (r?.from == target) break
        }
        hops
    }

    // ---- DNS ----

    /** Hỏi DNS qua UDP tới 1.1.1.1; mạng chặn UDP 53 thì hỏi qua HTTPS (DoH). */
    fun dnsQuery(name: String, type: Int, server: String = "1.1.1.1"): DnsResponse {
        val q = DnsMessage.query(name, type)
        val udp = runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 2500
                s.send(DatagramPacket(q, q.size, InetAddress.getByName(server), 53))
                val buf = ByteArray(4096); val p = DatagramPacket(buf, buf.size); s.receive(p)
                DnsMessage.parse(buf.copyOf(p.length))
            }
        }.getOrNull()
        if (udp != null) return udp
        val c = URL("https://cloudflare-dns.com/dns-query").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 5000; c.readTimeout = 5000
        c.setRequestProperty("Content-Type", "application/dns-message"); c.setRequestProperty("Accept", "application/dns-message")
        try { c.outputStream.use { it.write(q) }; return DnsMessage.parse(c.inputStream.use { it.readBytes() }) } finally { c.disconnect() }
    }

    val DNS_TYPES = listOf(DnsType.A, DnsType.AAAA, DnsType.CNAME, DnsType.MX, DnsType.TXT, DnsType.NS, DnsType.CAA)

    suspend fun dns(domain: String): Map<Int, List<DnsRecord>> = withContext(Dispatchers.IO) {
        val d = cleanHost(domain)
        coroutineScope {
            DNS_TYPES.map { t -> async { t to runCatching { dnsQuery(d, t).answers.filter { it.type == t } }.getOrDefault(emptyList()) } }.awaitAll().toMap()
        }
    }

    suspend fun reverse(ip: String): List<String> = withContext(Dispatchers.IO) {
        val name = if (ip.contains(':')) ipv6Reverse(ip) else DnsMessage.reverseName(ip)
        dnsQuery(name, DnsType.PTR).answers.filter { it.type == DnsType.PTR }.map { it.value }
    }

    private fun ipv6Reverse(ip: String): String {
        val b = InetAddress.getByName(ip).address
        return b.joinToString("") { "%02x".format(it) }.reversed().toCharArray().joinToString(".") + ".ip6.arpa"
    }

    // ---- WHOIS ----

    data class WhoisResult(val domain: String, val server: String, val info: Whois.Info, val raw: String)

    private fun whoisRaw(server: String, query: String): String = Socket().use { s ->
        s.connect(InetSocketAddress(server, 43), 8000); s.soTimeout = 10000
        s.getOutputStream().write("$query\r\n".toByteArray()); s.getOutputStream().flush()
        s.getInputStream().readBytes().toString(Charsets.UTF_8)
    }

    suspend fun whois(domain: String): WhoisResult = withContext(Dispatchers.IO) {
        val d = Whois.registrable(cleanHost(domain))
        val tld = d.substringAfterLast('.')
        val server = Whois.referral(whoisRaw("whois.iana.org", tld)) ?: error("Không tìm được nơi tra cho đuôi .$tld")
        var raw = whoisRaw(server, d)
        var used = server
        // Một số đuôi (.com, .net) có thêm bước tra ở nhà đăng ký.
        Whois.referral(raw)?.takeIf { it != server && !it.contains(' ') }?.let { r -> runCatching { whoisRaw(r, d) }.getOrNull()?.let { raw = it + "\n\n" + raw; used = r } }
        WhoisResult(d, used, Whois.parse(raw), raw)
    }

    // ---- Cổng ----

    data class PortResult(val port: Int, val label: String, val open: Boolean)

    suspend fun ports(host: String, list: Collection<Int> = Ports.COMMON.keys): List<PortResult> = withContext(Dispatchers.IO) {
        val h = cleanHost(host)
        val ip = InetAddress.getByName(h).hostAddress!!
        coroutineScope { list.map { p -> async { PortResult(p, Ports.label(p), Probe.tcp(ip, p, 1500) == Probe.Port.OPEN) } }.awaitAll() }
    }

    // ---- SSL ----

    suspend fun ssl(domain: String): SslCheck.Result = withContext(Dispatchers.IO) { SslCheck.check(cleanHost(domain)) }

    // ---- IP công khai, nhà mạng, proxy ----

    data class PublicIp(val ip: String, val country: String?)

    suspend fun publicIp(): PublicIp = withContext(Dispatchers.IO) {
        val body = Discovery.httpGet("https://1.1.1.1/cdn-cgi/trace", 4096, 5000).body
        val kv = body.lines().mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        PublicIp(kv["ip"] ?: error("Không đọc được IP"), kv["loc"])
    }

    data class IpOwner(val ip: String, val network: String?, val org: String?, val country: String?)

    suspend fun ipOwner(ip: String): IpOwner = withContext(Dispatchers.IO) {
        val j = JSONObject(Discovery.httpGet("https://rdap.org/ip/$ip", 256 * 1024, 8000).body)
        var org: String? = null
        val ents = j.optJSONArray("entities")
        if (ents != null) for (i in 0 until ents.length()) {
            val v = ents.getJSONObject(i).optJSONArray("vcardArray")?.optJSONArray(1) ?: continue
            for (k in 0 until v.length()) { val f = v.getJSONArray(k); if (f.getString(0) == "fn") { org = f.getString(3); break } }
            if (org != null) break
        }
        IpOwner(ip, j.optString("name").ifBlank { null }, org, j.optString("country").ifBlank { null })
    }

    private var torCache: Pair<Long, Set<String>>? = null

    /** IP có phải nút thoát của mạng Tor (một kiểu proxy ẩn danh) không. */
    suspend fun isTorExit(ip: String): Boolean = withContext(Dispatchers.IO) {
        val c = torCache
        val set = if (c != null && System.currentTimeMillis() - c.first < 3_600_000) c.second else
            Discovery.httpGet("https://check.torproject.org/torbulkexitlist", 4 * 1024 * 1024, 10000).body.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                .also { torCache = System.currentTimeMillis() to it }
        ip in set
    }

    // ---- Tốc độ và chẩn đoán ----

    data class Speed(val downMbps: Double, val upMbps: Double, val pingMs: Double)

    suspend fun speedTest(onStep: (String) -> Unit): Speed = withContext(Dispatchers.IO) {
        fun down(bytes: Int): Double {
            val t = System.nanoTime()
            val c = URL("https://speed.cloudflare.com/__down?bytes=$bytes").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 15000
            try { c.inputStream.use { s -> val b = ByteArray(64 * 1024); while (s.read(b) >= 0) {} } } finally { c.disconnect() }
            return (System.nanoTime() - t) / 1e6
        }
        onStep("Đang đo độ trễ")
        val pings = (1..6).map { down(0) }.sorted()
        onStep("Đang đo tải xuống")
        var best = 0.0
        for (n in listOf(1_000_000, 10_000_000, 25_000_000)) { val ms = down(n); best = maxOf(best, n * 8 / (ms / 1000) / 1e6) }
        onStep("Đang đo tải lên")
        var up = 0.0
        for (n in listOf(1_000_000, 5_000_000)) {
            val c = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(n); c.connectTimeout = 8000; c.readTimeout = 20000
            val t = System.nanoTime()
            try { c.outputStream.use { o -> val b = ByteArray(64 * 1024); var left = n; while (left > 0) { val k = minOf(left, b.size); o.write(b, 0, k); left -= k } }; c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
            up = maxOf(up, n * 8 / ((System.nanoTime() - t) / 1e9) / 1e6)
        }
        Speed(best, up, pings[1])
    }

    data class Diagnosis(val routerMs: Double?, val internetMs: Double?, val dnsMs: Long?, val verdict: String)

    /** Tìm chỗ chậm: từ điện thoại tới router, từ router ra Internet, hay ở khâu tra tên miền. */
    suspend fun diagnose(gateway: String?): Diagnosis = withContext(Dispatchers.IO) {
        val r = gateway?.let { PingParse.summary(Probe.ping(it, 4, 1)) }
        val i = PingParse.summary(Probe.ping("1.1.1.1", 4, 2))
        val dns = runCatching { val t = System.currentTimeMillis(); InetAddress.getByName("google.com"); System.currentTimeMillis() - t }.getOrNull()
        val ra = r?.avg; val ia = i.avg
        val verdict = when {
            r != null && r.received == 0 -> "Điện thoại không tới được router. Anh lại gần router hoặc khởi động lại Wi-Fi."
            ra != null && ra > 50 -> "Sóng Wi-Fi tới router đang chậm (${ra.toInt()} ms). Nên lại gần router hoặc đổi kênh Wi-Fi."
            i.received == 0 -> "Router vẫn chạy nhưng không ra được Internet. Nên kiểm tra modem hoặc gọi nhà mạng."
            ia != null && ia > 150 -> "Đường ra Internet đang chậm (${ia.toInt()} ms) dù Wi-Fi ổn. Có thể do nhà mạng hoặc có máy đang tải nặng."
            dns != null && dns > 800 -> "Tra tên miền chậm (${dns} ms). Có thể đổi DNS của router sang 1.1.1.1 hoặc 8.8.8.8."
            else -> "Mạng ổn: tới router ${ra?.toInt() ?: "?"} ms, ra Internet ${ia?.toInt() ?: "?"} ms."
        }
        Diagnosis(r?.avg, i.avg, dns, verdict)
    }
}
