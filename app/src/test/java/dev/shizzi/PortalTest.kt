package dev.shizzi

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalPasswordTest {

    private val passwords = PortalPasswords(joke = "1234", internet = "esmail2026")

    @Test
    fun `the joke password shows the joke`() {
        assertEquals(PortalOutcome.JOKE, judgePassword("1234", passwords))
    }

    @Test
    fun `arabic-indic and persian digits count as the same password`() {
        assertEquals(PortalOutcome.JOKE, judgePassword("١٢٣٤", passwords))
        assertEquals(PortalOutcome.JOKE, judgePassword("۱۲۳۴", passwords))
    }

    @Test
    fun `spaces around the password are ignored`() {
        assertEquals(PortalOutcome.JOKE, judgePassword("  1234 ", passwords))
    }

    @Test
    fun `the internet password opens the internet`() {
        assertEquals(PortalOutcome.INTERNET, judgePassword("esmail2026", passwords))
    }

    @Test
    fun `anything else is wrong, including empty`() {
        assertEquals(PortalOutcome.WRONG, judgePassword("12345", passwords))
        assertEquals(PortalOutcome.WRONG, judgePassword("", passwords))
        assertEquals(PortalOutcome.WRONG, judgePassword("   ", passwords))
    }

    @Test
    fun `an empty internet password keeps the internet closed`() {
        val closed = PortalPasswords(joke = "1234", internet = "")
        assertEquals(PortalOutcome.WRONG, judgePassword("", closed))
        assertEquals(PortalOutcome.JOKE, judgePassword("1234", closed))
    }

    @Test
    fun `the internet wins when both passwords are the same`() {
        val same = PortalPasswords(joke = "0000", internet = "0000")
        assertEquals(PortalOutcome.INTERNET, judgePassword("0000", same))
    }
}

class PortalLanguageTest {

    @Test
    fun `picks the first of arabic or english the browser prefers`() {
        assertEquals(PortalLanguage.ARABIC, portalLanguageOf("ar-YE,ar;q=0.9,en;q=0.8"))
        assertEquals(PortalLanguage.ENGLISH, portalLanguageOf("en-US,en;q=0.9,ar;q=0.8"))
        assertEquals(PortalLanguage.ARABIC, portalLanguageOf("fr-FR,ar;q=0.7,en;q=0.5"))
    }

    @Test
    fun `falls back to arabic when neither is named`() {
        assertEquals(PortalLanguage.ARABIC, portalLanguageOf(null))
        assertEquals(PortalLanguage.ARABIC, portalLanguageOf("fr-FR"))
        assertEquals(PortalLanguage.ARABIC, portalLanguageOf(""))
    }

    @Test
    fun `does not mistake other languages that start with the same letters`() {
        assertEquals(PortalLanguage.ENGLISH, portalLanguageOf("arn,en"))
    }
}

class GuestDeviceTest {

    @Test
    fun `reads an android webview as the sign-in window sends it`() {
        val device = guestDeviceOf(
            "Mozilla/5.0 (Linux; Android 14; SM-A546E Build/UP1A.231005.007; wv) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/120.0.6099.230 Mobile Safari/537.36",
        )
        assertEquals(GuestSystem.ANDROID, device.system)
        assertEquals("14", device.systemVersion)
        assertEquals("SM-A546E", device.model)
        assertEquals(GuestBrowser.WEBVIEW, device.browser)
    }

    @Test
    fun `chrome's reduced user agent hides the model`() {
        val device = guestDeviceOf(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36",
        )
        assertEquals("", device.model)
        assertEquals("", device.systemVersion)
    }

    @Test
    fun `reads samsung internet before chrome`() {
        val device = guestDeviceOf(
            "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "SamsungBrowser/23.0 Chrome/115.0.0.0 Mobile Safari/537.36",
        )
        assertEquals(GuestBrowser.SAMSUNG, device.browser)
        assertEquals("SM-S918B", device.model)
    }

    @Test
    fun `reads an iphone`() {
        val device = guestDeviceOf(
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_2 like Mac OS X) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Version/17.2 Mobile/15E148 Safari/604.1",
        )
        assertEquals(GuestSystem.IPHONE, device.system)
        assertEquals("17", device.systemVersion)
        assertEquals(GuestBrowser.SAFARI, device.browser)
        assertEquals("", device.model)
    }

    @Test
    fun `an unreadable user agent gives nothing`() {
        val device = guestDeviceOf("")
        assertNull(device.system)
        assertNull(device.browser)
        assertNull(PortalPages.describeDevice(device, PortalLanguage.ARABIC))
    }

    @Test
    fun `a model that is not a plain name is dropped`() {
        val device = guestDeviceOf("Mozilla/5.0 (Linux; Android 14; <script>alert(1)</script>) Chrome/1")
        assertEquals("", device.model)
    }
}

class PortalPagesTest {

    private val androidChrome = GuestDevice(GuestSystem.ANDROID, "14", "SM-A546E", GuestBrowser.CHROME)

