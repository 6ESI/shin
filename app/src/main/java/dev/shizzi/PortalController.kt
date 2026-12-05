package dev.shizzi

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Runs the portal alongside a session: the sign-in server, the datapath's mode,
 * and the alert when a device joins. The session service feeds it every status
 * reading; it starts with the first connected reading and stops with the session.
 */
class PortalController(
    context: Context,
    private val scope: CoroutineScope,
    private val controller: TetherClient,
    private val settingsStore: () -> SettingsStore,
) {

    private val alerts = ConnectionAlerts(context)
    private val deviceNames = DeviceNames.fromAssets(context)

    @Volatile
    private var mode = MODE_PORTAL

    @Volatile
    private var passwords = PortalPasswords(DEFAULT_JOKE_PASSWORD, internet = "")

    private var server: PortalServer? = null
    private var passwordWatch: Job? = null
    private var lastPush = 0L
    private var lastClientCount = 0

    /** One status reading from the session. */
    @Synchronized
    fun onStatus(isConnected: Boolean, clientCount: Int) {
        if (!isConnected) {
            stop()
            return
        }
        ensureServer()
        announceArrivals(clientCount)

        val now = SystemClock.elapsedRealtime()
        if (lastPush == 0L || now - lastPush >= PUSH_INTERVAL_MS) {
            lastPush = now
            push()
        }
    }

    /** Ends the portal with the session. The next session starts closed again. */
    @Synchronized
    fun stop() {
        server?.stop()
        server = null
        passwordWatch?.cancel()
        passwordWatch = null
        mode = MODE_PORTAL
        lastPush = 0L
        lastClientCount = 0
    }

    private fun ensureServer() {
        if (server?.isRunning == true) return

        if (passwordWatch == null) {
            passwordWatch = scope.launch {
                settingsStore().settings.collect { settings ->
                    passwords = PortalPasswords(settings.jokePassword, settings.internetPassword)
                }
            }
        }

        val started = PortalServer(
            PortalServer.PORT,
            passwords = { passwords },
            onInternet = ::openInternet,
            guestName = ::guestNameAt,
            modelName = deviceNames::nameOf,
        )
        runCatching { started.start() }
            .onSuccess { server = started }
            .onFailure { failure -> SessionLog.error("portal: could not serve on port ${PortalServer.PORT}: ${failure.message}") }
    }

    private fun announceArrivals(clientCount: Int) {
        val joined = clientCount - lastClientCount
        lastClientCount = clientCount
        if (joined > 0) alerts.announce(joined, clientCount)
    }

    /**
     * The name the device at [address] gave the hotspot. Runs on a portal
     * worker thread, so it may wait for the helper, but never long: the joke
     * page is drawn without a name rather than late.
     */
    private fun guestNameAt(address: String): String? =
        runCatching { runBlocking { withTimeout(NAME_TIMEOUT_MS) { controller.guestNames() } }[address] }
            .onFailure { failure -> SessionLog.warn("portal: could not read device names: ${failure.message}") }
            .getOrNull()

    /** A guest typed the internet password: open it for everyone on the hotspot. */
    private fun openInternet() {
        mode = MODE_INTERNET
        SessionLog.info("portal: internet password entered, opening the internet")
        push()
    }

    /**
     * Sends the mode and asks the helper to point the redirect at the hotspot's
     * address again. Repeated on a timer because the hotspot gets a new address
     * whenever it restarts, and a restarted helper starts closed.
     */
    private fun push() {
        val wanted = mode
        scope.launch {
            runCatching { controller.setPortal(wanted, PortalServer.PORT) }
                .onFailure { failure -> SessionLog.warn("portal: could not update the helper: ${failure.message}") }
        }
    }

    companion object {
        /** The datapath's modes; they match ModeInternet and ModePortal in Go. */
        const val MODE_INTERNET = 0
        const val MODE_PORTAL = 1

        private const val PUSH_INTERVAL_MS = 5_000L
        private const val NAME_TIMEOUT_MS = 2_000L
    }
}
