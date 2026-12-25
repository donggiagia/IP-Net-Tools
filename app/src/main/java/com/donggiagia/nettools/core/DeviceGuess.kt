package com.donggiagia.nettools.core

/** Các loại thiết bị app phân biệt. */
enum class DeviceType(val label: String) {
    ROUTER("Router / modem"), PHONE("Điện thoại"), TABLET("Máy tính bảng"), COMPUTER("Máy tính"),
    PRINTER("Máy in"), CAMERA("Camera"), TV("TV / box TV"), SPEAKER("Loa thông minh"), NAS("Ổ lưu trữ mạng"),
    GAME("Máy chơi game"), IOT("Thiết bị thông minh"), UNKNOWN("Chưa rõ"),
}

enum class Confidence(val label: String) { HIGH("Khá chắc"), MEDIUM("Có thể"), LOW("Đoán"), NONE("Chưa đủ thông tin") }

/** Mọi thông tin gom được về một IP trong lúc dò mạng. */
data class Evidence(
    val ip: String,
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
    val mac: String? = null,
    val vendor: String? = null,
    val ptrName: String? = null,
    val mdnsName: String? = null,
    val mdnsServices: Set<String> = emptySet(),
    val netbiosName: String? = null,
    val upnp: Upnp.Info? = null,
    val openPorts: Set<Int> = emptySet(),
    val ttl: Int? = null,
    val httpTitle: String? = null,
    val httpServer: String? = null,
)

data class Guess(
    val type: DeviceType,
    val name: String,
    val nameSource: String,
    val confidence: Confidence,
    val reasons: List<String>,
    val alternatives: List<DeviceType>,
    val cameraSuspect: Boolean,
    val macNote: String?,
)

/**
 * Đoán thiết bị là gì từ hãng (theo MAC), tên thiết bị tự báo, dịch vụ mDNS/UPnP, cổng mở và TTL.
 * Mỗi dấu hiệu cộng điểm cho một loại; loại nhiều điểm nhất thắng, kèm lý do để anh kiểm tra lại.
 */
object DeviceGuess {
    private class Score { val pts = HashMap<DeviceType, Int>(); val why = ArrayList<String>()
        fun add(t: DeviceType, n: Int, reason: String) { pts[t] = (pts[t] ?: 0) + n; if (reason !in why) why.add(reason) } }

    private val VENDOR_RULES: List<Pair<Regex, List<Pair<DeviceType, Int>>>> = listOf(
        "hikvision|dahua|ezviz|imou|uniview|reolink|hanwha|axis comm|tiandy|vivotek|foscam|wyze|kbvision|vstarcam|annke|amcrest|lorex|swann|yi technology|hualai|arlo" to listOf(DeviceType.CAMERA to 50),
        "hewlett|\\bhp\\b|canon|epson|brother|xerox|kyocera|ricoh|lexmark|konica|zebra|xprinter|star micronics|sewoo|bixolon|citizen|rongta|gainscha|sato" to listOf(DeviceType.PRINTER to 45),
        "synology|qnap|western digital|seagate|buffalo|asustor|terramaster" to listOf(DeviceType.NAS to 45),
        "espressif|tuya|shelly|itead|sonoff|broadlink|signify|philips lighting|lifx|yeelight|aqara|lumi united|meross|wiz connected|ecovacs|roborock|dreame|tp-link.*kasa" to listOf(DeviceType.IOT to 40),
        "nintendo|sony interactive|valve" to listOf(DeviceType.GAME to 45),
        "roku|hisense|tcl|vizio|skyworth|sony visual|lg electronics|sharp|panasonic|philips|amlogic|xiaomi.*tv|nvidia" to listOf(DeviceType.TV to 30),
        "sonos|bose|harman|bang & olufsen|marshall" to listOf(DeviceType.SPEAKER to 40),
        "tp-link|tenda|netgear|d-link|mikrotik|ubiquiti|zte|fiberhome|totolink|linksys|cisco|draytek|ruijie|aruba|zyxel|mercusys|cudy|vnpt|viettel|fpt|sagemcom|technicolor|arris|nokia shanghai|huawei technologies" to listOf(DeviceType.ROUTER to 20),
        "apple" to listOf(DeviceType.PHONE to 15, DeviceType.COMPUTER to 12, DeviceType.TABLET to 10),
        "samsung" to listOf(DeviceType.PHONE to 20, DeviceType.TV to 15, DeviceType.TABLET to 8),
        "xiaomi|oppo|vivo|realme|oneplus|motorola|nokia|google|honor|huawei device|tecno|infinix|guangdong oppo|bbk" to listOf(DeviceType.PHONE to 25),
        "intel|realtek|dell|lenovo|asustek|acer|micro-star|gigabyte|liteon|lite-on|azurewave|hon hai|foxconn|raspberry|microsoft|hp inc|quanta|compal|wistron|pegatron|chicony|murata" to listOf(DeviceType.COMPUTER to 25),
        "sunmi|pax tech|verifone|ingenico|castles" to listOf(DeviceType.COMPUTER to 15),
    ).map { (re, list) -> Regex(re, RegexOption.IGNORE_CASE) to list }