    @Test
    fun `describes the device in arabic and english`() {
        assertEquals("أندرويد 14 · كروم", PortalPages.describeDevice(androidChrome, PortalLanguage.ARABIC))
        assertEquals("Android 14 · Chrome", PortalPages.describeDevice(androidChrome, PortalLanguage.ENGLISH))
        val iphone = GuestDevice(GuestSystem.IPHONE, "17", "", GuestBrowser.SAFARI)
        assertEquals("آيفون · iOS 17 · سفاري", PortalPages.describeDevice(iphone, PortalLanguage.ARABIC))
    }

    @Test
    fun `writes the time in twelve hours with western digits`() {
        assertEquals("10:42 مساءً", PortalPages.formatTime(22, 42, PortalLanguage.ARABIC))
        assertEquals("9:05 صباحًا", PortalPages.formatTime(9, 5, PortalLanguage.ARABIC))
        assertEquals("12:00 مساءً", PortalPages.formatTime(12, 0, PortalLanguage.ARABIC))
        assertEquals("12:30 AM", PortalPages.formatTime(0, 30, PortalLanguage.ENGLISH))
    }

    @Test
    fun `counts attempts with arabic's forms`() {
        assertEquals("مرة واحدة", PortalPages.countAttempts(1, PortalLanguage.ARABIC))
        assertEquals("مرتان", PortalPages.countAttempts(2, PortalLanguage.ARABIC))
        assertEquals("3 مرات", PortalPages.countAttempts(3, PortalLanguage.ARABIC))
        assertEquals("10 مرات", PortalPages.countAttempts(10, PortalLanguage.ARABIC))
        assertEquals("11 مرة", PortalPages.countAttempts(11, PortalLanguage.ARABIC))
        assertEquals("1 time", PortalPages.countAttempts(1, PortalLanguage.ENGLISH))
        assertEquals("4 times", PortalPages.countAttempts(4, PortalLanguage.ENGLISH))
    }

    @Test
    fun `arabic pages are right to left and english left to right`() {
        assertTrue(PortalPages.login(PortalLanguage.ARABIC, isWrong = false).contains("""<html lang="ar" dir="rtl">"""))
        assertTrue(PortalPages.login(PortalLanguage.ENGLISH, isWrong = false).contains("""<html lang="en" dir="ltr">"""))
    }

    @Test
    fun `the wrong-password message shows only after a wrong password`() {
        assertFalse(PortalPages.login(PortalLanguage.ARABIC, isWrong = false).contains("غير صحيحة"))
        assertTrue(PortalPages.login(PortalLanguage.ARABIC, isWrong = true).contains("كلمة السر غير صحيحة"))
    }

    @Test
    fun `values on the joke page are isolated and escaped`() {
        val visit = PortalPages.Visit("192.168.43.20", androidChrome, attempts = 3, hour = 22, minute = 42)
        val page = PortalPages.joke(PortalLanguage.ARABIC, visit)

        assertTrue(page.contains("""<bdi class="value" dir="ltr">192.168.43.20</bdi>"""))
        assertTrue(page.contains("""<bdi class="value" dir="ltr">SM-A546E</bdi>"""))
        assertTrue(page.contains("""<bdi class="value" dir="rtl">10:42 مساءً</bdi>"""))
        assertTrue(page.contains("منك صدق تشتي نت مجاني؟"))
        assertEquals("&lt;b&gt;&amp;&quot;&#39;", PortalPages.escapeHtml("<b>&\"'"))
    }

    @Test
    fun `pages load nothing from outside`() {
        val visit = PortalPages.Visit("192.168.43.20", androidChrome, attempts = 1, hour = 1, minute = 1)
        val pages = listOf(
            PortalPages.login(PortalLanguage.ARABIC, isWrong = true),
            PortalPages.joke(PortalLanguage.ENGLISH, visit),
            PortalPages.opened(PortalLanguage.ARABIC),
        )
        for (page in pages) {
            assertFalse(page.contains("https://"))
            assertFalse(page.contains("<script src"))
            assertTrue(page.contains("prefers-color-scheme:dark"))
        }
    }
}

class PortalServerTest {

    private var opened = 0
    private val server = PortalServer(
        port = 0,
        passwords = { PortalPasswords(joke = "1234", internet = "secret") },
        onInternet = { opened++ },
    )

    private fun read(raw: String) = readPortalRequest(ByteArrayInputStream(raw.toByteArray(Charsets.UTF_8)))

    private fun post(password: String, language: String = "ar"): String {
        val body = "p=$password"
        val request = read(
            "POST /login HTTP/1.1\r\nHost: 192.168.43.1:8080\r\nAccept-Language: $language\r\n" +
                "User-Agent: Mozilla/5.0 (Linux; Android 14; SM-A546E) Chrome/120\r\n" +
                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: ${body.length}\r\n\r\n$body",
        )!!
        return String(server.respond(request, "192.168.43.20"), Charsets.UTF_8)
    }

    @Test
    fun `reads a request with headers and a form body`() {
        val request = read("POST /login HTTP/1.1\r\nHost: x\r\nContent-Length: 6\r\n\r\np=1234")!!
        assertEquals("POST", request.method)
        assertEquals("/login", request.path)
        assertEquals("x", request.headers["host"])
        assertEquals("1234", formField(request.body, "p"))
    }

