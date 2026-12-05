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
        assertEquals(GuestBrowser.CHROME, device.browser)
    }

    @Test
    fun `chrome's reduced user agent hides the model`() {
        val device = guestDeviceOf(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36",
        )
        assertEquals("", device.model)
        assertEquals("10", device.systemVersion)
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
            assertFalse(page.contains("<script"))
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
    fun `content length counts utf-8 bytes`() {
        val response = server.respond(read("GET / HTTP/1.1\r\nHost: x\r\n\r\n")!!, "192.168.43.20")
        val text = String(response, Charsets.UTF_8)
        val headerEnd = text.indexOf("\r\n\r\n")
        val declared = Regex("Content-Length: (\\d+)").find(text)!!.groupValues[1].toInt()
        val bodyBytes = response.size - text.substring(0, headerEnd + 4).toByteArray(Charsets.UTF_8).size
        assertEquals(declared, bodyBytes)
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
    fun `english reads naturally`() {
        val text = ConnectionAlertText.of(isArabic = false)
        assertEquals("A new device joined the network", text.joined(1))
        assertEquals("2 new devices joined the network", text.joined(2))
    }
}
