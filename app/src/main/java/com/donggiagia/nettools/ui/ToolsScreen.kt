package com.donggiagia.nettools.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.donggiagia.nettools.core.DnsType
import com.donggiagia.nettools.net.Tools
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Tool(val label: String, val hint: String) {
    MYIP("IP của tôi", ""), PING("Ping", "example.com"), TRACE("Traceroute", "example.com"), DNS("DNS", "example.com"),
    WHOIS("Whois", "example.com"), PORTS("Cổng", "203.0.113.10"), REVERSE("Tra ngược", "1.1.1.1"), SSL("SSL", "example.com"), PROXY("Proxy / Tor", "1.2.3.4"),
}

@Composable
fun ToolsScreen(modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var tool by rememberSaveable { mutableStateOf(Tool.MYIP) }
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val out = remember { mutableStateListOf<String>() }
    val day = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }

    fun run() {
        if (busy) return
        out.clear(); busy = true
        scope.launch {
            try {
                val v = input.trim()
                when (tool) {
                    Tool.MYIP -> {
                        val p = Tools.publicIp(); out += "IP công khai: ${p.ip}"; p.country?.let { out += "Nước: $it" }
                        runCatching { Tools.ipOwner(p.ip) }.getOrNull()?.let { out += "Nhà mạng: ${it.org ?: it.network ?: "–"}" }
                        runCatching { Tools.reverse(p.ip) }.getOrNull()?.firstOrNull()?.let { out += "Tên ngược: $it" }
                    }
                    Tool.PING -> { val r = Tools.ping(v); r.lines.forEachIndexed { i, l -> out += "Lần ${i + 1}: ${l.ms ?: "?"} ms  ttl ${l.ttl ?: "?"}" }
                        out += "Gửi ${r.summary.sent}, nhận ${r.summary.received}" + (r.summary.avg?.let { ", trung bình $it ms" } ?: "")
                        if (r.summary.sent == 0) out += r.raw.trim().ifBlank { "Không ping được" } }
                    Tool.TRACE -> Tools.traceroute(v) { h -> out += "${h.ttl}. ${h.ip ?: "*"} ${h.ms?.let { "$it ms" } ?: ""} ${h.name ?: ""}".trim() }
                    Tool.DNS -> Tools.dns(v).forEach { (t, recs) -> recs.forEach { r -> out += "${DnsType.NAMES[t]}  ${r.priority?.let { "$it " } ?: ""}${r.value}  (ttl ${r.ttl})" } }.also { if (out.isEmpty()) out += "Không có bản ghi nào" }
                    Tool.WHOIS -> { val w = Tools.whois(v); out += "Tên miền: ${w.domain}"; out += "Nơi đăng ký: ${w.info.registrar ?: "–"}"
                        out += "Ngày đăng ký: ${w.info.created ?: "–"}"; out += "Hết hạn: ${w.info.expires ?: "–"}"
                        out += "Máy chủ tên: ${w.info.nameServers.joinToString().ifBlank { "–" }}"; out += "Tra tại: ${w.server}" }
                    Tool.PORTS -> Tools.ports(v).sortedBy { it.port }.forEach { p -> out += "${if (p.open) "MỞ " else "đóng"}  ${p.port}  ${p.label}" }
                    Tool.REVERSE -> Tools.reverse(v).ifEmpty { listOf("Không có tên cho IP này") }.forEach { out += it }
                    Tool.SSL -> { val s = Tools.ssl(v); out += if (s.trusted) "Hợp lệ" else "Có vấn đề: ${s.trustError ?: ""}"
                        out += "Cấp bởi: ${s.issuer ?: "–"}"; out += "Hết hạn: ${day.format(Date(s.notAfter))}, còn ${s.daysLeft()} ngày"
                        out += "Dùng cho: ${s.names.joinToString()}"; out += "Giao thức: ${s.protocol ?: "–"}" }
                    Tool.PROXY -> { val ip = v.ifBlank { Tools.publicIp().ip }
                        out += "IP: $ip"; out += if (Tools.isTorExit(ip)) "Là nút thoát Tor (proxy ẩn danh)" else "Không phải nút thoát Tor"
                        runCatching { Tools.ipOwner(ip) }.getOrNull()?.let { out += "Thuộc: ${it.org ?: it.network ?: "–"} (${it.country ?: "?"})" } }
                }
            } catch (e: Exception) { out += "Lỗi: ${e.message ?: e.javaClass.simpleName}" }
            busy = false
        }
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Title("Công cụ", "Ping, traceroute, DNS, whois, cổng, tra ngược, SSL, proxy.")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tool.entries.forEach { t -> FilterChip(selected = tool == t, onClick = { tool = t; out.clear() }, label = { Text(t.label) }) }
        }
        if (tool != Tool.MYIP) OutlinedTextField(
            value = input, onValueChange = { input = it }, singleLine = true, placeholder = { Text(tool.hint) },
            label = { Text(if (tool == Tool.PROXY) "IP (để trống là IP của anh)" else "Tên miền hoặc IP") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { run() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        )
        Button(onClick = { run() }, enabled = !busy, modifier = Modifier.padding(horizontal = 12.dp)) { Text(if (busy) "Đang chạy…" else "Chạy") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(12.dp))
        if (out.isNotEmpty()) InfoCard { out.forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 13.sp) } }
    }
}
