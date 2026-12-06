package dev.shizzi

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.thread

/** One page a guest asked for: who, what their browser said, and what their password did, if they typed one. */
data class GuestPage(
    val address: String,
    val userAgent: String,
    val language: String,
    /** The name their model is sold under, when the browser sent a model the table knows. */
    val modelName: String?,
    val outcome: PortalOutcome?,
)

/** One HTTP request as the portal reads it. Header names are lower case. */
data class PortalRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: String,
)

/**
 * Serves the sign-in page to guests on the hotspot. The datapath redirects
 * every guest's web request here, to the phone's own hotspot address, so each
 * connection arrives straight from the guest's device over Wi-Fi.
 *
 * Plain sockets on purpose: a few pages for a few guests need no web framework,
 * and nothing here is reachable from the internet.
 */
class PortalServer(
    private val port: Int,
    private val passwords: () -> PortalPasswords,
    private val onInternet: () -> Unit,
    /** The name a guest's device gave the hotspot, by its address; may be slow, asked only for the joke page. */
    private val guestName: (String) -> String? = { null },
    /** The Wi-Fi hardware address (MAC) of the guest's device, by its address. */
    private val guestMac: (String) -> String? = { null },
    /** The name a model code is sold under (SM-A546E → Galaxy A54 5G), when known. */
    private val modelName: (String) -> String? = { null },
    /** Called with each guest's address and what their password did, for the app's guest list. */
    private val onOutcome: (String, PortalOutcome) -> Unit = { _, _ -> },
    /** How the owner arranged the pages in the editor. */
    private val layout: () -> PortalLayout = { PortalLayout() },
    /** Where the pictures and videos on the pages are kept. */
    private val mediaDir: () -> File? = { null },
    /** A message the owner left for the guest at this address. */
    private val noteFor: (String) -> String? = { null },
    /** Every page a guest asks for, for the device log. */
    private val onPage: (GuestPage) -> Unit = {},
) {

    private var socket: ServerSocket? = null
    private var workers: ExecutorService? = null

    /** Tries per guest address, kept only while the server runs. */
    private val attempts = ConcurrentHashMap<String, Int>()

    val isRunning: Boolean get() = socket?.isClosed == false

    @Synchronized
    fun start() {
        if (isRunning) return
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(port), BACKLOG)
        val pool = Executors.newFixedThreadPool(MAX_WORKERS) { task ->
            Thread(task, "portal-worker").apply { isDaemon = true }
        }
        socket = server
        workers = pool
        thread(isDaemon = true, name = "portal-accept") { acceptLoop(server, pool) }
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        workers?.shutdownNow()
        workers = null
        attempts.clear()
    }

    private fun acceptLoop(server: ServerSocket, pool: ExecutorService) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (failure: IOException) {
                break
            }
            try {
                client.soTimeout = READ_TIMEOUT_MS
                pool.execute { serve(client) }
            } catch (failure: RejectedExecutionException) {
                runCatching { client.close() }
            } catch (failure: IOException) {
                runCatching { client.close() }
            }
        }
    }

    private fun serve(client: Socket) {
        client.use { connection ->
            val request = runCatching { readPortalRequest(BufferedInputStream(connection.getInputStream())) }
                .getOrNull()
                ?: return
            val address = connection.inetAddress?.hostAddress.orEmpty()
            val path = request.path.substringBefore('?')
            if ((request.method == "GET" || request.method == "HEAD") && path.startsWith(MEDIA_PATH)) {
                runCatching { sendMedia(path.removePrefix(MEDIA_PATH), request, connection.getOutputStream()) }
                return
            }
            // What each guest's browser sends, in the phone's own log (adb logcat -s shin-portal),
            // so what the pages show can be checked against it. Nothing leaves the phone.
            runCatching {
                Log.i(
                    LOG_TAG,
                    "${request.method} ${path.take(40)} from ${plainGuestAddress(address)} " +
                        "lang=${request.headers["accept-language"].orEmpty().take(40)} ua=${request.headers["user-agent"].orEmpty().take(300)}",
                )
            }
            val response = respond(request, address)
            runCatching {
                connection.getOutputStream().apply {
                    write(response)
                    flush()
                }
            }
        }
    }

    /**
     * Streams one of the pages' pictures or videos. Videos are asked for in
     * pieces (Range), which phones need to start playing and to seek, so a
     * 50 MB video never sits in memory whole.
     */
    internal fun sendMedia(name: String, request: PortalRequest, output: OutputStream) {
        val folder = mediaDir()
        val file = if (isPortalMediaName(name) && folder != null) File(folder, name) else null
        if (file == null || !file.isFile) {
            output.write(status("404 Not Found"))
            output.flush()
            return
        }
        val length = file.length()
        val range = parseByteRange(request.headers["range"], length)
        if (range != null && range.isEmpty()) {
            output.write(
                "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$length\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.ISO_8859_1),
            )
            output.flush()
            return
        }
        val start = range?.first ?: 0L
        val end = range?.last ?: (length - 1)
        val count = (end - start + 1).coerceAtLeast(0)
        val head = buildString {
            append(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: ${portalMediaType(name)}\r\n")
            append("Content-Length: $count\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (range != null) append("Content-Range: bytes $start-$end/$length\r\n")
            append("Cache-Control: max-age=600\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        if (request.method != "HEAD" && count > 0) {
            RandomAccessFile(file, "r").use { source ->
                source.seek(start)
                val buffer = ByteArray(MEDIA_CHUNK)
                var left = count
                while (left > 0) {
                    val read = source.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    left -= read
                }
            }
        }
        output.flush()
    }

    internal fun respond(request: PortalRequest, rawAddress: String): ByteArray {
        val address = plainGuestAddress(rawAddress)
        val path = request.path.substringBefore('?')
        val query = request.path.substringAfter('?', "")
        val choice = pageChoiceOf(query, request.headers["cookie"], request.headers["accept-language"])
        val language = choice.language
        val theme = choice.theme
        val cookies = rememberedChoice(query)
        val arranged = runCatching { layout() }.getOrDefault(PortalLayout())
        val note = runCatching { noteFor(address) }.getOrNull()
        val loginExtras = PortalPages.Extras(arranged.login, note = note)
        val jokeExtras = PortalPages.Extras(arranged.joke, note = note)
        val userAgent = request.headers["user-agent"].orEmpty()
        val sentModel = guestDeviceOf(userAgent).model
        val knownModel = sentModel.takeIf { it.isNotEmpty() }?.let { model -> runCatching { modelName(model) }.getOrNull() }

        if (request.method == "POST" && path == "/login") {
            val typed = formField(request.body, "p")
            val outcome = judgePassword(typed, passwords())
            runCatching { onOutcome(address, outcome) }
            runCatching { onPage(GuestPage(address, userAgent, request.headers["accept-language"].orEmpty(), knownModel, outcome)) }
            return when (outcome) {
                PortalOutcome.WRONG -> {
                    attempts.merge(address, 1) { previous, added -> previous + added }
                    html(PortalPages.login(language, isWrong = true, theme = theme, extras = loginExtras), cookies = cookies)
                }
                PortalOutcome.JOKE -> {
                    val tries = attempts.merge(address, 1) { previous, added -> previous + added } ?: 1
                    val now = Calendar.getInstance()
                    val device = guestDeviceOf(request.headers["user-agent"].orEmpty())
                    val visit = PortalPages.Visit(
                        address = address,
                        device = device,
                        attempts = tries,
                        hour = now.get(Calendar.HOUR_OF_DAY),
                        minute = now.get(Calendar.MINUTE),
                        name = guestNameOf(runCatching { guestName(address) }.getOrNull()),
                        mac = runCatching { guestMac(address) }.getOrNull()?.takeIf(::isMacAddress)?.lowercase(),
                        modelName = knownModel ?: device.model,
                    )
                    html(PortalPages.joke(language, visit, theme, jokeExtras), cookies = cookies)
                }
                PortalOutcome.INTERNET -> {
                    attempts.remove(address)
                    onInternet()
                    html(PortalPages.opened(language, theme), cookies = cookies)
                }
            }
        }

        if (request.method == "GET" || request.method == "HEAD") {
            if (path == "/favicon.ico") return status("404 Not Found")
            runCatching { onPage(GuestPage(address, userAgent, request.headers["accept-language"].orEmpty(), knownModel, null)) }
            return html(
                PortalPages.login(language, isWrong = false, theme = theme, extras = loginExtras),
                isHead = request.method == "HEAD",
                cookies = cookies,
            )
        }

        return status("405 Method Not Allowed")
    }

    companion object {
        const val PORT = 8080
        private const val BACKLOG = 32

        // Videos keep a worker busy while they stream, so leave room for pages.
        private const val MAX_WORKERS = 16
        private const val READ_TIMEOUT_MS = 10_000
        private const val MEDIA_PATH = "/media/"
        private const val LOG_TAG = "shin-portal"
        private const val MEDIA_CHUNK = 64 * 1024
    }
}

/**
 * The first byte range of a Range header ("bytes=0-", "bytes=100-199",
 * "bytes=-500"), clamped to the file. Null when there is no usable header, so
 * the whole file goes out; an empty range when it asks past the end (416).
 */
internal fun parseByteRange(header: String?, length: Long): LongRange? {
    val spec = header?.trim()?.takeIf { it.startsWith("bytes=") }?.removePrefix("bytes=")?.substringBefore(',')?.trim()
        ?: return null
    val dash = spec.indexOf('-')
    if (dash < 0) return null
    val from = spec.substring(0, dash).trim()
    val to = spec.substring(dash + 1).trim()
    return when {
        from.isEmpty() -> {
            val suffix = to.toLongOrNull() ?: return null
            if (suffix <= 0 || length == 0L) LongRange.EMPTY else (length - minOf(suffix, length))..(length - 1)
        }
        else -> {
            val start = from.toLongOrNull() ?: return null
            val end = if (to.isEmpty()) length - 1 else (to.toLongOrNull() ?: return null).coerceAtMost(length - 1)
            if (start >= length || start > end) LongRange.EMPTY else start..end
        }
    }
}

private const val MAX_HEAD_BYTES = 16 * 1024
private const val MAX_BODY_BYTES = 4 * 1024

/**
 * Reads one HTTP/1.x request: request line, headers up to the blank line, and a
 * small body. Null when it is malformed, too large, or the guest hung up.
 */
internal fun readPortalRequest(input: InputStream): PortalRequest? {
    val head = readHead(input) ?: return null
    val lines = head.split("\r\n")
    val requestLine = lines.first().split(' ')
    if (requestLine.size != 3 || !requestLine[2].startsWith("HTTP/1.")) return null

    val headers = lines.drop(1).mapNotNull { line ->
        val colon = line.indexOf(':')
        if (colon <= 0) null else line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
    }.toMap()

    val length = headers["content-length"]?.let { it.toIntOrNull() ?: return null } ?: 0
    if (length < 0 || length > MAX_BODY_BYTES) return null
    val body = ByteArray(length)
    var read = 0
    while (read < length) {
        val count = input.read(body, read, length - read)
        if (count < 0) return null
        read += count
    }
    return PortalRequest(requestLine[0], requestLine[1], headers, String(body, Charsets.UTF_8))
}

/** Bytes up to and without the blank line that ends the headers. */
private fun readHead(input: InputStream): String? {
    val buffer = ByteArrayOutputStream()
    var matched = 0
    while (buffer.size() < MAX_HEAD_BYTES) {
        val next = input.read()
        if (next < 0) return null
        buffer.write(next)
        matched = when {
            next == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
            next == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
            next == '\r'.code -> 1
            else -> 0
        }
        if (matched == 4) {
            val bytes = buffer.toByteArray()
            return String(bytes, 0, bytes.size - 4, Charsets.ISO_8859_1)
        }
    }
    return null
}

/** One field of an application/x-www-form-urlencoded body, empty when absent or unreadable. */
internal fun formField(body: String, name: String): String =
    body.split('&').firstNotNullOfOrNull { pair ->
        val key = pair.substringBefore('=')
        if (key != name) null else runCatching { URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8") }.getOrNull()
    }.orEmpty()

private fun html(page: String, isHead: Boolean = false, cookies: List<String> = emptyList()): ByteArray {
    val body = page.toByteArray(Charsets.UTF_8)
    val head = "HTTP/1.1 200 OK\r\n" +
        "Content-Type: text/html; charset=utf-8\r\n" +
        "Content-Length: ${body.size}\r\n" +
        "Cache-Control: no-store\r\n" +
        cookies.joinToString("") { cookie -> "Set-Cookie: $cookie\r\n" } +
        "Connection: close\r\n\r\n"
    return if (isHead) head.toByteArray(Charsets.ISO_8859_1) else head.toByteArray(Charsets.ISO_8859_1) + body
}

private fun status(line: String): ByteArray =
    ("HTTP/1.1 $line\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
