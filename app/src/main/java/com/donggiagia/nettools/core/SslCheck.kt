package com.donggiagia.nettools.core

import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Đọc chứng chỉ SSL của một tên miền: ai cấp, hết hạn ngày nào, có được tin cậy không. */
object SslCheck {
    data class Result(
        val subject: String?, val issuer: String?, val notBefore: Long, val notAfter: Long,
        val names: List<String>, val trusted: Boolean, val trustError: String?, val protocol: String?,
    ) {
        fun daysLeft(now: Long = System.currentTimeMillis()) = Math.floorDiv(notAfter - now, 86_400_000L)
    }

    fun check(host: String, port: Int = 443, timeoutMs: Int = 8000): Result {
        var chain: Array<X509Certificate> = emptyArray()
        val sys = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as java.security.KeyStore?) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()
        // Nhận mọi chứng chỉ để đọc được thông tin, rồi tự kiểm tra lại bằng kho tin cậy của máy.
        val capture = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) { chain = c }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(capture), null) }
        val sock = ctx.socketFactory.createSocket() as SSLSocket
        sock.use {
            it.connect(InetSocketAddress(host, port), timeoutMs)
            it.soTimeout = timeoutMs
            it.sslParameters = it.sslParameters.apply { serverNames = listOf(SNIHostName(host)) }
            it.startHandshake()
            val leaf = chain.firstOrNull() ?: error("Máy chủ không gửi chứng chỉ")
            var trusted = true; var err: String? = null
            try { sys.checkServerTrusted(chain, "RSA") } catch (e: Exception) {
                try { sys.checkServerTrusted(chain, "ECDHE_ECDSA") } catch (e2: Exception) { trusted = false; err = e.message }
            }
            val names = leaf.subjectAlternativeNames?.filter { n -> n[0] == 2 }?.map { n -> n[1].toString() } ?: emptyList()
            if (trusted && names.isNotEmpty() && names.none { n -> matches(n, host) }) { trusted = false; err = "Chứng chỉ không dùng cho $host" }
            return Result(cn(leaf.subjectX500Principal.name), org(leaf.issuerX500Principal.name), leaf.notBefore.time, leaf.notAfter.time, names, trusted, err, it.session.protocol)
        }
    }

    fun matches(pattern: String, host: String): Boolean {
        val p = pattern.lowercase(); val h = host.lowercase()
        if (p.startsWith("*.")) return h.substringAfter('.', "") == p.substring(2) && h.count { it == '.' } == p.count { it == '.' }
        return p == h
    }

    private fun field(dn: String, key: String) = Regex("(?:^|,)\\s*$key=([^,]+)").find(dn)?.groupValues?.get(1)?.trim()
    fun cn(dn: String) = field(dn, "CN")
    fun org(dn: String) = field(dn, "O") ?: field(dn, "CN")
}