    @Test
    fun `refuses malformed and oversized requests`() {
        assertNull(read("nonsense\r\n\r\n"))
        assertNull(read("GET / HTTP/1.1\r\nHost: x\r\n"))
        assertNull(read("POST /login HTTP/1.1\r\nContent-Length: 999999\r\n\r\n"))
        assertNull(read("POST /login HTTP/1.1\r\nContent-Length: ten\r\n\r\n"))
        assertNull(read("GET / HTTP/1.1\r\n" + "X-Pad: a\r\n".repeat(3000) + "\r\n"))
    }

    @Test
    fun `decodes the typed password, arabic digits included`() {
        assertEquals("١٢٣٤", formField("p=%D9%A1%D9%A2%D9%A3%D9%A4", "p"))
        assertEquals("a b", formField("x=1&p=a+b", "p"))
        assertEquals("", formField("p=%zz", "p"))
        assertEquals("", formField("q=1", "p"))
    }

    @Test
    fun `any page asked for gets the sign-in page`() {
        val request = read("GET /generate_204 HTTP/1.1\r\nHost: x\r\nAccept-Language: en\r\n\r\n")!!
        val response = String(server.respond(request, "192.168.43.20"), Charsets.UTF_8)
        assertTrue(response.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(response.contains("Sign in"))
    }

    @Test
    fun `the three outcomes`() {
        assertTrue(post("0000").contains("كلمة السر غير صحيحة"))
        assertTrue(post("1234").contains("نعرف من أنت"))
        assertEquals(0, opened)
        assertTrue(post("secret").contains("تم الاتصال"))
        assertEquals(1, opened)
    }

    @Test
    fun `the joke page counts this guest's tries`() {
        post("0000")
        post("9999")
        assertTrue(post("1234").contains("3 مرات"))
    }

    @Test
    fun `the page's buttons switch language and look and are remembered`() {
        val picked = read("GET /?lang=en&theme=dark HTTP/1.1\r\nHost: x\r\nAccept-Language: ar\r\n\r\n")!!
        val response = String(server.respond(picked, "192.168.43.20"), Charsets.UTF_8)
        assertTrue(response.contains("Set-Cookie: lang=en; Path=/"))
        assertTrue(response.contains("Set-Cookie: theme=dark; Path=/"))
        assertTrue(response.contains("""<html lang="en" dir="ltr" data-theme="dark">"""))

        val later = read("GET / HTTP/1.1\r\nHost: x\r\nAccept-Language: ar\r\nCookie: lang=en; theme=dark\r\n\r\n")!!
        val next = String(server.respond(later, "192.168.43.20"), Charsets.UTF_8)
        assertFalse(next.contains("Set-Cookie"))
        assertTrue(next.contains("""<html lang="en" dir="ltr" data-theme="dark">"""))
    }

    @Test
    fun `the joke page calls the guest by their device's name or model`() {
        val named = PortalServer(
            port = 0,
            passwords = { PortalPasswords(joke = "1234", internet = "") },
            onInternet = {},
            guestName = { address -> if (address == "172.21.10.57") "Galaxy-A54" else null },
            modelName = { model -> if (model == "SM-A546E") "Galaxy A54 5G" else null },
        )
        val body = "p=1234"
        val request = read(
            "POST /login HTTP/1.1\r\nHost: x\r\nAccept-Language: ar\r\n" +
                "User-Agent: Mozilla/5.0 (Linux; Android 14; SM-A546E) Chrome/120\r\n" +
                "Content-Length: ${body.length}\r\n\r\n$body",
        )!!
        val byName = String(named.respond(request, "::ffff:172.21.10.57"), Charsets.UTF_8)
        assertTrue(byName.contains("نعرف من أنت يا <bdi>Galaxy A54</bdi>"))

        val byModel = String(named.respond(request, "172.21.10.99"), Charsets.UTF_8)
        assertTrue(byModel.contains("نعرف من أنت يا صاحب <bdi>Galaxy A54 5G</bdi>"))
    }

    @Test
    fun `content length counts utf-8 bytes`() {
        val response = server.respond(read("GET / HTTP/1.1\r\nHost: x\r\n\r\n")!!, "192.168.43.20")
        val text = String(response, Charsets.UTF_8)
        val headerEnd = text.indexOf("\r\n\r\n")
        val declared = Regex("Content-Length: (\\d+)").find(text)!!.groupValues[1].toInt()
        val bodyBytes = response.size - text.substring(0, headerEnd + 4).toByteArray(Charsets.UTF_8).size
        assertEquals(declared, bodyBytes)
    }
}

class GuestCallTest {

    private val android = GuestDevice(GuestSystem.ANDROID, "14", "SM-A546E", GuestBrowser.CHROME)
    private val iphone = GuestDevice(GuestSystem.IPHONE, "17", "", GuestBrowser.SAFARI)
    private val windows = GuestDevice(GuestSystem.WINDOWS, "", "", GuestBrowser.EDGE)

    @Test
    fun `a device's own name is cleaned to call the guest by`() {
        assertEquals("Galaxy A54 5G", guestNameOf("Galaxy-A54-5G"))
        assertEquals("S10", guestNameOf("S10"))
        assertEquals("Ahmeds iPhone", guestNameOf("Ahmeds-iPhone"))
        assertEquals("my phone", guestNameOf("my__phone"))
    }

