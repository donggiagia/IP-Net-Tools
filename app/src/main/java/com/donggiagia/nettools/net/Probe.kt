package com.donggiagia.nettools.net

import com.donggiagia.nettools.core.PingParse
import java.io.File
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Các phép thử nhỏ trên một IP: cổng TCP, ping, bảng ARP. */
object Probe {
    enum class Port { OPEN, REFUSED, SILENT }

    /** Cổng mở, hoặc bị từ chối (máy có tồn tại nhưng cổng đóng), hoặc im lặng. */
    fun tcp(ip: String, port: Int, timeoutMs: Int = 300): Port = try {
        Socket().use { it.connect(InetSocketAddress(ip, port), timeoutMs) }
        Port.OPEN
    } catch (e: ConnectException) {
        if (e.message?.contains("ECONNREFUSED") == true || e.message?.contains("refused", true) == true) Port.REFUSED else Port.SILENT
    } catch (e: SocketTimeoutException) { Port.SILENT } catch (e: Exception) { Port.SILENT }

    /** Chạy lệnh ping của Android. Trả về toàn bộ chữ in ra. */
    fun ping(host: String, count: Int = 1, timeoutSec: Int = 1, ttl: Int? = null): String {
        val cmd = mutableListOf("/system/bin/ping", "-c", count.toString(), "-W", timeoutSec.toString())
        if (ttl != null) { cmd += listOf("-t", ttl.toString()) }
        cmd += host
        return try {
            val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
            if (!p.waitFor((count * timeoutSec + 3).toLong(), TimeUnit.SECONDS)) p.destroy()
            p.inputStream.bufferedReader().readText()
        } catch (e: Exception) { "" }
    }

    fun pingTtl(ip: String): Int? = ping(ip).lines().firstNotNullOfOrNull { PingParse.reply(it)?.ttl }

    /** Bảng ARP (IP -> MAC). Android 10 trở lên chặn đọc, khi đó trả về rỗng. */
    fun arpTable(): Map<String, String> {
        val fromFile = runCatching {
            File("/proc/net/arp").readLines().drop(1).mapNotNull { l ->
                val c = l.trim().split(Regex("\\s+")); if (c.size >= 4 && c[3] != "00:00:00:00:00:00") c[0] to c[3].uppercase() else null
            }.toMap()
        }.getOrDefault(emptyMap())
        if (fromFile.isNotEmpty()) return fromFile
        return runCatching {
            val p = ProcessBuilder("ip", "neigh").redirectErrorStream(true).start()
            p.waitFor(2, TimeUnit.SECONDS)
            p.inputStream.bufferedReader().readLines().mapNotNull { l ->
                Regex("^(\\d+\\.\\d+\\.\\d+\\.\\d+) .*lladdr ([0-9a-f:]{17})", RegexOption.IGNORE_CASE).find(l)?.let { it.groupValues[1] to it.groupValues[2].uppercase() }
            }.toMap()
        }.getOrDefault(emptyMap())
    }
}
