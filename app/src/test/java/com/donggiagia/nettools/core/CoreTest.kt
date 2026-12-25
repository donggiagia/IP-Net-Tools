package com.donggiagia.nettools.core

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreTest {
    @Test fun macNormalizeAndRandom() {
        assertEquals("AA:BB:CC:11:22:33", Mac.normalize("aa-bb-cc-11-22-33"))
        assertNull(Mac.normalize("00:00:00:00:00:00"))
        assertNull(Mac.normalize("xyz"))
        assertTrue(Mac.isRandom("DA:A1:19:00:00:01"))
        assertFalse(Mac.isRandom("BC:AD:28:00:00:01"))
    }

    @Test fun ouiCsvLookup() {
        val csv = """
            Registry,Assignment,Organization Name,Organization Address
            MA-L,BCAD28,"Hangzhou Hikvision Digital Technology Co.,Ltd.",No.555 Qianmo Road
            MA-L,F4F5D8,Google LLC,1600 Amphitheatre
            MA-M,70B3D51,Example Small Vendor Ltd,Somewhere
            MA-L,001122,"CIMSYS INC",x
        """.trimIndent()
        val t = OuiTable.parseCsv(csv.lineSequence())
        assertEquals(4, t.size)
        assertEquals("Hangzhou Hikvision Digital Technology", t.vendor("bc:ad:28:12:34:56"))
        assertEquals("Google", t.vendor("F4F5D8000001"))
        assertEquals("Example Small Vendor", t.vendor("70:B3:D5:1A:00:01"))
        assertEquals("Cimsys", t.vendor("00:11:22:33:44:55"))
        assertNull(t.vendor("DA:A1:19:00:00:01"), "MAC ngẫu nhiên không tra hãng")
    }

    @Test fun subnetHosts() {
        val h = Subnet.hosts("192.168.1.57", 24)
        assertEquals(254, h.size); assertEquals("192.168.1.1", h.first()); assertEquals("192.168.1.254", h.last())
        assertEquals(1022, Subnet.hosts("10.0.5.9", 22).size)
        assertEquals(254, Subnet.hosts("10.20.30.40", 8).size, "mạng quá lớn chỉ dò /24")
        assertTrue(Subnet.isPrivate("192.168.1.123")); assertTrue(Subnet.isPrivate("100.64.3.1")); assertFalse(Subnet.isPrivate("203.0.113.10"))
    }

    @Test fun dnsRoundTrip() {
        val q = DnsMessage.query("example.com", DnsType.A, id = 0x1234)
        assertEquals(0x12, q[0].toInt()); assertEquals(0x34, q[1].toInt())
        // Gói trả lời dựng tay: 1 câu hỏi, 2 trả lời (A và MX), tên nén bằng con trỏ 0xC00C.
        val ans = byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 2, 0, 0, 0, 0) +
            q.copyOfRange(12, q.size) +
            byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 1, 0x2C, 0, 4, 104, 21, 32, 1) +
            byteArrayOf(0xC0.toByte(), 0x0C, 0, 15, 0, 1, 0, 0, 0x0E, 0x10, 0, 9, 0, 10, 4) + "mail".toByteArray() + byteArrayOf(0xC0.toByte(), 0x0C)
        val r = DnsMessage.parse(ans)
        assertEquals(2, r.answers.size)
        assertEquals("104.21.32.1", r.answers[0].value); assertEquals(300, r.answers[0].ttl)
        assertEquals("mail.example.com", r.answers[1].value); assertEquals(10, r.answers[1].priority)
        assertEquals("10.113.0.203.in-addr.arpa", DnsMessage.reverseName("203.0.113.10"))
        assertEquals("2606:4700::1111", DnsMessage.compressV6(listOf("2606", "4700", "0", "0", "0", "0", "0", "1111")))
    }

    @Test fun whoisParse() {
        val iana = "domain:       CAFE\n\nrefer:        whois.identity.digital\n"
        assertEquals("whois.identity.digital", Whois.referral(iana))
        val txt = """
            Domain Name: example.com
            Registrar WHOIS Server: whois.example-registrar.com
            Creation Date: 2026-12-19T03:00:00Z
            Registry Expiry Date: 2027-12-19T03:00:00Z
            Registrar: Example Registrar, Inc.
            Name Server: ADA.NS.CLOUDFLARE.COM
            Name Server: bob.ns.cloudflare.com
        """.trimIndent()
        val i = Whois.parse(txt)
        assertEquals("2027-12-19T03:00:00Z", i.expires)
        assertEquals("Example Registrar, Inc.", i.registrar)
        assertEquals(listOf("ada.ns.cloudflare.com", "bob.ns.cloudflare.com"), i.nameServers)
        assertEquals("example.com.au", Whois.registrable("shop.example.com.au"))
        assertEquals("example.com", Whois.registrable("www.example.com"))
    }

    @Test fun pingParse() {
        val out = """
            PING 1.1.1.1 (1.1.1.1) 56(84) bytes of data.
            64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=21.4 ms
            64 bytes from 1.1.1.1: icmp_seq=2 ttl=57 time=19.9 ms

            --- 1.1.1.1 ping statistics ---
            2 packets transmitted, 2 received, 0% packet loss, time 1001ms
            rtt min/avg/max/mdev = 19.900/20.650/21.400/0.750 ms
        """.trimIndent()
        val r = PingParse.reply(out.lines()[1])!!
        assertEquals("1.1.1.1", r.from); assertEquals(57, r.ttl); assertEquals(21.4, r.ms)
        val s = PingParse.summary(out)
        assertEquals(2, s.sent); assertEquals(2, s.received); assertEquals(20.65, s.avg)
        val hop = PingParse.hop("PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.\nFrom 192.168.1.1: icmp_seq=1 Time to live exceeded\n")
        assertEquals("192.168.1.1", hop!!.from)
        val hop2 = PingParse.hop("From 10.10.0.1 (10.10.0.1): icmp_seq=1 Time to live exceeded")
        assertEquals("10.10.0.1", hop2!!.from)
        assertEquals("windows", PingParse.osFromTtl(127))
    }

    @Test fun upnpAndNetbios() {
        val xml = "<root><device><deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType><friendlyName>[TV] Samsung Q60 &amp; co</friendlyName><manufacturer>Samsung Electronics</manufacturer><modelName>QA55Q60</modelName></device></root>"
        val u = Upnp.parseDescription(xml)
        assertEquals("[TV] Samsung Q60 & co", u.friendlyName); assertEquals("MediaRenderer", u.deviceType)
        assertEquals("http://192.168.1.5:9197/dmr", Upnp.headers("HTTP/1.1 200 OK\r\nLOCATION: http://192.168.1.5:9197/dmr\r\nST: upnp:rootdevice")["LOCATION"])
        val q = NetBios.query()
        assertEquals(50, q.size)
        // Trả lời giả: tên "QUAY-THU-NGAN" (máy POS), nhóm WORKGROUP, MAC 00:1A:2B:3C:4D:5E.
        val header = byteArrayOf(0x4E, 0x42, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0)
        val name = byteArrayOf(0x20) + ByteArray(32) { 'A'.code.toByte() } + byteArrayOf(0)
        fun entry(n: String, flags: Int) = n.padEnd(15).toByteArray() + byteArrayOf(0, flags.toByte(), 0)
        val body = byteArrayOf(0, 0x21, 0, 1, 0, 0, 0, 0, 0, 0x41, 2) + entry("QUAY-THU-NGAN", 0x04) + entry("WORKGROUP", 0x84) + byteArrayOf(0x00, 0x1A, 0x2B, 0x3C, 0x4D, 0x5E)
        val r = NetBios.parse(header + name + body)!!
        assertEquals("QUAY-THU-NGAN", r.name); assertEquals("WORKGROUP", r.group); assertEquals("00:1A:2B:3C:4D:5E", r.mac)
    }

    @Test fun wifiChannels() {
        assertEquals(6, WifiChannels.channel(2437)); assertEquals(36, WifiChannels.channel(5180)); assertEquals(14, WifiChannels.channel(2484))
        val nets = listOf(WifiChannels.Net("a", "1", 2412, -40), WifiChannels.Net("b", "2", 2417, -50), WifiChannels.Net("c", "3", 2437, -60))
        assertEquals(11, WifiChannels.suggest(nets, "2.4 GHz"))
        assertEquals("Tốt", WifiChannels.quality(-60))
    }

    @Test fun sslNameMatch() {
        assertTrue(SslCheck.matches("*.example.com", "www.example.com"))
        assertFalse(SslCheck.matches("*.example.com", "example.com"))
        assertFalse(SslCheck.matches("*.example.com", "a.b.example.com"))
        assertEquals("R11", SslCheck.cn("CN=R11,O=Let's Encrypt,C=US"))
        assertEquals("Let's Encrypt", SslCheck.org("CN=R11,O=Let's Encrypt,C=US"))
    }

    @Test fun guessCameraFromVendorAndPorts() {
        val g = DeviceGuess.guess(Evidence("192.168.1.64", mac = "BC:AD:28:11:22:33", vendor = "Hangzhou Hikvision Digital Technology", openPorts = setOf(80, 554, 8000)))
        assertEquals(DeviceType.CAMERA, g.type); assertEquals(Confidence.HIGH, g.confidence); assertTrue(g.cameraSuspect)
        assertTrue(g.name.startsWith("Camera"), g.name)
    }

    @Test fun guessCameraWithHiddenMac() {
        val g = DeviceGuess.guess(Evidence("192.168.1.70", openPorts = setOf(554, 80)))
        assertEquals(DeviceType.CAMERA, g.type); assertTrue(g.cameraSuspect)
        assertEquals("MAC ẩn: Android không cho đọc", g.macNote)
        assertTrue(g.name.startsWith("Có thể là camera"), g.name)
    }

    @Test fun guessIphoneFromMdns() {
        val g = DeviceGuess.guess(Evidence("192.168.1.20", mac = "DA:A1:19:00:00:01", mdnsName = "iPhone-cua-Lan.local", openPorts = setOf(62078)))
        assertEquals(DeviceType.PHONE, g.type); assertEquals("iPhone-cua-Lan", g.name); assertEquals("mDNS", g.nameSource)
        assertEquals("MAC ngẫu nhiên: máy tự đổi để giữ riêng tư", g.macNote)
    }

    @Test fun guessPrinterAndWindowsPc() {
        val p = DeviceGuess.guess(Evidence("192.168.1.123", openPorts = setOf(9100), ttl = 255))
        assertEquals(DeviceType.PRINTER, p.type)
        val pc = DeviceGuess.guess(Evidence("192.168.1.10", netbiosName = "QUAY-THU-NGAN", openPorts = setOf(445, 139), ttl = 128))
        assertEquals(DeviceType.COMPUTER, pc.type); assertEquals("QUAY-THU-NGAN", pc.name); assertEquals(Confidence.HIGH, pc.confidence)
    }

    @Test fun guessRouterTvAndUnknown() {
        val r = DeviceGuess.guess(Evidence("192.168.1.1", isGateway = true, vendor = "TP-Link"))
        assertEquals(DeviceType.ROUTER, r.type)
        val tv = DeviceGuess.guess(Evidence("192.168.1.30", upnp = Upnp.Info("[TV] Samsung Q60", "Samsung Electronics", "QA55Q60", null, "MediaRenderer"), openPorts = setOf(8008)))
        assertEquals(DeviceType.TV, tv.type); assertEquals("[TV] Samsung Q60", tv.name)
        val u = DeviceGuess.guess(Evidence("192.168.1.99"))
        assertEquals(DeviceType.UNKNOWN, u.type); assertEquals(Confidence.NONE, u.confidence); assertEquals("Thiết bị lạ", u.name)
        val ptr = DeviceGuess.guess(Evidence("192.168.1.44", ptrName = "Galaxy-A54.lan"))
        assertEquals(DeviceType.PHONE, ptr.type); assertEquals("Galaxy-A54", ptr.name)
    }

    @Test fun shortHpWordDoesNotMatchInsideOtherWords() {
        val g = DeviceGuess.guess(Evidence("192.168.1.50", mdnsName = "php-server.local"))
        assertFalse(g.type == DeviceType.PRINTER)
    }
}
