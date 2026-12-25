package com.donggiagia.nettools.core

/** Tính kênh Wi-Fi, đếm mạng chung kênh và gợi ý kênh thoáng hơn. */
object WifiChannels {
    data class Net(val ssid: String, val bssid: String, val freqMhz: Int, val rssi: Int)

    fun channel(freq: Int): Int = when (freq) {
        2484 -> 14
        in 2412..2472 -> (freq - 2407) / 5
        in 5000..5900 -> (freq - 5000) / 5
        in 5925..7125 -> (freq - 5950) / 5
        else -> 0
    }

    fun band(freq: Int) = when { freq < 3000 -> "2.4 GHz"; freq < 5925 -> "5 GHz"; else -> "6 GHz" }

    fun quality(rssi: Int) = when {
        rssi >= -55 -> "Rất mạnh"
        rssi >= -67 -> "Tốt"
        rssi >= -75 -> "Trung bình"
        rssi >= -85 -> "Yếu"
        else -> "Rất yếu"
    }

    /** Mức chen lấn của một kênh 2.4 GHz: mạng cách nhau dưới 5 kênh vẫn đè lên nhau. */
    fun crowding(nets: List<Net>, ch: Int, band: String): Double = nets.filter { band(it.freqMhz) == band }.sumOf { n ->
        val d = kotlin.math.abs(channel(n.freqMhz) - ch)
        val overlap = if (band == "2.4 GHz") (5 - d).coerceAtLeast(0) / 5.0 else if (d == 0) 1.0 else 0.0
        overlap * (100 + n.rssi).coerceAtLeast(1)
    }

    /** Kênh nên dùng: 2.4 GHz chọn trong 1, 6, 11; 5 GHz chọn kênh không DFS ít mạng nhất. */
    fun suggest(nets: List<Net>, band: String): Int {
        val choices = if (band == "2.4 GHz") listOf(1, 6, 11) else listOf(36, 40, 44, 48, 149, 153, 157, 161)
        return choices.minBy { crowding(nets, it, band) }
    }
}
