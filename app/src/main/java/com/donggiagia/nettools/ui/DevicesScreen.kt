package com.donggiagia.nettools.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.donggiagia.nettools.core.Confidence
import com.donggiagia.nettools.core.Ports
import com.donggiagia.nettools.data.DeviceStore
import com.donggiagia.nettools.data.OuiStore
import com.donggiagia.nettools.net.Device
import com.donggiagia.nettools.net.LanScanner
import com.donggiagia.nettools.net.NetInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

suspend fun runScan(ctx: Context) {
    if (AppState.scanning) return
    AppState.scanning = true; AppState.error = null; AppState.progress = 0f
    try {
        val link = NetInfo.read(ctx)
        val net = link.ssid ?: link.gateway ?: "mang"
        val oui = withContext(Dispatchers.IO) { OuiStore.load(ctx) }
        val list = LanScanner(ctx, oui).scan { d, t, s -> AppState.progress = if (t == 0) 0f else d.toFloat() / t; AppState.step = s }
        val store = DeviceStore(ctx, net)
        AppState.newKeys = store.remember(list)
        AppState.devices = list; AppState.network = net; AppState.lastScan = System.currentTimeMillis()
    } catch (e: Exception) {
        AppState.error = e.message ?: "Dò mạng bị lỗi"
    } finally { AppState.scanning = false }
}

@Composable
fun DevicesScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ouiReady by remember { mutableStateOf(OuiStore.isDownloaded(ctx)) }
    var ouiBusy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf<Device?>(null) }
    val link = remember(AppState.lastScan) { NetInfo.read(ctx) }
    val store = remember(AppState.network, refresh) { DeviceStore(ctx, AppState.network.ifBlank { link.ssid ?: link.gateway ?: "mang" }) }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Title("Thiết bị trong mạng", listOfNotNull(link.ssid?.let { "Wi-Fi $it" }, link.ip?.let { "IP máy này $it" }, link.gateway?.let { "router $it" }).joinToString(" · ").ifBlank { "Chưa vào mạng Wi-Fi" })
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scope.launch { runScan(ctx) } }, enabled = !AppState.scanning) { Text(if (AppState.devices.isEmpty()) "Dò mạng" else "Dò lại") }
                if (AppState.devices.isNotEmpty()) Text("${AppState.devices.size} thiết bị", Modifier.align(Alignment.CenterVertically))
            }
            if (AppState.scanning) {
                Column(Modifier.padding(16.dp)) { LinearProgressIndicator(progress = { AppState.progress }, modifier = Modifier.fillMaxWidth()); Text(AppState.step, fontSize = 13.sp) }
            }
            AppState.error?.let { Text(it, color = Bad, modifier = Modifier.padding(16.dp)) }
            if (!ouiReady) InfoCard {
                Text("Tải danh sách hãng sản xuất", fontWeight = FontWeight.Bold)
                Text("Cần để biết máy nào của hãng nào theo địa chỉ MAC. Tải một lần khoảng 6 MB từ IEEE.", fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(enabled = !ouiBusy, onClick = {
                    ouiBusy = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { OuiStore.download(ctx) }.isSuccess }
                        ouiBusy = false; ouiReady = OuiStore.isDownloaded(ctx)
                        Toast.makeText(ctx, if (ok) "Đã tải danh sách hãng" else "Chưa tải được, anh thử lại sau", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (ouiBusy) "Đang tải…" else "Tải về") }
            }
        }
        items(AppState.devices, key = { it.evidence.ip }) { d -> DeviceRow(d, store, isNew = store.key(d) in AppState.newKeys, onRename = { renaming = d }, onKnown = { store.markKnown(d); AppState.newKeys = AppState.newKeys - store.key(d); refresh++ }) }
        item { Spacer(Modifier.height(24.dp)) }
    }

    renaming?.let { d ->
        var text by remember(d) { mutableStateOf(store.get(d)?.customName ?: d.guess.name) }
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Đặt tên cho ${d.evidence.ip}") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { store.rename(d, text); AppState.newKeys = AppState.newKeys - store.key(d); renaming = null; refresh++ }) { Text("Lưu") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Thôi") } })
    }
}

@Composable
private fun DeviceRow(d: Device, store: DeviceStore, isNew: Boolean, onRename: () -> Unit, onKnown: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val g = d.guess; val e = d.evidence
    val saved = store.get(d)
    InfoCard {
        Column(Modifier.clickable { open = !open }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(saved?.customName ?: g.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (isNew) Tag("Máy mới", Bad)
                if (g.cameraSuspect) Tag("Camera?", Bad)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tag(g.type.label, typeColor(g.type))
                Text(g.confidence.label, fontSize = 12.sp, color = when (g.confidence) { Confidence.HIGH -> Good; Confidence.MEDIUM -> Warn; else -> MaterialTheme.colorScheme.onSurfaceVariant })
                Text(e.ip, fontSize = 13.sp)
            }
            Text(listOfNotNull(e.vendor, e.mac ?: g.macNote).joinToString(" · "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text("Vì sao em đoán vậy", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (g.reasons.isEmpty()) Text("Máy này không tự báo tên, không mở cổng nào quen. Anh xem máy nào trong nhà có IP này rồi đặt tên.", fontSize = 14.sp)
            g.reasons.forEach { Text("• $it", fontSize = 14.sp) }
            if (g.alternatives.isNotEmpty()) Text("Cũng có thể là: " + g.alternatives.joinToString { it.label.lowercase() }, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Line("Tên tự báo", g.name.takeIf { g.nameSource != "đoán" }?.let { "$it (${g.nameSource})" })
            Line("Hãng", e.vendor ?: e.upnp?.manufacturer)
            Line("Model", e.upnp?.modelName)
            Line("MAC", e.mac ?: g.macNote)
            Line("Cổng mở", e.openPorts.sorted().joinToString { "$it ${Ports.label(it)}" }.ifBlank { null })
            Line("Dịch vụ", e.mdnsServices.joinToString().ifBlank { null })
            Line("Trang web", e.httpTitle)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(onClick = onRename) { Text("Đặt tên") }
                if (isNew) OutlinedButton(onClick = onKnown) { Text("Máy quen") }
            }
        }
    }
}
