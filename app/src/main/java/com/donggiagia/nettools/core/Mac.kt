package com.donggiagia.nettools.core

/** Địa chỉ MAC và tra hãng sản xuất từ danh sách OUI của IEEE. */
object Mac {
    /** "AA-bb-cc:11:22:33" -> "AA:BB:CC:11:22:33", trả null nếu không phải MAC. */
    fun normalize(raw: String?): String? {
        if (raw == null) return null
        val hex = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        if (hex.length != 12 || hex == "000000000000" || hex == "FFFFFFFFFFFF") return null
        return hex.chunked(2).joinToString(":")
    }

    /** MAC ngẫu nhiên (điện thoại, laptop đời mới tự đổi): bit thứ hai của byte đầu bật. */
    fun isRandom(mac: String): Boolean {
        val first = mac.substring(0, 2).toInt(16)
        return first and 0x02 != 0
    }

    fun prefix(mac: String, hexDigits: Int): String = mac.replace(":", "").take(hexDigits)
}

/**
 * Bảng tra hãng. Nạp từ file oui.csv của IEEE (cột Registry, Assignment, Organization Name, ...).
 * Hỗ trợ cả khối lớn (MA-L, 6 chữ hex), vừa (MA-M, 7) và nhỏ (MA-S, 9).
 */
class OuiTable(private val map: Map<String, String>) {
    val size get() = map.size

    fun vendor(mac: String?): String? {
        val m = Mac.normalize(mac) ?: return null
        if (Mac.isRandom(m)) return null
        for (n in intArrayOf(9, 7, 6)) map[Mac.prefix(m, n)]?.let { return it }
        return null
    }

    companion object {
        fun parseCsv(lines: Sequence<String>): OuiTable {
            val out = HashMap<String, String>(40000)
            for (line in lines) {
                val cols = splitCsv(line)
                if (cols.size < 3) continue
                val assign = cols[1].uppercase()
                if (assign.length !in setOf(6, 7, 9) || !assign.all { it in '0'..'9' || it in 'A'..'F' }) continue
                out[assign] = tidy(cols[2])
            }
            return OuiTable(out)
        }

        /** Tách một dòng CSV có dấu ngoặc kép. */
        fun splitCsv(line: String): List<String> {
            val out = ArrayList<String>()
            val sb = StringBuilder()
            var q = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                when {
                    q && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                    c == '"' -> q = !q
                    c == ',' && !q -> { out.add(sb.toString()); sb.clear() }
                    else -> sb.append(c)
                }
                i++
            }
            out.add(sb.toString())
            return out
        }

        /** "HUAWEI TECHNOLOGIES CO.,LTD" -> "Huawei Technologies", gọn để hiển thị. */
        fun tidy(name: String): String {
            var s = name.trim().replace(Regex("\\s+"), " ")
            s = s.replace(Regex("[,.]?\\s*(co\\.?,?\\s*ltd\\.?|corporation|corp\\.?|inc\\.?|limited|ltd\\.?|llc|gmbh|s\\.?a\\.?|b\\.?v\\.?|co\\.?)\\s*$", RegexOption.IGNORE_CASE), "")
            s = s.trim().trimEnd(',', '.').trim()
            if (s.length > 3 && s == s.uppercase()) {
                s = s.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            }
            return s
        }
    }
}
