package com.donggiagia.nettools.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.donggiagia.nettools.core.Mac
import java.net.Inet4Address

/** Thông tin mạng điện thoại đang dùng: IP của mình, router, DNS, tên Wi-Fi. */
data class LinkInfo(
    val ip: String?, val prefix: Int, val gateway: String?, val dns: List<String>,
    val onWifi: Boolean, val ssid: String?, val bssid: String?, val rssi: Int?, val freqMhz: Int?, val linkMbps: Int?,
)

object NetInfo {
    @Suppress("DEPRECATION")
    fun read(ctx: Context): LinkInfo {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork
        val lp = net?.let { cm.getLinkProperties(it) }
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val v4 = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
        val info = if (onWifi) wifi?.connectionInfo else null
        val ssid = info?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        return LinkInfo(
            ip = v4?.address?.hostAddress, prefix = v4?.prefixLength ?: 24, gateway = gw,
            dns = lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList(),
            onWifi = onWifi, ssid = ssid,
            bssid = Mac.normalize(info?.bssid)?.takeIf { it != "02:00:00:00:00:00" },
            rssi = info?.rssi, freqMhz = info?.frequency, linkMbps = info?.linkSpeed,
        )
    }
}
