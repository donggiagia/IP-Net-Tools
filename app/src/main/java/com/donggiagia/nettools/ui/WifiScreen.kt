package com.donggiagia.nettools.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.donggiagia.nettools.core.WifiChannels
import com.donggiagia.nettools.net.NetInfo
import com.donggiagia.nettools.net.Tools
import kotlinx.coroutines.launch

private fun hasLocation(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun nearby(ctx: Context): List<WifiChannels.Net> {
    val w = ctx.applicationContext.getSystemService(WifiManager::class.java) ?: return emptyList()
    if (!hasLocation(ctx)) return emptyList()
    return w.scanResults.map { WifiChannels.Net(it.SSID.ifBlank { "(mạng ẩn)" }, it.BSSID ?: "", it.frequency, it.level) }.sortedByDescending { it.rssi }
}

@Composable
fun WifiScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var granted by remember { mutableStateOf(hasLocation(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasLocation(ctx); tick++ }
    val link = remember(tick, granted) { NetInfo.read(ctx) }
    val nets = remember(tick, granted) { nearby(ctx) }
    var diag by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Title("Wi-Fi", "Sóng, kênh, tìm chỗ làm mạng chậm và đo tốc độ.")
            if (!granted) InfoCard {
                Text("Android cần quyền vị trí mới cho xem tên Wi-Fi, MAC router và các mạng xung quanh. App không lưu hay gửi vị trí của anh.", fontSize = 14.sp)
                Button(onClick = {
                    val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.NEARBY_WIFI_DEVICES
                    ask.launch(p.toTypedArray())
                }, modifier = Modifier.padding(top = 6.dp)) { Text("Cho phép") }
            }
            InfoCard {
                Text(link.ssid ?: if (link.onWifi) "Wi-Fi đang dùng" else "Không dùng Wi-Fi", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                link.rssi?.let { r -> Line("Sóng", "$r dBm · ${WifiChannels.quality(r)}") }
                link.freqMhz?.let { f -> Line("Kênh", "${WifiChannels.channel(f)} · ${WifiChannels.band(f)}") }
                Line("Tốc độ nối", link.linkMbps?.let { "$it Mbps" })
                Line("IP máy này", link.ip); Line("Router", link.gateway); Line("MAC router", link.bssid); Line("DNS", link.dns.joinToString().ifBlank { null })
                link.freqMhz?.let { f ->
                    val band = WifiChannels.band(f); val best = WifiChannels.suggest(nets, band); val now = WifiChannels.channel(f)
                    if (nets.isNotEmpty() && best != now) Text("Kênh $best đang thoáng hơn kênh $now. Anh có thể đổi kênh trong trang quản lý router.", fontSize = 14.sp, color = Warn, modifier = Modifier.padding(top = 6.dp))
                }
            }
            InfoCard {
                Text("Mạng chậm do đâu?", fontWeight = FontWeight.Bold)
                diag?.let { Text(it, fontSize = 15.sp) }
                speed?.let { Text(it, fontSize = 15.sp) }
                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(enabled = !busy, onClick = { busy = true; scope.launch { diag = runCatching { Tools.diagnose(link.gateway).verdict }.getOrElse { "Không kiểm tra được: ${it.message}" }; busy = false } }) { Text("Kiểm tra") }
                    OutlinedButton(enabled = !busy, onClick = { busy = true; scope.launch {
                        speed = runCatching { val s = Tools.speedTest { step -> speed = step }; "Tải xuống %.1f Mbps · tải lên %.1f Mbps · trễ %.0f ms".format(s.downMbps, s.upMbps, s.pingMs) }.getOrElse { "Không đo được: ${it.message}" }
                        busy = false } }) { Text("Đo tốc độ") }
                }
                Text("Mỗi lần đo tốc độ dùng khoảng 40 MB dữ liệu.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Mạng xung quanh (${nets.size})", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                @Suppress("DEPRECATION")
                OutlinedButton(onClick = { ctx.applicationContext.getSystemService(WifiManager::class.java)?.startScan(); tick++ }) { Text("Quét lại") }
            }
        }
        items(nets) { n ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
                Text(n.ssid, Modifier.weight(1f), fontSize = 14.sp, fontWeight = if (n.bssid.equals(link.bssid, true)) FontWeight.Bold else FontWeight.Normal)
                Text("k${WifiChannels.channel(n.freqMhz)}", Modifier.width(44.dp), fontSize = 13.sp)
                Text("${n.rssi} dBm", fontSize = 13.sp, color = if (n.rssi > -67) Good else if (n.rssi > -80) Warn else Bad)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
