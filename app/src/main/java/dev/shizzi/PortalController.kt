package dev.shizzi

import android.content.Context
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
) : PortalActions {

    private val alerts = ConnectionAlerts(context)
    private val deviceNames = DeviceNames.fromAssets(context)

    init {
        PortalLayoutStore.load(context)
        VisitorLog.load(context)
    }

    /** Messages the owner left for guests, by address; kept only while the session runs. */
    private val notes = ConcurrentHashMap<String, String>()

    @Volatile
    private var mode = MODE_PORTAL

    @Volatile
    private var passwords = PortalPasswords(DEFAULT_JOKE_PASSWORD, internet = "")

    private var server: PortalServer? = null
    private var passwordWatch: Job? = null
    private var lastPush = 0L
    private var lastClientCount = 0

    /** What each guest's last password did and how many tries that were not the internet one, by address. */
    private val outcomes = ConcurrentHashMap<String, Pair<PortalOutcome, Int>>()

    /** The devices on the hotspot at the last reading, with the names they gave. */
    @Volatile
    private var present: List<HotspotDevice> = emptyList()
    private var guestRead: Job? = null
    private var lastGuestRead = 0L
    private var lastListedCount = -1

    /** Arrivals not yet announced, while the alert waits a moment for their names. */
    private var pendingJoined = 0
    private var pendingTotal = 0
    private var alertJob: Job? = null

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
        if (clientCount != lastListedCount || now - lastGuestRead >= GUEST_REFRESH_MS) {
            lastListedCount = clientCount
            lastGuestRead = now
            refreshGuests()
        }
    }

    /** Ends the portal with the session. The next session starts closed again. */
    @Synchronized
    fun stop() {
        server?.stop()
        server = null
        passwordWatch?.cancel()
        passwordWatch = null
        guestRead?.cancel()
        guestRead = null
        alertJob?.cancel()
        alertJob = null
        pendingJoined = 0
        pendingTotal = 0
        mode = MODE_PORTAL
        lastPush = 0L
        lastClientCount = 0
        lastGuestRead = 0L
        lastListedCount = -1
        outcomes.clear()
        notes.clear()
        present = emptyList()
        PortalBoard.reset()
        VisitorLog.flush()
    }

    /** The owner closed the internet from the app: every guest is back on the sign-in page. */
    @Synchronized
    override fun closeInternet() {
        if (mode == MODE_PORTAL) return
        mode = MODE_PORTAL
        SessionLog.info("portal: internet closed from the app")
        PortalBoard.update { board -> board.copy(isInternetOpen = false) }
        push()
    }

    private fun refreshGuests() {
        if (guestRead?.isActive == true) return
        guestRead = scope.launch {
            runCatching { controller.guests() }
                .onSuccess { found ->
                    present = found
                    publishGuests()
                    VisitorLog.seen(found)
                }
                .onFailure { failure -> SessionLog.warn("portal: could not list the hotspot's devices: ${failure.message}") }
        }
    }

    /** One page a guest asked for, into the device log, under its hardware address when known. */
    private fun recordPage(page: GuestPage) {
        val mac = present.firstOrNull { device -> device.address == page.address }?.mac
        VisitorLog.page(page.address, mac, page.userAgent, page.language, page.modelName, page.outcome)
    }

    private fun recordOutcome(address: String, outcome: PortalOutcome) {
        outcomes.compute(address) { _, earlier ->
            val tries = (earlier?.second ?: 0) + if (outcome == PortalOutcome.INTERNET) 0 else 1
            outcome to tries
        }
        publishGuests()
    }

    private fun publishGuests() {
        PortalBoard.update { board -> board.copy(guests = guestRows(present, outcomes, notes)) }
    }

    /** Shown at the top of that guest's sign-in and joke pages until removed or the session ends. */
    override fun sendNote(address: String, text: String?) {
        val message = text?.trim()?.take(MAX_NOTE_LENGTH)
        if (message.isNullOrEmpty()) notes.remove(address) else notes[address] = message
        SessionLog.info("portal: ${if (message.isNullOrEmpty()) "removed the" else "left a"} message for a guest")
        publishGuests()
    }

    override fun block(mac: String, blocked: Boolean) {
        scope.launch {
            runCatching { controller.setClientBlocked(mac, blocked) }
                .onSuccess { info ->
                    PortalBoard.update { board -> board.copy(hotspot = info) }
                    PortalBoard.notify(isSuccess = true, detail = mac)
                    refreshGuests()
                }
                .onFailure { failure ->
                    SessionLog.warn("hotspot: could not ${if (blocked) "block" else "unblock"} a device: ${failure.message}")
                    PortalBoard.notify(isSuccess = false, detail = failure.message.orEmpty())
                }
        }
    }

    override fun rename(ssid: String) {
        scope.launch {
            runCatching { controller.setHotspotName(ssid) }
                .onSuccess { info ->
                    PortalBoard.update { board -> board.copy(hotspot = info) }
                    PortalBoard.notify(isSuccess = true, detail = info.ssid.orEmpty())
                }
                .onFailure { failure ->
                    SessionLog.warn("hotspot: could not rename: ${failure.message}")
                    PortalBoard.notify(isSuccess = false, detail = failure.message.orEmpty())
                }
        }
    }

    override fun refreshHotspot() {
        scope.launch {
            runCatching { controller.hotspotInfo() }
                .onSuccess { info -> PortalBoard.update { board -> board.copy(hotspot = info) } }
                .onFailure { failure -> SessionLog.warn("hotspot: could not read its settings: ${failure.message}") }
        }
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
            guestMac = ::guestMacAt,
            modelName = deviceNames::nameOf,
            onOutcome = ::recordOutcome,
            layout = { PortalLayoutStore.layout.value },
            mediaDir = PortalLayoutStore::mediaDir,
            noteFor = { address -> notes[address] },
            onPage = ::recordPage,
        )
        runCatching { started.start() }
            .onSuccess {
                server = started
                PortalBoard.actions = this
                PortalBoard.update { board -> board.copy(isRunning = true, isInternetOpen = mode == MODE_INTERNET) }
                refreshHotspot()
            }
            .onFailure { failure -> SessionLog.error("portal: could not serve on port ${PortalServer.PORT}: ${failure.message}") }
    }

    private fun announceArrivals(clientCount: Int) {
        val joined = clientCount - lastClientCount
        lastClientCount = clientCount
        if (joined <= 0) return
        pendingJoined += joined
        pendingTotal = clientCount
        announcePending()
    }

    /**
     * Announces arrivals by name when it can. A device is counted the moment it
     * joins the Wi-Fi but gives its name a moment later, when it asks for an
     * address, so the alert looks a few times before it goes out, with the
     * names it found or with just the count.
     */
    private fun announcePending() {
        if (alertJob?.isActive == true) return
        val before = present.map { (address, _) -> address }.toSet()
        alertJob = scope.launch {
            var names: List<String> = emptyList()
            for (attempt in 0 until NAME_ATTEMPTS) {
                if (attempt > 0) delay(NAME_RETRY_MS)
                val found = runCatching { controller.guests() }.getOrNull() ?: continue
                present = found
                publishGuests()
                val newcomers = found.filter { (address, _) -> address !in before }
                names = newcomers.mapNotNull { (_, hostname) -> guestNameOf(hostname) }
                if (newcomers.isNotEmpty() && names.size == newcomers.size) break
            }
            val (joined, total) = synchronized(this@PortalController) {
                val counts = pendingJoined to pendingTotal
                pendingJoined = 0
                counts
            }
            if (joined > 0) alerts.announce(joined, total, names)
        }
    }

    /**
     * The name the device at [address] gave the hotspot. Runs on a portal
     * worker thread, so it may wait for the helper, but never long: the joke
     * page is drawn without a name rather than late.
     */
    private fun guestNameAt(address: String): String? = deviceAt(address)?.hostname

    /** The Wi-Fi hardware address of the device at [address], for the joke page. */
    private fun guestMacAt(address: String): String? = deviceAt(address)?.mac

    /**
     * The device at [address] as the hotspot lists it: from the last reading,
     * or asked again (briefly) when it is not in it yet, such as a guest who
     * joined seconds ago. Name and hardware address come from the same reading,
     * so they always belong to the same device.
     */
    private fun deviceAt(address: String): HotspotDevice? {
        present.firstOrNull { device -> device.address == address }?.let { return it }
        return runCatching { runBlocking { withTimeout(NAME_TIMEOUT_MS) { controller.guests() } } }
            .onSuccess { found -> present = found }
            .onFailure { failure -> SessionLog.warn("portal: could not read the hotspot's devices: ${failure.message}") }
            .getOrNull()
            ?.firstOrNull { device -> device.address == address }
    }

    /** A guest typed the internet password: open it for everyone on the hotspot. */
    private fun openInternet() {
        mode = MODE_INTERNET
        SessionLog.info("portal: internet password entered, opening the internet")
        PortalBoard.update { board -> board.copy(isInternetOpen = true) }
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
        private const val GUEST_REFRESH_MS = 10_000L
        private const val NAME_ATTEMPTS = 3
        private const val NAME_RETRY_MS = 2_000L
        private const val MAX_NOTE_LENGTH = 300
    }
}
