package dev.shizzi

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import rikka.shizuku.Shizuku

class TetherClient {

    private var boundService: ITetherService? = null
    private var pendingBind: CompletableDeferred<ITetherService>? = null

    var onSessionLost: (() -> Unit)? = null

    private var deathRecipient: IBinder.DeathRecipient? = null

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, TetherService::class.java.name),
    )

        .daemon(true)

        .tag(SERVICE_TAG)
        .processNameSuffix("probe")

        .debuggable(BuildConfig.DEBUG)
        .version(TetherService.CONTRACT_VERSION)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = binder?.let { ITetherService.Stub.asInterface(it) }
            when (service) {
                null -> pendingBind?.completeExceptionally(
                    IllegalStateException("bindUserService: Shizuku returned a null binder"),
                )

                else -> {
                    boundService = service
                    pendingBind?.complete(service)
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
        }
    }

    private suspend fun service(): ITetherService {
        boundService?.let { existing ->
            if (existing.asBinder().pingBinder()) return existing
            boundService = null
        }

        val deferred = CompletableDeferred<ITetherService>()
        pendingBind = deferred
        Shizuku.bindUserService(userServiceArgs, connection)

        val bound = awaitBind(deferred)
        observeDeath(bound)
        return bound
    }

    private suspend fun awaitBind(deferred: CompletableDeferred<ITetherService>): ITetherService =
        try {
            withTimeout(BIND_TIMEOUT_MS) { deferred.await() }
        } catch (timeout: TimeoutCancellationException) {
            pendingBind = null
            throw IllegalStateException(
                "bindUserService: Shizuku returned no binder for the privileged " +
                    "helper within ${BIND_TIMEOUT_MS}ms. The shell process either " +
                    "never started or exited before handing one back; " +
                    "`adb logcat -s ShizukuServiceStarter:*` carries the reason.",
                timeout,
            )
        }

    private fun observeDeath(bound: ITetherService) {
        deathRecipient = null

        val binder = bound.asBinder()
        val recipient = IBinder.DeathRecipient {
            boundService = null
            onSessionLost?.invoke()
        }

        runCatching { binder.linkToDeath(recipient, 0) }
            .onSuccess { deathRecipient = recipient }
            .onFailure {

                boundService = null
            }
    }

    suspend fun runProbes(attemptTethering: Boolean): String = withContext(Dispatchers.IO) {
        val bound = service()
        verifyContract(bound)
        bound.runProbes(attemptTethering, AVAILABILITY_TIMEOUT_MS)
    }

    suspend fun checkCompatibility(): List<CapabilityResult> = withContext(Dispatchers.IO) {
        val bound = service()
        verifyContract(bound)
        parseCapabilities(bound.checkCompatibility())
    }

    suspend fun installTetheringApex(path: String): StagingOutcome =
        withContext(Dispatchers.IO) {
            val bound = service()
            verifyContract(bound)

            ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                .use { apex -> parseStagingOutcome(bound.installTetheringApex(apex)) }
        }

    suspend fun rebootDevice(): String = withContext(Dispatchers.IO) {
        val bound = service()
        verifyContract(bound)
        bound.rebootDevice()
    }

    suspend fun start(settings: Settings): String = withContext(Dispatchers.IO) {
        val bound = service()
        verifyContract(bound)
        val sharing = settings.sharing
        bound.start(
            settings.isLogging,
            settings.vpnMode.name,
            sharing.wired.name,
            sharing.isWifiHotspotOn,
            settings.customDns,
        )
    }

    fun setLogging(enabled: Boolean) {
        runCatching { boundService?.setLogging(enabled) }
    }

    suspend fun stop(): String = withContext(Dispatchers.IO) {
        service().stop()
    }

    suspend fun clearLog(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bound = service()

            verifyContract(bound)
            bound.clearLog()
        }.fold(
            onSuccess = { null },
            onFailure = { failure -> failure.message ?: "could not reach Shizuku" },
        )
    }

    /** Null once released; otherwise why the downstreams may still be up. */
    suspend fun releaseOrphanedDownstream(types: Set<TetheringType>): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bound = service()
                verifyContract(bound)
                bound.releaseOrphanedDownstream(types.map { type -> type.name }.toTypedArray())
            }.getOrElse { failure ->
                "could not reach Shizuku to drop the hotspot: ${failure.message}"
            }
        }

    suspend fun status(): String = withContext(Dispatchers.IO) {
        service().status
    }

    /** Portal mode and redirect target; see ITetherService.setPortal. */
    suspend fun setPortal(mode: Int, port: Int): String = withContext(Dispatchers.IO) {
        service().setPortal(mode, port)
    }

    /** The hotspot's devices now; see ITetherService.getGuests. */
    suspend fun guests(): List<HotspotDevice> = withContext(Dispatchers.IO) {
        val json = JSONObject(service().guests)
        if (json.has("error")) error(json.getString("error"))
        val list = json.getJSONArray("guests")
        List(list.length()) { index ->
            val guest = list.getJSONObject(index)
            HotspotDevice(
                address = guest.getString("address"),
                hostname = guest.optString("name").takeIf { !guest.isNull("name") && it.isNotEmpty() },
                mac = guest.optString("mac").takeIf { !guest.isNull("mac") && it.isNotEmpty() },
            )
        }
    }

    /** The hotspot's name and blocked devices; see ITetherService.getHotspotInfo. */
    suspend fun hotspotInfo(): HotspotInfo = withContext(Dispatchers.IO) {
        val json = JSONObject(service().hotspotInfo)
        if (json.has("error")) error(json.getString("error"))
        hotspotInfoOf(json)
    }

    /** Renames the hotspot; see ITetherService.setHotspotName. */
    suspend fun setHotspotName(ssid: String): HotspotInfo = withContext(Dispatchers.IO) {
        val json = JSONObject(service().setHotspotName(ssid))
        if (json.has("error")) error(json.getString("error"))
        hotspotInfoOf(json)
    }

    /** Blocks or lets back a device by its Wi-Fi address; see ITetherService.setClientBlocked. */
    suspend fun setClientBlocked(mac: String, blocked: Boolean): HotspotInfo = withContext(Dispatchers.IO) {
        val json = JSONObject(service().setClientBlocked(mac, blocked))
        if (json.has("error")) error(json.getString("error"))
        hotspotInfoOf(json)
    }

    private fun hotspotInfoOf(json: JSONObject): HotspotInfo {
        val blocked = json.optJSONArray("blocked")
        return HotspotInfo(
            ssid = json.optString("ssid").takeIf { !json.isNull("ssid") && it.isNotEmpty() },
            blocked = if (blocked == null) emptyList() else List(blocked.length()) { index -> blocked.getString(index) },
        )
    }

    /** Host names of the hotspot's devices by IPv4 address; see ITetherService.getGuestNames. */
    suspend fun guestNames(): Map<String, String> = withContext(Dispatchers.IO) {
        val json = JSONObject(service().guestNames)
        if (json.has("error")) error(json.getString("error"))
        json.keys().asSequence().associateWith { address -> json.getString(address) }
    }

    private fun verifyContract(bound: ITetherService) {
        val remote = bound.contractVersion
        check(remote == TetherService.CONTRACT_VERSION) {
            "UserService is stale: app is build ${TetherService.CONTRACT_VERSION}, " +
                "shell process reports $remote — press Stop then Start to reload it"
        }
    }

    fun unbind() = releaseBinding(shouldTerminate = false)

    fun unbindAndStopDaemon() = releaseBinding(shouldTerminate = true)

    private fun releaseBinding(shouldTerminate: Boolean) {
        deathRecipient?.let { recipient ->
            runCatching { boundService?.asBinder()?.unlinkToDeath(recipient, 0) }
        }
        deathRecipient = null

        runCatching { Shizuku.unbindUserService(userServiceArgs, connection, shouldTerminate) }
        boundService = null
    }

    private companion object {

        private const val SERVICE_TAG = "shizzi-session"

        const val BIND_TIMEOUT_MS = 35_000L

        const val AVAILABILITY_TIMEOUT_MS = 10_000
    }
}
