package com.donggiagia.nettools.core

/** Đọc kết quả WHOIS (cổng 43): nơi tra tiếp, ngày hết hạn, nơi đăng ký. */
object Whois {
    data class Info(val registrar: String?, val created: String?, val expires: String?, val nameServers: List<String>)

    fun referral(text: String): String? =
        Regex("^(?:refer|whois|Registrar WHOIS Server):\\s*(\\S+)", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
            .find(text)?.groupValues?.get(1)?.removePrefix("whois://")?.trimEnd('/')

    private fun first(text: String, vararg keys: String): String? {
        for (k in keys) {
            Regex("^\\s*$k\\s*:\\s*(.+)$", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(text)
                ?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    fun parse(text: String): Info = Info(
        registrar = first(text, "Registrar", "registrar", "Sponsoring Registrar", "Registrar Name"),
        created = first(text, "Creation Date", "Created", "created", "Registration Time", "Registered on", "Issue Date"),
        expires = first(text, "Registry Expiry Date", "Registrar Registration Expiration Date", "Expiration Date", "Expiry Date", "Expiration Time", "paid-till", "Expire Date", "expires"),
        nameServers = Regex("^\\s*(?:Name Server|nserver|Nameserver)s?\\s*:\\s*(\\S+)", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
            .findAll(text).map { it.groupValues[1].lowercase().trimEnd('.') }.distinct().toList(),
    )

    /** Tên miền gốc: shop.example.com.au -> example.com.au */
    private val TWO_LEVEL = setOf("com.au", "net.au", "org.au", "edu.au", "gov.au", "com.vn", "net.vn", "org.vn", "edu.vn", "gov.vn", "co.uk", "org.uk", "co.nz", "com.sg", "co.jp", "co.kr", "com.cn")
    fun registrable(domain: String): String {
        val p = domain.lowercase().trimEnd('.').split(".")
        if (p.size < 2) return domain
        return p.takeLast(if (p.takeLast(2).joinToString(".") in TWO_LEVEL && p.size >= 3) 3 else 2).joinToString(".")
    }
}
