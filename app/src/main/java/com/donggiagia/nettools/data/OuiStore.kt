package com.donggiagia.nettools.data

import android.content.Context
import com.donggiagia.nettools.core.OuiTable
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Danh sách hãng theo MAC, tải từ IEEE (nơi cấp mã MAC cho các hãng) về máy một lần.
 * Gồm 3 file: khối lớn, vừa, nhỏ. Tổng khoảng 6 MB.
 */
object OuiStore {
    private val SOURCES = listOf(
        "https://standards-oui.ieee.org/oui/oui.csv",
        "https://standards-oui.ieee.org/oui28/mam.csv",
        "https://standards-oui.ieee.org/oui36/oui36.csv",
    )
    @Volatile private var table: OuiTable? = null

    private fun dir(ctx: Context) = File(ctx.filesDir, "oui").apply { mkdirs() }
    fun isDownloaded(ctx: Context) = File(dir(ctx), "oui.csv").length() > 100_000
    fun updatedAt(ctx: Context) = File(dir(ctx), "oui.csv").lastModified()

    fun load(ctx: Context): OuiTable? {
        table?.let { return it }
        if (!isDownloaded(ctx)) return null
        val files = dir(ctx).listFiles { f -> f.name.endsWith(".csv") }?.toList() ?: emptyList()
        val t = OuiTable.parseCsv(files.flatMap { it.readLines() }.asSequence())
        table = t
        return t
    }

    /** Tải lại danh sách. Gọi ngoài luồng giao diện. */
    fun download(ctx: Context) {
        for (src in SOURCES) {
            val name = src.substringAfterLast('/')
            val tmp = File(dir(ctx), "$name.part")
            val c = URL(src).openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "CongCuMang/0.1")
            try {
                if (c.responseCode != 200) { if (name == "oui.csv") error("IEEE trả lỗi ${c.responseCode}") else continue }
                c.inputStream.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
                tmp.renameTo(File(dir(ctx), name))
            } finally { c.disconnect() }
        }
        table = null
    }
}
