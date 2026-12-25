package com.donggiagia.nettools.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.donggiagia.nettools.net.Device

/** Kết quả lần dò mạng gần nhất, dùng chung cho thẻ Thiết bị và thẻ Camera. */
object AppState {
    var devices by mutableStateOf<List<Device>>(emptyList())
    var newKeys by mutableStateOf<Set<String>>(emptySet())
    var scanning by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var step by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var network by mutableStateOf("")
    var lastScan by mutableStateOf(0L)
}