    /** Từ khóa trong tên máy. Khớp theo từng chữ để tránh nhầm ("hp" trong tên khác). */
    private val NAME_RULES: List<Pair<Regex, Pair<DeviceType, Int>>> = listOf(
        "iphone" to (DeviceType.PHONE to 60), "ipad" to (DeviceType.TABLET to 60),
        "macbook|imac|mac-?mini|mac-?pro|mac-?studio" to (DeviceType.COMPUTER to 60),
        "android|galaxy|redmi|poco|oppo|vivo|pixel|xiaomi|realme|oneplus|phone|reno|iqoo" to (DeviceType.PHONE to 45),
        "tab|pad" to (DeviceType.TABLET to 25),
        "desktop|laptop|notebook|pc|win|workstation|thinkpad|vivobook|zenbook|ideapad|inspiron|latitude|pavilion|elitebook|surface|ubuntu|raspberrypi" to (DeviceType.COMPUTER to 45),
        "printer|print|laserjet|deskjet|officejet|envy|pixma|imageclass|ecotank|workforce|mfc|dcp|hl|xprinter|thermal" to (DeviceType.PRINTER to 50),
        "cam|camera|ipc|ipcam|nvr|dvr|xvr|hikvision|dahua|ezviz|imou|tapo|cctv|doorbell" to (DeviceType.CAMERA to 55),
        "tv|bravia|chromecast|roku|firetv|fire|androidtv|googletv|shield|tizen|webos|mibox|tvbox|box" to (DeviceType.TV to 45),
        "echo|alexa|homepod|nest|sonos|speaker|soundbar" to (DeviceType.SPEAKER to 45),
        "esp|tasmota|shelly|tuya|smartplug|plug|bulb|light|switch|sensor|vacuum|roborock|aircon|ac" to (DeviceType.IOT to 30),
        "router|gateway|modem|archer|deco|mesh|ap|extender|repeater|wifi|ont|gpon|openwrt" to (DeviceType.ROUTER to 40),
        "nas|diskstation|qnap|synology|mycloud" to (DeviceType.NAS to 55),
        "playstation|ps4|ps5|xbox|nintendo" to (DeviceType.GAME to 55),
    ).map { (re, v) -> Regex("^($re)\\d*$", RegexOption.IGNORE_CASE) to v }

