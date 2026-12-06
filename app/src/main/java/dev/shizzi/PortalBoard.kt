package dev.shizzi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A device on the hotspot as the helper reports it. */
data class HotspotDevice(
    val address: String,
    /** The name it gave when it joined (DHCP host name), as sent. */
    val hostname: String?,
    /** Its Wi-Fi hardware address, which blocking it needs. */
    val mac: String?,
)

/** One device on the hotspot as the home screen lists it. */
data class PortalGuestRow(
    val address: String,
    /** What the device called itself when it joined, cleaned by [guestNameOf]; null when it gave none. */
    val name: String?,
    /** What its last password did on the sign-in page, or null if it typed none yet. */
    val lastOutcome: PortalOutcome? = null,
    /** Passwords it typed that were not the internet one. */
    val tries: Int = 0,
    /** Its Wi-Fi hardware address, when known; needed to cut it off. */
    val mac: String? = null,
    /** The message waiting for it on the sign-in page, if the owner left one. */
    val note: String? = null,
)

/** The hotspot's own settings, as far as the helper could read them. */
data class HotspotInfo(
    val ssid: String? = null,
    val blocked: List<String> = emptyList(),
)

/** What the home screen shows about the portal while a session runs. */
data class PortalBoardState(
    val isRunning: Boolean = false,
    val isInternetOpen: Boolean = false,
    val guests: List<PortalGuestRow> = emptyList(),
    val hotspot: HotspotInfo = HotspotInfo(),
    /** The last thing a hotspot action reported, for the screen to show once. */
    val notice: PortalNotice? = null,
)

/** The outcome of an action on the hotspot, shown once as a toast. */
data class PortalNotice(val isSuccess: Boolean, val detail: String = "", val stamp: Long = System.nanoTime())

/**
 * The portal's state for the app's screens. The portal runs inside the session
 * service and the screens in the activity, both in the app's one process, so
 * a process-wide holder is enough: the controller writes it, the screens read
 * it, and the screens' buttons reach the controller through it.
 */
object PortalBoard {

    private val mutable = MutableStateFlow(PortalBoardState())

    val state: StateFlow<PortalBoardState> = mutable.asStateFlow()

    /** Set by the running portal; null while no session runs. */
    @Volatile
    internal var actions: PortalActions? = null

    /** Shuts the internet again for everyone: guests are back on the sign-in page. */
    fun closeInternet() {
        actions?.closeInternet()
    }

    /** Leaves [text] for the guest at [address] on their sign-in page; null or blank removes it. */
    fun sendNote(address: String, text: String?) {
        actions?.sendNote(address, text)
    }

    /** Cuts a device off the hotspot and keeps it out ([blocked] false lets it back). */
    fun block(mac: String, blocked: Boolean) {
        val running = actions
        if (running == null) notify(false, "")
        running?.block(mac, blocked)
    }

    /** Renames the hotspot's network. */
    fun rename(ssid: String) {
        val running = actions
        if (running == null) notify(false, "")
        running?.rename(ssid)
    }

    /** Reads the hotspot's name and blocked list again. */
    fun refreshHotspot() {
        actions?.refreshHotspot()
    }

    fun clearNotice() = update { board -> board.copy(notice = null) }

    internal fun notify(isSuccess: Boolean, detail: String) =
        update { board -> board.copy(notice = PortalNotice(isSuccess, detail)) }

    internal fun update(transform: (PortalBoardState) -> PortalBoardState) = mutable.update(transform)

    internal fun reset() {
        actions = null
        mutable.value = PortalBoardState()
    }
}

/** What the screens can ask of the running portal. */
interface PortalActions {
    fun closeInternet()
    fun sendNote(address: String, text: String?)
    fun block(mac: String, blocked: Boolean)
    fun rename(ssid: String)
    fun refreshHotspot()
}

/**
 * Joins the devices on the hotspot now with what each did on the sign-in page
 * and the messages waiting for them. Devices keep the order the helper lists them in.
 */
fun guestRows(
    present: List<HotspotDevice>,
    outcomes: Map<String, Pair<PortalOutcome, Int>>,
    notes: Map<String, String> = emptyMap(),
): List<PortalGuestRow> = present.map { device ->
    val seen = outcomes[device.address]
    PortalGuestRow(
        address = device.address,
        name = guestNameOf(device.hostname),
        lastOutcome = seen?.first,
        tries = seen?.second ?: 0,
        mac = device.mac,
        note = notes[device.address],
    )
}

private val IPV4 = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")

private val LIVE_STATES = setOf("REACHABLE", "STALE", "DELAY", "PROBE", "PERMANENT")

/**
 * IPv4 devices on one interface with their hardware addresses, from
 * `ip neigh show dev <name>` (read with [parseNeighbors]). Entries the kernel
 * gave up on (FAILED, INCOMPLETE) and ones without a hardware address are left out.
 */
fun hotspotNeighbors(output: String): List<Neighbor> =
    parseNeighbors(output)
        .filter { neighbor -> neighbor.mac != null && neighbor.state in LIVE_STATES && IPV4.matches(neighbor.address) }
        .distinctBy { neighbor -> neighbor.address }

/** The addresses of [hotspotNeighbors]. */
fun hotspotGuestAddresses(output: String): List<String> = hotspotNeighbors(output).map { it.address }