    @Test
    fun `names a device makes up by itself count as no name`() {
        assertNull(guestNameOf("DESKTOP-7H2K9LQ"))
        assertNull(guestNameOf("LAPTOP-AB12CD3"))
        assertNull(guestNameOf("android-1a2b3c4d5e6f"))
        assertNull(guestNameOf("iPhone"))
        assertNull(guestNameOf("iPad"))
        assertNull(guestNameOf("localhost"))
        assertNull(guestNameOf(null))
        assertNull(guestNameOf(""))
    }

    @Test
    fun `odd or long names are dropped`() {
        assertNull(guestNameOf("<script>"))
        assertNull(guestNameOf("-leading"))
        assertNull(guestNameOf("a".repeat(41)))
    }

    @Test
    fun `the name wins, then an apple device, then the model, else nothing`() {
        assertEquals(GuestCall.Name("S10"), guestCallOf("S10", android, "Galaxy A54 5G"))
        assertEquals(GuestCall.Apple(GuestSystem.IPHONE), guestCallOf(null, iphone, ""))
        assertEquals(GuestCall.Model("Galaxy A54 5G"), guestCallOf(null, android, "Galaxy A54 5G"))
        assertEquals(GuestCall.Nobody, guestCallOf(null, windows, ""))
    }

    @Test
    fun `the call reads right in both languages`() {
        val ar = PortalLanguage.ARABIC
        val en = PortalLanguage.ENGLISH
        assertEquals(" يا <bdi>S10</bdi>", PortalPages.callText(GuestCall.Name("S10"), ar))
        assertEquals(" يا صاحب الآيفون", PortalPages.callText(GuestCall.Apple(GuestSystem.IPHONE), ar))
        assertEquals(" يا صاحب <bdi>Galaxy A54 5G</bdi>", PortalPages.callText(GuestCall.Model("Galaxy A54 5G"), ar))
        assertEquals("", PortalPages.callText(GuestCall.Nobody, ar))
        assertEquals(", <bdi>S10</bdi>", PortalPages.callText(GuestCall.Name("S10"), en))
        assertEquals(", iPhone owner", PortalPages.callText(GuestCall.Apple(GuestSystem.IPHONE), en))
        assertEquals(", <bdi>Galaxy A54 5G</bdi> owner", PortalPages.callText(GuestCall.Model("Galaxy A54 5G"), en))
    }

    @Test
    fun `the joke page calls the guest and lists their device's name`() {
        val visit = PortalPages.Visit(
            "172.21.10.57", android, attempts = 1, hour = 22, minute = 42,
            name = "Ahmed", modelName = "Galaxy A54 5G",
        )
        val page = PortalPages.joke(PortalLanguage.ARABIC, visit)
        assertTrue(page.contains("نعرف من أنت يا <bdi>Ahmed</bdi>"))
        assertTrue(page.contains("""<span class="label">اسم جهازك</span><bdi class="value" dir="ltr">Ahmed</bdi>"""))
        assertTrue(page.contains("""<bdi class="value" dir="ltr">Galaxy A54 5G</bdi>"""))
    }
}

class DhcpHostnameTest {

    // The shape dumpsys network_stack prints on Android 15; addresses and names made up.
    private val log = """
        2026-12-05T14:57:38.159 - [swlan0.DHCP.Repository] Offering new generated lease clientId: 0102, hwAddr: 02:00:00:00:00:02, netAddr: 172.21.10.81/24, expTime: 17299102,hostname: Laptop-1
        2026-12-05T14:57:38.180 - [swlan0.DHCP] Transmitting DhcpAckPacket with lease clientId: 0102, hwAddr: 02:00:00:00:00:02, netAddr: 172.21.10.81/24, expTime: 17299124,hostname: Laptop-1
        2026-12-06T01:45:25.966 - [swlan0.DHCP] Transmitting DhcpAckPacket with lease clientId: 0103, hwAddr: 02:00:00:00:00:03, netAddr: 172.21.10.203/24, expTime: 56166910,hostname: S10
        2026-12-06T02:10:00.000 - [swlan0.DHCP] Transmitting DhcpAckPacket with lease clientId: 0104, hwAddr: 02:00:00:00:00:04, netAddr: 172.21.10.81/24, expTime: 56170000,hostname: null
    """.trimIndent()

    @Test
    fun `reads each address's newest name`() {
        val names = parseDhcpHostnames(log)
        assertEquals("S10", names["172.21.10.203"])
        assertNull(names["172.21.10.81"])
    }

    @Test
    fun `an empty log gives no names`() {
        assertTrue(parseDhcpHostnames("").isEmpty())
    }

    @Test
    fun `the socket's ipv4-mapped address is made plain`() {
        assertEquals("172.21.10.57", plainGuestAddress("::ffff:172.21.10.57"))
        assertEquals("172.21.10.57", plainGuestAddress("172.21.10.57"))
    }
}

class GuestListTest {

