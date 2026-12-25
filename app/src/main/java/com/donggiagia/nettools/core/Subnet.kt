package com.donggiagia.nettools.core

/** Tính danh sách IP cần dò trong mạng IPv4. */
object Subnet {
    fun toInt(ip: String): Long {
        val p = ip.split(".").map { it.toLong() }
        require(p.size == 4 && p.all { it in 0..255 }) { "IP không hợp lệ: $ip" }
        return (p[0] shl 24) or (p[1] shl 16) or (p[2] shl 8) or p[3]
    }

    fun toIp(n: Long): String = "${(n shr 24) and 255}.${(n shr 16) and 255}.${(n shr 8) and 255}.${n and 255}"

    /**
     * Mọi IP máy trong mạng, bỏ địa chỉ mạng và broadcast.
     * Mạng lớn hơn /22 (hơn 1022 máy) thì chỉ dò /24 quanh IP của mình cho nhanh.
     */
    fun hosts(ip: String, prefix: Int): List<String> {
        val p = if (prefix < 22) 24 else prefix.coerceAtMost(30)
        val mask = if (p == 0) 0L else (0xFFFFFFFFL shl (32 - p)) and 0xFFFFFFFFL
        val net = toInt(ip) and mask
        val count = 1L shl (32 - p)
        return (1 until count - 1).map { toIp(net + it) }
    }

    fun isPrivate(ip: String): Boolean {
        val n = runCatching { toInt(ip) }.getOrNull() ?: return false
        return n shr 24 == 10L || n shr 20 == 0xAC1L || n shr 16 == 0xC0A8L || n shr 22 == (100L shl 2 or 1)
    }
}
