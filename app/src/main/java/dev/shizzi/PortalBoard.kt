package dev.shizzi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One device on the hotspot as the home screen lists it. */
data class PortalGuestRow(
    val address: String,
    /** What the device called itself when it joined, cleaned by [guestNameOf]; null when it gave none. */
    val name: String?,
    /** What its last password did on the sign-in page, or null if it typed none yet. */
    val lastOutcome: PortalOutcome? = null,
    /** Passwords it typed that were not the internet one. */
    val tries: Int = 0,
)

/** What the home screen shows about the portal while a session runs. */
data class PortalBoardState(
    val isRunning: Boolean = false,
    val isInternetOpen: Boolean = false,
    val guests: List<PortalGuestRow> = emptyList(),
)

/**
 * The portal's state for the app's screens. The portal runs inside the session
 * service and the screens in the activity, both in the app's one process, so
 * a process-wide holder is enough: the controller writes it, the screens read
 * it, and the close-internet button reaches the controller through it.
 */
object PortalBoard {

    private val mutable = MutableStateFlow(PortalBoardState())

    val state: StateFlow<PortalBoardState> = mutable.asStateFlow()

    @Volatile
    internal var onCloseInternet: (() -> Unit)? = null

    /** Shuts the internet again for everyone: guests are back on the sign-in page. */
    fun closeInternet() {
        onCloseInternet?.invoke()
    }

    internal fun update(transform: (PortalBoardState) -> PortalBoardState) = mutable.update(transform)

    internal fun reset() {
        onCloseInternet = null
        mutable.value = PortalBoardState()
    }
}

/**
 * Joins the devices on the hotspot now with what each did on the sign-in page.
 * Devices keep the order the helper lists them in.
 */
fun guestRows(
    present: List<Pair<String, String?>>,
    outcomes: Map<String, Pair<PortalOutcome, Int>>,
): List<PortalGuestRow> = present.map { (address, hostname) ->
    val seen = outcomes[address]
    PortalGuestRow(address, guestNameOf(hostname), seen?.first, seen?.second ?: 0)
}

private val IPV4 = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")

private val LIVE_STATES = setOf("REACHABLE", "STALE", "DELAY", "PROBE", "PERMANENT")

/**
 * IPv4 addresses of devices on one interface, from `ip neigh show dev <name>`
 * (read with [parseNeighbors]). Entries the kernel gave up on (FAILED,
 * INCOMPLETE) and ones without a hardware address are left out.
 */
fun hotspotGuestAddresses(output: String): List<String> =
    parseNeighbors(output)
        .filter { neighbor -> neighbor.mac != null && neighbor.state in LIVE_STATES && IPV4.matches(neighbor.address) }
        .map { neighbor -> neighbor.address }
        .distinct()