    @Test
    fun `reads the hotspot's neighbours, leaving out the ones the kernel gave up on`() {
        val output = """
            172.21.10.81 lladdr 02:00:00:00:00:02 REACHABLE
            fe80::1 lladdr 02:00:00:00:00:02 STALE
            172.21.10.203 lladdr 02:00:00:00:00:03 STALE
            172.21.10.9  FAILED
            172.21.10.57 lladdr 02:00:00:00:00:04 router DELAY
        """.trimIndent()
        assertEquals(listOf("172.21.10.81", "172.21.10.203", "172.21.10.57"), hotspotGuestAddresses(output))
    }

    @Test
    fun `each device carries its cleaned name, what its passwords did and its message`() {
        val rows = guestRows(
            present = listOf(
                HotspotDevice("172.21.10.81", "DESKTOP-7H2K9LQ", "02:00:00:00:00:02"),
                HotspotDevice("172.21.10.203", "Galaxy-S10", "02:00:00:00:00:03"),
                HotspotDevice("172.21.10.57", null, null),
            ),
            outcomes = mapOf("172.21.10.203" to (PortalOutcome.JOKE to 3)),
            notes = mapOf("172.21.10.57" to "hello"),
        )
        assertEquals(PortalGuestRow("172.21.10.81", null, mac = "02:00:00:00:00:02"), rows[0])
        assertEquals(PortalGuestRow("172.21.10.203", "Galaxy S10", PortalOutcome.JOKE, 3, "02:00:00:00:00:03"), rows[1])
        assertEquals(PortalGuestRow("172.21.10.57", null, note = "hello"), rows[2])
    }
}

class GuestAccuracyTest {

    @Test
    fun `names come from the lease of the device's own hardware address`() {
        val log = """
            [swlan0.DHCP] Transmitting DhcpAckPacket with lease clientId: 01, hwAddr: 02:00:00:00:00:0a, netAddr: 172.21.10.11/24, expTime: 100,hostname: iPhone-old
            [swlan0.DHCP] Transmitting DhcpAckPacket with lease clientId: 02, hwAddr: 02:00:00:00:00:0B, netAddr: 172.21.10.11/24, expTime: 200,hostname: null
            [swlan0.DHCP] Transmitting DhcpAckPacket with lease clientId: 03, hwAddr: 02:00:00:00:00:0c, netAddr: 172.21.10.12/24, expTime: 300,hostname: S10
        """.trimIndent()
        val byMac = parseDhcpNamesByMac(log)
        assertEquals("iPhone-old", byMac["02:00:00:00:00:0a"])
        assertNull(byMac["02:00:00:00:00:0b"])
        assertTrue(byMac.containsKey("02:00:00:00:00:0b"))
        assertEquals("S10", byMac["02:00:00:00:00:0c"])
    }

    @Test
    fun `chrome's frozen android version is left out, the sign-in window's real one kept`() {
        val chrome = guestDeviceOf("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36")
        assertEquals("", chrome.systemVersion)
        assertEquals("", chrome.model)
        assertEquals("أندرويد · كروم", PortalPages.describeDevice(chrome, PortalLanguage.ARABIC))

        val window = guestDeviceOf(
            "Mozilla/5.0 (Linux; Android 12; SM-G973F Build/SP1A.210812.016; wv) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/141.0.0.0 Mobile Safari/537.36",
        )
        assertEquals("12", window.systemVersion)
        assertEquals("SM-G973F", window.model)
        assertEquals("أندرويد 12 · نافذة تسجيل الدخول", PortalPages.describeDevice(window, PortalLanguage.ARABIC))
    }

    @Test
    fun `samsung internet's model loses its brand prefix`() {
        val device = guestDeviceOf("Mozilla/5.0 (Linux; Android 12; SAMSUNG SM-G973F) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/20.0 Chrome/106.0 Mobile Safari/537.36")
        assertEquals("SM-G973F", device.model)
        assertEquals("12", device.systemVersion)
    }

    @Test
    fun `ios 26 is read from safari's version, a frozen 18_6 alone is left out`() {
        val safari = guestDeviceOf("Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1")
        assertEquals("26", safari.systemVersion)
        val window = guestDeviceOf("Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148")
        assertEquals("", window.systemVersion)
        val older = guestDeviceOf("Mozilla/5.0 (iPhone; CPU iPhone OS 17_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Mobile/15E148 Safari/604.1")
        assertEquals("17", older.systemVersion)
    }
}

class PortalLayoutTest {

    private val text = PortalBlock("text000001", BlockKind.TEXT, text = "أهلين <b>\nسطر ثاني", size = TextSize.LARGE, isBold = true, color = BlockColor.RED)
    private val video = PortalBlock("video00001", BlockKind.VIDEO, media = "abc123def456.mp4", hasSound = true, loops = false)

    @Test
    fun `a new block goes under the sign-in header and at the top of the joke page`() {
        val layout = PortalLayout().adding(PortalPageKind.LOGIN, text).adding(PortalPageKind.JOKE, video)
        assertEquals(PortalPiece.Custom(text), layout.login[1])
        assertEquals(PortalPiece.Custom(video), layout.joke[0])
    }