    private val SERVICE_RULES: Map<String, Pair<DeviceType, Int>> = mapOf(
        "_ipp._tcp" to (DeviceType.PRINTER to 55), "_ipps._tcp" to (DeviceType.PRINTER to 55), "_printer._tcp" to (DeviceType.PRINTER to 55),
        "_pdl-datastream._tcp" to (DeviceType.PRINTER to 55), "_scanner._tcp" to (DeviceType.PRINTER to 30), "_uscan._tcp" to (DeviceType.PRINTER to 30),
        "_googlecast._tcp" to (DeviceType.TV to 50), "_androidtvremote2._tcp" to (DeviceType.TV to 55), "_amzn-wplay._tcp" to (DeviceType.TV to 50),
        "_airplay._tcp" to (DeviceType.TV to 25), "_raop._tcp" to (DeviceType.SPEAKER to 20),
        "_companion-link._tcp" to (DeviceType.PHONE to 30), "_apple-mobdev2._tcp" to (DeviceType.PHONE to 45), "_rdlink._tcp" to (DeviceType.PHONE to 25),
        "_rtsp._tcp" to (DeviceType.CAMERA to 45), "_onvif._tcp" to (DeviceType.CAMERA to 55),
        "_smb._tcp" to (DeviceType.COMPUTER to 30), "_afpovertcp._tcp" to (DeviceType.COMPUTER to 25), "_ssh._tcp" to (DeviceType.COMPUTER to 15),
        "_workstation._tcp" to (DeviceType.COMPUTER to 30), "_sftp-ssh._tcp" to (DeviceType.COMPUTER to 10),
        "_hap._tcp" to (DeviceType.IOT to 40), "_hap._udp" to (DeviceType.IOT to 40), "_matter._tcp" to (DeviceType.IOT to 40),
        "_spotify-connect._tcp" to (DeviceType.SPEAKER to 30), "_sonos._tcp" to (DeviceType.SPEAKER to 55),
        "_nvstream._tcp" to (DeviceType.COMPUTER to 20),
    )

    private fun tokens(s: String?): List<String> =
        s?.lowercase()?.substringBefore(".local")?.split(Regex("[^a-z0-9]+"))?.filter { it.length >= 2 } ?: emptyList()

    /** Bỏ đuôi tên miền nội bộ: "may-in.lan" -> "may-in". */
    fun shortName(n: String?): String? =
        n?.trim()?.trimEnd('.')?.removeSuffix(".local")?.replace(Regex("\\.(lan|home|localdomain|home\\.arpa|router|domain)$", RegexOption.IGNORE_CASE), "")
            ?.takeIf { it.isNotBlank() && !Regex("^\\d+(\\.\\d+){3}$").matches(it) }

