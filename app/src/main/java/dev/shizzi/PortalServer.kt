package dev.shizzi

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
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
            val response = respond(request, address)
            runCatching {
                connection.getOutputStream().apply {
                    write(response)
                    flush()
                }
            }
        }
    }

    internal fun respond(request: PortalRequest, address: String): ByteArray {
        val language = portalLanguageOf(request.headers["accept-language"])

        if (request.method == "POST" && request.path.substringBefore('?') == "/login") {
            val typed = formField(request.body, "p")
            return when (judgePassword(typed, passwords())) {
                PortalOutcome.WRONG -> {
                    attempts.merge(address, 1) { previous, added -> previous + added }
                    html(PortalPages.login(language, isWrong = true))
                }
                PortalOutcome.JOKE -> {
                    val tries = attempts.merge(address, 1) { previous, added -> previous + added } ?: 1
                    val now = Calendar.getInstance()
                    val visit = PortalPages.Visit(
                        address = address,
                        device = guestDeviceOf(request.headers["user-agent"].orEmpty()),
                        attempts = tries,
                        hour = now.get(Calendar.HOUR_OF_DAY),
                        minute = now.get(Calendar.MINUTE),
                    )
                    html(PortalPages.joke(language, visit))
                }
                PortalOutcome.INTERNET -> {
                    attempts.remove(address)
                    onInternet()
                    html(PortalPages.opened(language))
                }
            }
        }

        if (request.method == "GET" || request.method == "HEAD") {
            if (request.path == "/favicon.ico") return status("404 Not Found")
            return html(PortalPages.login(language, isWrong = false), isHead = request.method == "HEAD")
        }

        return status("405 Method Not Allowed")
    }

    companion object {
        const val PORT = 8080
        private const val BACKLOG = 32
        private const val MAX_WORKERS = 8
        private const val READ_TIMEOUT_MS = 10_000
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

private fun html(page: String, isHead: Boolean = false): ByteArray {
    val body = page.toByteArray(Charsets.UTF_8)
    val head = "HTTP/1.1 200 OK\r\n" +
        "Content-Type: text/html; charset=utf-8\r\n" +
        "Content-Length: ${body.size}\r\n" +
        "Cache-Control: no-store\r\n" +
        "Connection: close\r\n\r\n"
    return if (isHead) head.toByteArray(Charsets.ISO_8859_1) else head.toByteArray(Charsets.ISO_8859_1) + body
}

private fun status(line: String): ByteArray =
    ("HTTP/1.1 $line\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