    @Test
    fun `blocks move, parts that must stay cannot be removed, hidden ones come back in place`() {
        var layout = PortalLayout().adding(PortalPageKind.JOKE, video)
        layout = layout.moving(PortalPageKind.JOKE, 0, +2)
        assertEquals(PortalPiece.Custom(video), layout.joke[2])
        assertEquals(layout, layout.moving(PortalPageKind.JOKE, 0, -1))

        val alert = layout.joke.indexOf(PortalPiece.Builtin(BuiltinPart.JOKE_ALERT))
        assertEquals(layout, layout.removing(PortalPageKind.JOKE, alert))

        val cat = layout.joke.indexOf(PortalPiece.Builtin(BuiltinPart.JOKE_MEDIA))
        val hidden = layout.removing(PortalPageKind.JOKE, cat)
        assertEquals(listOf(BuiltinPart.JOKE_MEDIA), hidden.hiddenParts(PortalPageKind.JOKE))
        val back = hidden.restoring(PortalPageKind.JOKE, BuiltinPart.JOKE_MEDIA)
        assertTrue(back.hiddenParts(PortalPageKind.JOKE).isEmpty())
        assertEquals(PortalPiece.Builtin(BuiltinPart.JOKE_MEDIA), back.joke.first { it is PortalPiece.Builtin })
    }

    @Test
    fun `the layout survives its own file and bad files fall back`() {
        val layout = PortalLayout().adding(PortalPageKind.LOGIN, text).adding(PortalPageKind.JOKE, video)
        assertEquals(layout, portalLayoutOf(layout.toJson()))
        assertEquals(setOf("abc123def456.mp4", "abc123def456p.jpg"), layout.mediaInUse())
        assertEquals(PortalLayout(), portalLayoutOf("not json"))
        assertEquals(PortalLayout(), portalLayoutOf(null))
        val broken = """{"login":[{"kind":"IMAGE","media":"../../etc/passwd"}],"joke":[]}"""
        val repaired = portalLayoutOf(broken)
        assertTrue(repaired.login.none { it is PortalPiece.Custom })
        assertTrue(PortalPiece.Builtin(BuiltinPart.JOKE_ALERT) in repaired.joke)
    }