    fun guess(e: Evidence): Guess {
        val s = Score()
        val ports = e.openPorts

        if (e.isGateway) s.add(DeviceType.ROUTER, 120, "Là cổng ra Internet của mạng (gateway)")
        if (e.isSelf) s.add(DeviceType.PHONE, 120, "Là điện thoại này")

        e.vendor?.let { v ->
            for ((re, list) in VENDOR_RULES) if (re.containsMatchIn(v)) list.forEach { (t, n) -> s.add(t, n, "Hãng sản xuất: $v") }
        }

        val names = listOfNotNull(e.upnp?.friendlyName, e.upnp?.modelName, e.mdnsName, e.netbiosName, e.ptrName, e.httpTitle, e.upnp?.manufacturer)
        for (n in names) for (tok in tokens(n)) for ((re, v) in NAME_RULES) if (re.matches(tok)) s.add(v.first, v.second, "Tên \"${shortName(n) ?: n}\" có chữ \"$tok\"")

        for (svc in e.mdnsServices) SERVICE_RULES[svc.lowercase().removeSuffix(".local").trimEnd('.')]?.let { (t, n) -> s.add(t, n, "Có dịch vụ $svc") }

        e.upnp?.deviceType?.let { dt ->
            when {
                dt.contains("InternetGateway", true) || dt.contains("WANDevice", true) -> s.add(DeviceType.ROUTER, 50, "UPnP báo là router")
                dt.contains("MediaRenderer", true) -> { s.add(DeviceType.TV, 35, "UPnP báo là thiết bị phát nhạc/phim"); s.add(DeviceType.SPEAKER, 20, "UPnP báo là thiết bị phát nhạc/phim") }
                dt.contains("MediaServer", true) -> s.add(DeviceType.NAS, 30, "UPnP báo là máy chủ phim ảnh")
                dt.contains("Printer", true) -> s.add(DeviceType.PRINTER, 55, "UPnP báo là máy in")
                dt.contains("Camera", true) || dt.contains("Security", true) -> s.add(DeviceType.CAMERA, 55, "UPnP báo là camera")
            }
        }

        val camPorts = ports.intersect(setOf(554, 8899, 34567, 37777))
        if (camPorts.isNotEmpty()) s.add(DeviceType.CAMERA, 35 + 10 * camPorts.size, "Mở cổng camera ${camPorts.sorted().joinToString()}")
        if (554 in ports && 8000 in ports) s.add(DeviceType.CAMERA, 15, "Mở cả cổng 554 và 8000 như camera Hikvision")
        val printPorts = ports.intersect(setOf(9100, 631, 515))
        if (printPorts.isNotEmpty()) s.add(DeviceType.PRINTER, 30 + 10 * printPorts.size, "Mở cổng máy in ${printPorts.sorted().joinToString()}")
        if (62078 in ports) s.add(DeviceType.PHONE, 55, "Mở cổng 62078 của iPhone/iPad")
        if (8008 in ports || 8009 in ports) s.add(DeviceType.TV, 40, "Mở cổng Chromecast/Google TV")
        if (445 in ports || 139 in ports) s.add(DeviceType.COMPUTER, 25, "Mở cổng chia sẻ file Windows")
        if (3389 in ports) s.add(DeviceType.COMPUTER, 35, "Mở Remote Desktop")
        if (548 in ports) s.add(DeviceType.COMPUTER, 20, "Mở cổng chia sẻ của Apple")
        if (1883 in ports) s.add(DeviceType.IOT, 30, "Mở cổng MQTT của đồ nhà thông minh")
        if (5000 in ports && e.vendor?.contains("synology", true) == true) s.add(DeviceType.NAS, 30, "Mở cổng 5000 của Synology")
        if (e.netbiosName != null) s.add(DeviceType.COMPUTER, 20, "Trả lời tên kiểu Windows (NetBIOS)")

        when (PingParse.osFromTtl(e.ttl)) {
            "windows" -> s.add(DeviceType.COMPUTER, 20, "TTL ${e.ttl}, giống máy Windows")
            "network" -> { s.add(DeviceType.ROUTER, 10, "TTL ${e.ttl}, giống thiết bị mạng"); s.add(DeviceType.PRINTER, 5, "TTL ${e.ttl}, giống thiết bị mạng") }
        }

        val ranked = s.pts.entries.sortedByDescending { it.value }
        val top = ranked.firstOrNull()
        val type = top?.key ?: DeviceType.UNKNOWN
        val best = top?.value ?: 0
        val second = ranked.getOrNull(1)?.value ?: 0
        val conf = when {
            best == 0 -> Confidence.NONE
            best >= 60 && best - second >= 20 -> Confidence.HIGH
            best >= 35 -> Confidence.MEDIUM
            else -> Confidence.LOW
        }

        // Tên hiển thị: tên thiết bị tự báo trước, không có thì ghép loại máy và hãng.
        val (name, src) = when {
            e.isSelf -> "Điện thoại này" to "máy này"
            shortName(e.upnp?.friendlyName) != null -> shortName(e.upnp?.friendlyName)!! to "UPnP"
            shortName(e.mdnsName) != null -> shortName(e.mdnsName)!! to "mDNS"
            shortName(e.netbiosName) != null -> shortName(e.netbiosName)!! to "NetBIOS"
            shortName(e.ptrName) != null -> shortName(e.ptrName)!! to "router"
            else -> {
                val model = listOfNotNull(e.upnp?.manufacturer, e.upnp?.modelName).joinToString(" ").ifBlank { null }
                val label = if (type == DeviceType.UNKNOWN) "Thiết bị lạ" else (if (conf == Confidence.HIGH) type.label else "Có thể là ${type.label.lowercase()}")
                listOfNotNull(label, model ?: e.vendor).joinToString(" · ") to "đoán"
            }
        }

        val macNote = when {
            e.mac == null -> "MAC ẩn: Android không cho đọc"
            Mac.isRandom(Mac.normalize(e.mac) ?: e.mac) -> "MAC ngẫu nhiên: máy tự đổi để giữ riêng tư"
            e.vendor == null -> "Chưa có hãng cho MAC này"
            else -> null
        }

        return Guess(
            type = type, name = name, nameSource = src, confidence = conf, reasons = s.why.take(6),
            alternatives = ranked.drop(1).filter { it.value >= 20 }.take(2).map { it.key },
            cameraSuspect = (s.pts[DeviceType.CAMERA] ?: 0) >= 35 || camPorts.isNotEmpty(),
            macNote = macNote,
        )
    }
}
