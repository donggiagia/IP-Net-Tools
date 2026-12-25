package com.donggiagia.nettools.core

/** Thiết bị UPnP (TV, router, camera, loa...) trả lời lời gọi SSDP và có file mô tả XML. */
object Upnp {
    const val MSEARCH = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n"

    data class Info(val friendlyName: String?, val manufacturer: String?, val modelName: String?, val modelNumber: String?, val deviceType: String?)

    /** Lấy các dòng tiêu đề (LOCATION, SERVER, ST...) trong gói trả lời SSDP. */
    fun headers(response: String): Map<String, String> =
        response.lines().drop(1).mapNotNull { l ->
            val i = l.indexOf(':'); if (i <= 0) null else l.substring(0, i).trim().uppercase() to l.substring(i + 1).trim()
        }.toMap()

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>\\s*([^<]*?)\\s*</$name>", RegexOption.IGNORE_CASE).find(xml)?.groupValues?.get(1)?.let(::unescape)?.takeIf { it.isNotBlank() }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")

    fun parseDescription(xml: String): Info = Info(
        tag(xml, "friendlyName"), tag(xml, "manufacturer"), tag(xml, "modelName"), tag(xml, "modelNumber"),
        tag(xml, "deviceType")?.substringAfter(":device:")?.substringBefore(":"),
    )
}

/** Hỏi tên máy Windows (và một số NAS, máy in) qua NetBIOS, cổng UDP 137. */
object NetBios {
    /** Gói hỏi "node status" với tên "*". */
    fun query(id: Int = 0x4E42): ByteArray {
        val name = ByteArray(32)
        val raw = "*".padEnd(16, '\u0000').toByteArray(Charsets.ISO_8859_1)
        for (i in 0 until 16) { val c = raw[i].toInt() and 255; name[i * 2] = ('A'.code + (c shr 4)).toByte(); name[i * 2 + 1] = ('A'.code + (c and 15)).toByte() }
        return byteArrayOf((id shr 8).toByte(), id.toByte(), 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0x20) + name + byteArrayOf(0, 0, 0x21, 0, 1)
    }

    data class Result(val name: String?, val group: String?, val mac: String?)

    fun parse(b: ByteArray): Result? {
        if (b.size < 57) return null
        var p = 12
        while (p < b.size && b[p].toInt() != 0) p += (b[p].toInt() and 255) + 1
        p += 1 + 2 + 2 + 4 + 2
        if (p >= b.size) return null
        val count = b[p].toInt() and 255; p++
        var name: String? = null; var group: String? = null
        repeat(count) {
            if (p + 18 > b.size) return null
            val n = String(b, p, 15, Charsets.ISO_8859_1).trim()
            val suffix = b[p + 15].toInt() and 255
            val isGroup = (b[p + 16].toInt() and 0x80) != 0
            if (suffix == 0 && !isGroup && name == null) name = n
            if (suffix == 0 && isGroup && group == null) group = n
            p += 18
        }
        val mac = if (p + 6 <= b.size) Mac.normalize((0 until 6).joinToString("") { "%02X".format(b[p + it]) }) else null
        return Result(name, group, mac)
    }
}