    @Test
    fun `blocks are drawn escaped, with their own look`() {
        val html = PortalPages.blockHtml(text, PortalLanguage.ARABIC, "/media/")
        assertEquals("""<p class="blk txt s-l b c-red" dir="auto">أهلين &lt;b&gt;<br>سطر ثاني</p>""", html)
        val clip = PortalPages.blockHtml(video, PortalLanguage.ARABIC, "/media/")
        assertTrue(clip.contains("""src="/media/abc123def456.mp4""""))
        assertTrue(clip.contains("""data-sound="1""""))
        assertFalse(clip.contains(" loop"))
        assertTrue(clip.contains("اضغط للصوت"))
        assertTrue(clip.contains("""poster="/media/abc123def456p.jpg""""))
        val still = PortalPages.blockHtml(video, PortalLanguage.ARABIC, "file:///m/", isPreview = true)
        assertFalse(still.contains("<video"))
        assertTrue(still.contains("""src="file:///m/abc123def456p.jpg""""))
        assertEquals(setOf("abc123def456.mp4", "abc123def456p.jpg"), PortalLayout().adding(PortalPageKind.JOKE, video).mediaInUse())
        assertEquals("", PortalPages.blockHtml(video.copy(media = "../x.mp4"), PortalLanguage.ARABIC, "/media/"))
    }

    @Test
    fun `the pages draw the owner's blocks where he put them, and a guest's message on top`() {
        val layout = PortalLayout().adding(PortalPageKind.LOGIN, text)
        val page = PortalPages.login(
            PortalLanguage.ARABIC,
            isWrong = false,
            extras = PortalPages.Extras(layout.login, note = "تعال"),
        )
        val header = page.indexOf("""<header class="hero">""")
        val block = page.indexOf("أهلين")
        val card = page.indexOf("""<main class="card">""")
        assertTrue(header in 0 until block && block < card)
        assertTrue(page.indexOf("""<div class="note"""") in 0 until header)
        assertTrue(page.contains("data-swap"))
    }
}

class PortalMediaTest {

    @Test
    fun `byte ranges as phones ask for them`() {
        assertEquals(0L..999L, parseByteRange("bytes=0-", 1000))
        assertEquals(100L..199L, parseByteRange("bytes=100-199", 1000))
        assertEquals(500L..999L, parseByteRange("bytes=-500", 1000))
        assertEquals(900L..999L, parseByteRange("bytes=900-5000", 1000))
        assertTrue(parseByteRange("bytes=1000-", 1000)!!.isEmpty())
        assertNull(parseByteRange(null, 1000))
        assertNull(parseByteRange("items=0-1", 1000))
    }

    @Test
    fun `media is streamed whole or in part, and only from the media folder`() {
        val folder = java.nio.file.Files.createTempDirectory("portal-media").toFile()
        java.io.File(folder, "abc123def456.mp4").writeBytes(ByteArray(1000) { (it % 256).toByte() })
        val server = PortalServer(
            port = 0,
            passwords = { PortalPasswords("1234", "") },
            onInternet = {},
            mediaDir = { folder },
        )
        fun fetch(path: String, range: String? = null): ByteArray {
            val head = "GET /media/$path HTTP/1.1\r\nHost: x\r\n" + (range?.let { "Range: $it\r\n" } ?: "") + "\r\n"
            val request = readPortalRequest(ByteArrayInputStream(head.toByteArray()))!!
            val out = java.io.ByteArrayOutputStream()
            server.sendMedia(path, request, out)
            return out.toByteArray()
        }

        val whole = String(fetch("abc123def456.mp4"), Charsets.ISO_8859_1)
        assertTrue(whole.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(whole.contains("Content-Type: video/mp4"))
        assertTrue(whole.contains("Content-Length: 1000\r\n"))

        val part = String(fetch("abc123def456.mp4", "bytes=10-19"), Charsets.ISO_8859_1)
        assertTrue(part.startsWith("HTTP/1.1 206 Partial Content\r\n"))
        assertTrue(part.contains("Content-Range: bytes 10-19/1000"))
        assertEquals(10, part.substringAfter("\r\n\r\n").length)

        assertTrue(String(fetch("../secret.mp4"), Charsets.ISO_8859_1).startsWith("HTTP/1.1 404"))
        assertTrue(String(fetch("abc123def456.mp4", "bytes=5000-"), Charsets.ISO_8859_1).startsWith("HTTP/1.1 416"))
        folder.deleteRecursively()
    }
}

class DeviceNamesTest {

    private val table = "SM-A546E\tGalaxy A54 5G\nSM-A546E\tsomething later\nbroken line\n2201117TG\tRedmi Note 11\n"

    private val names = DeviceNames { table.byteInputStream() }

    @Test
    fun `finds the name a model is sold under, ignoring case`() {
        assertEquals("Galaxy A54 5G", names.nameOf("SM-A546E"))
        assertEquals("Galaxy A54 5G", names.nameOf("sm-a546e"))
        assertEquals("Redmi Note 11", names.nameOf("2201117TG"))
    }

    @Test
    fun `unknown models and a missing table give nothing`() {
        assertNull(names.nameOf("SM-X000"))
        assertNull(names.nameOf(""))
        assertNull(DeviceNames { null }.nameOf("SM-A546E"))
    }
}

class PageChoiceTest {

    @Test
    fun `the link wins, then the cookie, then the phone`() {
        assertEquals(PageChoice(PortalLanguage.ENGLISH, PortalTheme.DARK), pageChoiceOf("lang=en&theme=dark", "lang=ar; theme=light", "ar"))
        assertEquals(PageChoice(PortalLanguage.ENGLISH, PortalTheme.LIGHT), pageChoiceOf("", "theme=light; lang=en", "ar"))
        assertEquals(PageChoice(PortalLanguage.ARABIC, null), pageChoiceOf("", null, "ar-YE,ar;q=0.9"))
    }

    @Test
    fun `values it does not know are ignored`() {
        assertEquals(PageChoice(PortalLanguage.ARABIC, null), pageChoiceOf("lang=fr&theme=pink", "lang=xx", "ar"))
        assertEquals(PageChoice(PortalLanguage.ENGLISH, null), pageChoiceOf("lang=fr", "lang=en", "ar"))
    }

    @Test
    fun `only a pick in the link is remembered`() {
        assertEquals(
            listOf("lang=en; Path=/; Max-Age=31536000; SameSite=Lax", "theme=dark; Path=/; Max-Age=31536000; SameSite=Lax"),
            rememberedChoice("lang=en&theme=dark"),
        )
        assertTrue(rememberedChoice("").isEmpty())
        assertTrue(rememberedChoice("lang=fr").isEmpty())
    }

    @Test
    fun `the sign-in page offers the other language and both looks`() {
        val arabic = PortalPages.login(PortalLanguage.ARABIC, isWrong = false)
        assertTrue(arabic.contains("""href="/?lang=en" lang="en""""))
        assertTrue(arabic.contains("""href="/?lang=ar&amp;theme=dark""""))
        assertTrue(arabic.contains("""href="/?lang=ar&amp;theme=light""""))
        assertTrue(arabic.contains("""action="/login?lang=ar""""))

        val english = PortalPages.login(PortalLanguage.ENGLISH, isWrong = false, theme = PortalTheme.DARK)
        assertTrue(english.contains("""<html lang="en" dir="ltr" data-theme="dark">"""))
        assertTrue(english.contains("""href="/?lang=ar&amp;theme=dark" lang="ar""""))
        assertTrue(english.contains("""action="/login?lang=en&amp;theme=dark""""))
    }
}

class PortalAddressTest {

    @Test
    fun `finds the hotspot's private address`() {
        val output = """
            25: swlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 qdisc mq state UP group default qlen 1000
                link/ether 9a:bc:de:f0:12:34 brd ff:ff:ff:ff:ff:ff
                inet 192.168.43.1/24 brd 192.168.43.255 scope global swlan0
                   valid_lft forever preferred_lft forever
                inet6 fe80::98bc:deff:fef0:1234/64 scope link
        """.trimIndent()
        assertEquals("192.168.43.1", parseHotspotAddress(output))
    }

    @Test
    fun `ignores public and malformed addresses`() {
        assertNull(parseHotspotAddress("inet 8.8.8.8/24 scope global"))
        assertNull(parseHotspotAddress("inet 999.1.1.1/24"))
        assertNull(parseHotspotAddress(""))
        assertTrue(isPrivateIpv4("10.0.0.1"))
        assertTrue(isPrivateIpv4("172.20.10.1"))
        assertFalse(isPrivateIpv4("172.32.0.1"))
    }
}

class ConnectionAlertTextTest {

    @Test
    fun `arabic uses its forms for one, two, a few and many`() {
        val text = ConnectionAlertText.of(isArabic = true)
        assertEquals("جهاز جديد اتصل بالشبكة", text.joined(1))
        assertEquals("جهازان جديدان اتصلا بالشبكة", text.joined(2))
        assertEquals("اتصلت 3 أجهزة جديدة بالشبكة", text.joined(3))
        assertEquals("اتصل 11 جهازًا جديدًا بالشبكة", text.joined(11))
        assertEquals("عدد المتصلين الآن: 4", text.total(4))
    }

    @Test
    fun `arrivals by name, arabic starting with an arabic word`() {
        val arabic = ConnectionAlertText.of(isArabic = true)
        assertEquals("اتصل جهاز S10 بالشبكة", arabic.joinedNamed(listOf("S10")))
        assertEquals("اتصل بالشبكة: S10، Galaxy A54", arabic.joinedNamed(listOf("S10", "Galaxy A54")))
        val english = ConnectionAlertText.of(isArabic = false)
        assertEquals("S10 joined the network", english.joinedNamed(listOf("S10")))
    }

    @Test
    fun `english reads naturally`() {
        val text = ConnectionAlertText.of(isArabic = false)
        assertEquals("A new device joined the network", text.joined(1))
        assertEquals("2 new devices joined the network", text.joined(2))
    }
}

class VisitorLogTest {

    private val android = "Mozilla/5.0 (Linux; Android 12; SM-G973F Build/SP1A.210812.016; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/141.0 Mobile Safari/537.36"

    @Test
    fun `a device is keyed by its hardware address, else by its ip`() {
        assertEquals("mac:7e:27:ae:03:65:f4", visitorKey("7E:27:AE:03:65:F4", "172.21.10.5"))
        assertEquals("ip:172.21.10.5", visitorKey(null, "172.21.10.5"))
    }

    @Test
    fun `sightings count separate visits and keep every address`() {
        val device = HotspotDevice("172.21.10.5", "Galaxy-S10", "02:00:00:00:00:05")
        val first = VisitorRecord("mac:02:00:00:00:00:05").seenOnHotspot(device, now = 1_000)
        val soon = first.seenOnHotspot(device.copy(address = "172.21.10.9"), now = 61_000)
        val later = soon.seenOnHotspot(device, now = 61_000 + 11 * 60_000)
        assertEquals(1, soon.visits)
        assertEquals(2, later.visits)
        assertEquals(1_000, later.firstSeen)
        assertEquals(listOf("172.21.10.5", "172.21.10.9"), soon.addresses)
        assertEquals("Galaxy-S10", later.hostname)
    }

    @Test
    fun `pages fill in the device and what its passwords did`() {
        val record = VisitorRecord("ip:172.21.10.5")
            .sawPage("172.21.10.5", android, "ar-YE,ar", "Galaxy S10", null, now = 1)
            .sawPage("172.21.10.5", android, "ar-YE,ar", "Galaxy S10", PortalOutcome.WRONG, now = 2)
            .sawPage("172.21.10.5", android, "ar-YE,ar", "Galaxy S10", PortalOutcome.JOKE, now = 3)
            .sawPage("172.21.10.5", "CaptiveNetworkSupport-1 wispr", "", null, null, now = 4)
        assertEquals("ANDROID", record.system)
        assertEquals("12", record.systemVersion)
        assertEquals("SM-G973F", record.model)
        assertEquals("Galaxy S10", record.modelName)
        assertEquals("WEBVIEW", record.browser)
        assertEquals(1, record.wrongTries)
        assertEquals(1, record.jokeViews)
        assertEquals(4, record.pageViews)
        assertEquals(2, record.userAgents.size)
    }

    @Test
    fun `the log survives its own file`() {
        val record = VisitorRecord("mac:02:00:00:00:00:05", mac = "02:00:00:00:00:05", hostname = "S10")
            .sawPage("172.21.10.5", android, "ar", "Galaxy S10", PortalOutcome.INTERNET, now = 5)
        assertEquals(listOf(record), visitorRecordsOf(visitorRecordsToJson(listOf(record))))
        assertTrue(visitorRecordsOf("broken").isEmpty())
    }

    @Test
    fun `the joke page shows the device's physical address`() {
        val device = GuestDevice(GuestSystem.ANDROID, "12", "SM-G973F", GuestBrowser.WEBVIEW)
        val visit = PortalPages.Visit("172.21.10.5", device, attempts = 1, hour = 9, minute = 0, mac = "7e:27:ae:03:65:f4")
        val page = PortalPages.joke(PortalLanguage.ARABIC, visit)
        assertTrue(page.contains("""<span class="label">العنوان الفعلي (MAC)</span><bdi class="value" dir="ltr">7e:27:ae:03:65:f4</bdi>"""))
        assertTrue(isMacAddress("7E:27:AE:03:65:F4"))
        assertFalse(isMacAddress("7e:27:ae"))
    }
}
