package com.donggiagia.nettools.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.sqrt

@Composable
fun CameraScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cams = AppState.devices.filter { it.guess.cameraSuspect }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Title("Dò camera", "Tìm camera nối vào cùng Wi-Fi, và dò bằng cảm biến từ trường, đèn pin.")
            InfoCard {
                Text("1. Camera trong mạng Wi-Fi", fontWeight = FontWeight.Bold)
                if (AppState.lastScan == 0L) Text("Chưa dò mạng. Bấm nút dưới để dò.", fontSize = 14.sp)
                else if (cams.isEmpty()) Text("Không thấy thiết bị nào giống camera trong ${AppState.devices.size} thiết bị.", fontSize = 14.sp, color = Good)
                else Text("Có ${cams.size} thiết bị giống camera:", fontSize = 14.sp, color = Bad)
                Spacer(Modifier.height(6.dp))
                Button(onClick = { scope.launch { runScan(ctx) } }, enabled = !AppState.scanning) { Text(if (AppState.scanning) "Đang dò…" else "Dò mạng tìm camera") }
                Text("Camera dùng SIM 4G, hoặc chỉ ghi vào thẻ nhớ, không nối Wi-Fi thì không dò bằng mạng được.", fontSize = 13.sp)
            }
        }
        items(cams, key = { it.evidence.ip }) { d ->
            InfoCard {
                Text(d.guess.name, fontWeight = FontWeight.Bold)
                Text("${d.evidence.ip} · ${d.evidence.vendor ?: d.guess.macNote ?: ""}", fontSize = 13.sp)
                d.guess.reasons.forEach { Text("• $it", fontSize = 14.sp) }
            }
        }
        item { MagnetCard(ctx) }
        item { TorchCard(ctx) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Cảm biến từ trường: đưa điện thoại sát vật nghi ngờ, số tăng vọt là có linh kiện điện tử hoặc nam châm. */
@Composable
private fun MagnetCard(ctx: Context) {
    val sm = remember { ctx.getSystemService(SensorManager::class.java) }
    val sensor = remember { sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    var on by remember { mutableStateOf(false) }
    var value by remember { mutableFloatStateOf(0f) }
    var base by remember { mutableFloatStateOf(0f) }
    DisposableEffect(on) {
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { value = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]); if (base == 0f) base = value }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (on && sensor != null) sm?.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(l) }
    }
    InfoCard {
        Text("2. Dò bằng từ trường", fontWeight = FontWeight.Bold)
        if (sensor == null) { Text("Điện thoại này không có cảm biến từ trường.", fontSize = 14.sp); return@InfoCard }
        Text("Đưa điện thoại sát ổ cắm, đồng hồ, móc treo, khung ảnh. Số tăng mạnh so với lúc đầu là có linh kiện điện tử bên trong. Loa, sắt thép cũng làm số tăng.", fontSize = 14.sp)
        if (on) {
            val diff = value - base
            Text("${value.toInt()} µT", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = if (diff > 60) Bad else if (diff > 25) Warn else Good)
            LinearProgressIndicator(progress = { (value / 300f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Text(if (diff > 60) "Tăng rất mạnh, nên xem kỹ chỗ này" else if (diff > 25) "Tăng nhẹ" else "Bình thường", fontSize = 14.sp)
        }
        Row(Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = { on = !on; base = 0f }) { Text(if (on) "Dừng" else "Bắt đầu dò") }
        }
    }
}

/** Đèn pin: tắt đèn phòng, soi đèn qua ống camera của điện thoại, ống kính camera ẩn sẽ lóe sáng. */
@Composable
private fun TorchCard(ctx: Context) {
    val cm = remember { ctx.getSystemService(CameraManager::class.java) }
    val id = remember { runCatching { val c = cm!!; c.cameraIdList.firstOrNull { c.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull() }
    var on by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (id != null) runCatching { cm?.setTorchMode(id, false) } } }
    InfoCard {
        Text("3. Soi phản quang ống kính", fontWeight = FontWeight.Bold)
        Text("Tắt đèn phòng, bật đèn pin, cầm điện thoại ngang tầm mắt rồi quét chậm quanh phòng. Ống kính camera sẽ lóe lên một chấm sáng xanh hoặc tím. Camera hồng ngoại thường có chấm đỏ mờ, nhìn qua camera trước của điện thoại sẽ thấy rõ hơn.", fontSize = 14.sp)
        if (id == null) Text("Điện thoại này không có đèn flash.", fontSize = 14.sp)
        else OutlinedButton(onClick = { on = !on; runCatching { cm?.setTorchMode(id, on) } }, modifier = Modifier.padding(top = 6.dp)) { Text(if (on) "Tắt đèn pin" else "Bật đèn pin") }
    }
}
