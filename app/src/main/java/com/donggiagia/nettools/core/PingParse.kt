package com.donggiagia.nettools.core

/** Đọc kết quả lệnh ping của Android (toybox ping). */
object PingParse {
    data class Reply(val from: String?, val ttl: Int?, val ms: Double?)
    data class Summary(val sent: Int, val received: Int, val min: Double?, val avg: Double?, val max: Double?)

    private val TIME = Regex("time[=<]\\s*([\\d.]+)\\s*ms")
    private val TTL = Regex("ttl=(\\d+)", RegexOption.IGNORE_CASE)
    private val FROM = Regex("^(?:\\d+ bytes )?from ([^\\s:()]+)(?: \\(([^)]+)\\))?", RegexOption.IGNORE_CASE)

    fun reply(line: String): Reply? {
        val m = FROM.find(line.trim()) ?: return null
        val from = m.groupValues[2].ifEmpty { m.groupValues[1] }
        return Reply(from, TTL.find(line)?.groupValues?.get(1)?.toInt(), TIME.find(line)?.groupValues?.get(1)?.toDouble())
    }

    fun summary(output: String): Summary {
        val tx = Regex("(\\d+) packets transmitted, (\\d+) (?:packets )?received").find(output)
        val rtt = Regex("= ([\\d.]+)/([\\d.]+)/([\\d.]+)").find(output)
        return Summary(
            tx?.groupValues?.get(1)?.toInt() ?: 0, tx?.groupValues?.get(2)?.toInt() ?: 0,
            rtt?.groupValues?.get(1)?.toDouble(), rtt?.groupValues?.get(2)?.toDouble(), rtt?.groupValues?.get(3)?.toDouble(),
        )
    }

    /** Một bước traceroute: ping với TTL nhỏ, router dọc đường trả "Time to live exceeded". */
    fun hop(output: String): Reply? {
        for (line in output.lines()) {
            if (line.contains("exceeded", true) || TIME.containsMatchIn(line)) {
                val m = FROM.find(line.trim()) ?: continue
                return Reply(m.groupValues[2].ifEmpty { m.groupValues[1] }, null, TIME.find(line)?.groupValues?.get(1)?.toDouble())
            }
        }
        return null
    }

    /** Đoán hệ điều hành theo TTL gốc: 64 Linux/Android/iPhone/Mac, 128 Windows, 255 router/thiết bị mạng. */
    fun osFromTtl(ttl: Int?): String? = when {
        ttl == null -> null
        ttl <= 64 -> "linux"
        ttl <= 128 -> "windows"
        else -> "network"
    }
}
