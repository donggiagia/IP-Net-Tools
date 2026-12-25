package com.donggiagia.nettools.core

import java.io.ByteArrayOutputStream

/** Mã các loại bản ghi DNS hay dùng. */
object DnsType {
    const val A = 1; const val NS = 2; const val CNAME = 5; const val SOA = 6; const val PTR = 12
    const val MX = 15; const val TXT = 16; const val AAAA = 28; const val SRV = 33; const val CAA = 257; const val ANY = 255
    val NAMES = mapOf(A to "A", NS to "NS", CNAME to "CNAME", SOA to "SOA", PTR to "PTR", MX to "MX", TXT to "TXT", AAAA to "AAAA", SRV to "SRV", CAA to "CAA")
    fun of(name: String) = NAMES.entries.first { it.value == name.uppercase() }.key
}

data class DnsRecord(val name: String, val type: Int, val ttl: Long, val value: String, val priority: Int? = null)

data class DnsResponse(val id: Int, val rcode: Int, val answers: List<DnsRecord>) {
    val nxdomain get() = rcode == 3
}

/**
 * Tự đóng gói và đọc gói tin DNS (chuẩn RFC 1035), dùng chung cho:
 * tra DNS qua UDP hoặc HTTPS, và mDNS (thiết bị trong mạng tự báo tên).
 */
object DnsMessage {
    fun query(name: String, type: Int, id: Int = (0..0xFFFF).random(), recursion: Boolean = true, unicastResponse: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) { out.write(v shr 8 and 255); out.write(v and 255) }
        u16(id); u16(if (recursion) 0x0100 else 0); u16(1); u16(0); u16(0); u16(0)
        writeName(out, name)
        u16(type); u16(if (unicastResponse) 0x8001 else 1)
        return out.toByteArray()
    }

    private fun writeName(out: ByteArrayOutputStream, name: String) {
        for (label in name.trimEnd('.').split('.')) {
            if (label.isEmpty()) continue
            val b = label.toByteArray(Charsets.UTF_8)
            require(b.size <= 63) { "Nhãn tên miền quá dài" }
            out.write(b.size); out.write(b)
        }
        out.write(0)
    }

    /** Đọc gói trả lời. Lấy cả phần answer, authority và additional (mDNS hay để thông tin ở additional). */
    fun parse(buf: ByteArray): DnsResponse {
        val r = Reader(buf)
        val id = r.u16(); val flags = r.u16()
        val qd = r.u16(); val an = r.u16(); val ns = r.u16(); val ar = r.u16()
        repeat(qd) { r.name(); r.u16(); r.u16() }
        val recs = ArrayList<DnsRecord>()
        repeat(an + ns + ar) { r.record()?.let(recs::add) }
        return DnsResponse(id, flags and 0xF, recs)
    }

    private class Reader(val b: ByteArray) {
        var pos = 0
        fun u8() = b[pos++].toInt() and 255
        fun u16() = (u8() shl 8) or u8()
        fun u32(): Long = (u16().toLong() shl 16) or u16().toLong()

        fun name(): String {
            val parts = ArrayList<String>()
            var p = pos; var jumped = false; var guard = 0
            while (true) {
                if (guard++ > 128 || p >= b.size) throw IllegalArgumentException("Tên trong gói DNS bị lỗi")
                val len = b[p].toInt() and 255
                when {
                    len == 0 -> { p++; break }
                    len and 0xC0 == 0xC0 -> {
                        val ptr = ((len and 0x3F) shl 8) or (b[p + 1].toInt() and 255)
                        if (!jumped) pos = p + 2
                        jumped = true; p = ptr
                    }
                    else -> { parts.add(String(b, p + 1, len, Charsets.UTF_8)); p += len + 1 }
                }
            }
            if (!jumped) pos = p
            return parts.joinToString(".")
        }

        fun record(): DnsRecord? {
            val name = name(); val type = u16(); u16(); val ttl = u32(); val len = u16()
            val start = pos; val end = start + len
            val rec = when (type) {
                DnsType.A -> DnsRecord(name, type, ttl, (0 until 4).joinToString(".") { (b[start + it].toInt() and 255).toString() })
                DnsType.AAAA -> DnsRecord(name, type, ttl, ipv6(start))
                DnsType.CNAME, DnsType.NS, DnsType.PTR -> DnsRecord(name, type, ttl, name())
                DnsType.MX -> { val pr = u16(); DnsRecord(name, type, ttl, name(), pr) }
                DnsType.SRV -> { val pr = u16(); u16(); val port = u16(); DnsRecord(name, type, ttl, "${name()}:$port", pr) }
                DnsType.TXT -> {
                    val sb = StringBuilder(); var p = start
                    while (p < end) { val l = b[p].toInt() and 255; sb.append(String(b, p + 1, l, Charsets.UTF_8)); p += l + 1 }
                    DnsRecord(name, type, ttl, sb.toString())
                }
                DnsType.CAA -> { val tagLen = b[start + 1].toInt() and 255; DnsRecord(name, type, ttl, String(b, start + 2, tagLen) + " " + String(b, start + 2 + tagLen, len - 2 - tagLen)) }
                DnsType.SOA -> DnsRecord(name, type, ttl, name() + " " + name())
                else -> null
            }
            pos = end
            return rec
        }

        fun ipv6(at: Int): String {
            val groups = (0 until 8).map { ((b[at + it * 2].toInt() and 255) shl 8 or (b[at + it * 2 + 1].toInt() and 255)).toString(16) }
            return compressV6(groups)
        }
    }

    /** Rút gọn nhóm số 0 dài nhất thành "::". */
    fun compressV6(groups: List<String>): String {
        var bestStart = -1; var bestLen = 0; var i = 0
        while (i < 8) {
            if (groups[i] == "0") { var j = i; while (j < 8 && groups[j] == "0") j++; if (j - i > bestLen && j - i > 1) { bestStart = i; bestLen = j - i }; i = j } else i++
        }
        if (bestStart < 0) return groups.joinToString(":")
        return groups.subList(0, bestStart).joinToString(":") + "::" + groups.subList(bestStart + bestLen, 8).joinToString(":")
    }

    /** 1.2.3.4 -> 4.3.2.1.in-addr.arpa */
    fun reverseName(ipv4: String): String = ipv4.split(".").reversed().joinToString(".") + ".in-addr.arpa"
}
