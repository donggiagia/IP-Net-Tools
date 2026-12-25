package com.donggiagia.nettools.net

import android.content.Context
import com.donggiagia.nettools.core.DeviceGuess
import com.donggiagia.nettools.core.Evidence
import com.donggiagia.nettools.core.Guess
import com.donggiagia.nettools.core.Mac
import com.donggiagia.nettools.core.OuiTable
import com.donggiagia.nettools.core.Ports
import com.donggiagia.nettools.core.Subnet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class Device(val evidence: Evidence, val guess: Guess)

/** Dò cả mạng Wi-Fi: tìm máy đang bật, gom tên và dấu hiệu, rồi đoán từng máy là gì. */
class LanScanner(private val ctx: Context, private val oui: OuiTable?) {

    suspend fun scan(onProgress: (done: Int, total: Int, step: String) -> Unit): List<Device> = withContext(Dispatchers.IO) {
        val link = NetInfo.read(ctx)
        val myIp = link.ip ?: error("Điện thoại chưa vào mạng Wi-Fi hay LAN nào")
        val hosts = Subnet.hosts(myIp, link.prefix)
        val alive: MutableSet<String> = ConcurrentHashMap.newKeySet<String>()
        val open = ConcurrentHashMap<String, MutableSet<Int>>()

        // Bước 1: hỏi chung cả mạng (mDNS, SSDP) song song với việc gõ cửa từng IP.
        onProgress(0, hosts.size, "Đang hỏi các thiết bị tự báo tên")
        val broadcast = async { Discovery.withMulticast(ctx) { Discovery.mdns(emptyList()) to Discovery.ssdp() } }

        // Bước 2: thử vài cổng trên mọi IP. Cổng mở hoặc bị từ chối đều cho biết máy đang bật.
        val done = AtomicInteger()
        val gate = Semaphore(48)
        hosts.map { ip ->
            async {
                gate.withPermit {
                    for (port in listOf(80, 443, 62078, 445, 554, 8080, 22, 9100)) {
                        when (Probe.tcp(ip, port, 250)) {
                            Probe.Port.OPEN -> { alive += ip; open.getOrPut(ip) { ConcurrentHashMap.newKeySet<Int>() }.add(port) }
                            Probe.Port.REFUSED -> alive += ip
                            Probe.Port.SILENT -> {}
                        }
                        if (ip in alive) break
                    }
                    if (ip !in alive && runCatching { java.net.InetAddress.getByName(ip).isReachable(300) }.getOrDefault(false)) alive += ip
                    val d = done.incrementAndGet()
                    if (d % 16 == 0) onProgress(d, hosts.size, "Đang tìm máy đang bật")
                }
            }
        }.awaitAll()

        val (mdns0, upnp) = broadcast.await()
        alive += mdns0.keys.filter { it in hosts }
        alive += upnp.keys.filter { it in hosts }
        link.gateway?.let { alive += it }
        alive += myIp

        // Bước 3: hỏi kỹ những máy đang bật.
        onProgress(hosts.size, hosts.size, "Đang hỏi tên từng máy")
        val list = alive.toList()
        val mdnsByIp = async { Discovery.withMulticast(ctx) { Discovery.mdns(list) } }
        val nb = async { Discovery.netbios(list) }
        val ptr = async { link.gateway?.let { Discovery.ptrFromRouter(it, list) } ?: emptyMap() }
        val arp = Probe.arpTable()

        val details = list.map { ip ->
            async {
                gate.withPermit {
                    val ports = open.getOrPut(ip) { ConcurrentHashMap.newKeySet<Int>() }
                    for (p in Ports.SCAN) if (p !in ports && Probe.tcp(ip, p, 300) == Probe.Port.OPEN) ports.add(p)
                    val ttl = Probe.pingTtl(ip)
                    val web = when {
                        80 in ports -> runCatching { Discovery.httpGet("http://$ip/") }.getOrNull()
                        8080 in ports -> runCatching { Discovery.httpGet("http://$ip:8080/") }.getOrNull()
                        else -> null
                    }
                    Triple(ip, ttl, web)
                }
            }
        }.awaitAll()

        val mdns = mdnsByIp.await(); val names = nb.await(); val ptrs = ptr.await()
        details.map { (ip, ttl, web) ->
            val mac = when {
                ip == link.gateway -> link.bssid ?: arp[ip]
                else -> arp[ip] ?: names[ip]?.mac
            }?.let(Mac::normalize)
            val m = mdns[ip] ?: mdns0[ip]
            val ev = Evidence(
                ip = ip, isGateway = ip == link.gateway, isSelf = ip == myIp, mac = mac,
                vendor = oui?.vendor(mac), ptrName = ptrs[ip], mdnsName = m?.name, mdnsServices = m?.services ?: emptySet(),
                netbiosName = names[ip]?.name, upnp = upnp[ip], openPorts = open[ip]?.toSet() ?: emptySet(), ttl = ttl,
                httpTitle = web?.title, httpServer = web?.server,
            )
            Device(ev, DeviceGuess.guess(ev))
        }.sortedBy { Subnet.toInt(it.evidence.ip) }
    }
}
