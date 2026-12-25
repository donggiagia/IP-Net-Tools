package com.donggiagia.nettools.core

/** Cổng hay gặp và ý nghĩa, dùng cho kiểm tra cổng và đoán thiết bị. */
object Ports {
    val COMMON = linkedMapOf(
        21 to "FTP", 22 to "SSH", 23 to "Telnet", 25 to "SMTP", 53 to "DNS", 80 to "Web",
        110 to "POP3", 139 to "Chia sẻ Windows", 143 to "IMAP", 443 to "Web bảo mật",
        445 to "Chia sẻ file Windows", 465 to "SMTPS", 515 to "Máy in LPD", 548 to "Chia sẻ Apple",
        554 to "Camera RTSP", 587 to "SMTP gửi thư", 631 to "Máy in IPP", 993 to "IMAPS",
        1883 to "MQTT nhà thông minh", 3306 to "MySQL", 3389 to "Remote Desktop", 5000 to "NAS / UPnP",
        5353 to "mDNS", 5432 to "PostgreSQL", 8000 to "Camera / web phụ", 8008 to "Chromecast",
        8009 to "Chromecast", 8080 to "Web phụ", 8090 to "CyberPanel", 8443 to "Web bảo mật phụ",
        8899 to "Camera ONVIF", 9100 to "Máy in mạng", 34567 to "Đầu ghi camera DVR", 37777 to "Đầu ghi Dahua",
        49152 to "UPnP", 62078 to "iPhone / iPad",
    )

    /** Cổng dò nhanh trong lúc quét mạng: đủ để nhận ra camera, máy in, máy tính, iPhone, TV. */
    val SCAN = listOf(80, 443, 22, 139, 445, 554, 8000, 8008, 8009, 8080, 8899, 9100, 631, 515, 62078, 34567, 37777, 5000, 1883, 548, 3389)

    fun label(port: Int) = COMMON[port] ?: "Cổng $port"
}
