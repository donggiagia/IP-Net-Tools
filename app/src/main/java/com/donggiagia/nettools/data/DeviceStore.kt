package com.donggiagia.nettools.data

import android.content.Context
import com.donggiagia.nettools.core.Mac
import com.donggiagia.nettools.net.Device
import org.json.JSONObject

/**
 * Nhớ các thiết bị đã thấy trong từng mạng Wi-Fi: tên anh tự đặt, lần đầu thấy, đã đánh dấu quen chưa.
 * Máy có MAC thật thì nhớ theo MAC; MAC ẩn thì nhớ theo tên máy tự báo, không có nữa thì theo IP.
 */
class DeviceStore(ctx: Context, network: String) {
    private val prefs = ctx.getSharedPreferences("devices_" + network.hashCode(), Context.MODE_PRIVATE)

    data class Saved(val customName: String?, val firstSeen: Long, val known: Boolean)

    fun key(d: Device): String {
        val mac = Mac.normalize(d.evidence.mac)
        if (mac != null && !Mac.isRandom(mac)) return "mac:$mac"
        if (d.guess.nameSource != "đoán") return "name:" + d.guess.name.lowercase()
        return "ip:" + d.evidence.ip
    }

    fun get(d: Device): Saved? = prefs.getString(key(d), null)?.let {
        val o = JSONObject(it); Saved(o.optString("name").ifBlank { null }, o.optLong("first"), o.optBoolean("known"))
    }

    private fun put(k: String, s: Saved) = prefs.edit().putString(k, JSONObject().put("name", s.customName ?: "").put("first", s.firstSeen).put("known", s.known).toString()).apply()

    /** Lần dò đầu tiên trong một mạng: coi mọi máy là quen, để không báo máy lạ tràn lan. */
    fun remember(devices: List<Device>): Set<String> {
        val firstTime = prefs.all.isEmpty()
        val newOnes = HashSet<String>()
        val now = System.currentTimeMillis()
        for (d in devices) {
            val k = key(d)
            if (get(d) == null) { put(k, Saved(null, now, firstTime || d.evidence.isSelf || d.evidence.isGateway)); if (!firstTime) newOnes += k }
        }
        return newOnes
    }

    fun rename(d: Device, name: String?) { val s = get(d) ?: Saved(null, System.currentTimeMillis(), true); put(key(d), s.copy(customName = name?.trim()?.ifBlank { null }, known = true)) }
    fun markKnown(d: Device) { val s = get(d) ?: Saved(null, System.currentTimeMillis(), true); put(key(d), s.copy(known = true)) }
}
