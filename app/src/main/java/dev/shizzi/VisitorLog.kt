package dev.shizzi

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything the portal learned about one device that joined the hotspot,
 * kept on the owner's phone only. Keyed by the device's Wi-Fi hardware
 * address when known (one device, even if its IP changes), else by its IP.
 *
 * What a guest typed in the password box is never kept: people often type a
 * real password from somewhere else. Only what it did is (wrong, joke, internet).
 */
data class VisitorRecord(
    val key: String,
    val mac: String? = null,
    /** The name its device gave when it joined, exactly as sent. */
    val hostname: String? = null,
    val addresses: List<String> = emptyList(),
    val firstSeen: Long = 0,
    val lastSeen: Long = 0,
    /** How many separate times it joined (a gap of over 10 minutes counts as leaving). */
    val visits: Int = 0,
    /** The User-Agents its browsers sent, whole, newest last (up to 5). */
    val userAgents: List<String> = emptyList(),
    val language: String = "",
    val system: String = "",
    val systemVersion: String = "",
    val model: String = "",
    val modelName: String = "",
    val browser: String = "",
    val wrongTries: Int = 0,
    val jokeViews: Int = 0,
    val internetOpenedAt: Long = 0,
    val pageViews: Int = 0,
)

/** The whole log, newest first. */
data class VisitorLogState(val records: List<VisitorRecord> = emptyList())

/** A record's key: its hardware address in lower case, or "ip:" and its address. */
fun visitorKey(mac: String?, address: String): String =
    mac?.lowercase()?.takeIf { it.isNotBlank() }?.let { "mac:$it" } ?: "ip:$address"

/** Folds one sighting of a device on the hotspot into its record. */
fun VisitorRecord.seenOnHotspot(device: HotspotDevice, now: Long): VisitorRecord {
    val isNewVisit = visits == 0 || now - lastSeen > NEW_VISIT_GAP_MS
    return copy(
        mac = device.mac?.lowercase() ?: mac,
        hostname = device.hostname ?: hostname,
        addresses = (addresses + device.address).distinct().takeLast(MAX_ADDRESSES),
        firstSeen = if (firstSeen == 0L) now else firstSeen,
        lastSeen = now,
        visits = if (isNewVisit) visits + 1 else visits,
    )
}

/** Folds one page the device's browser asked for into its record. */
fun VisitorRecord.sawPage(
    address: String,
    userAgent: String,
    language: String,
    modelName: String?,
    outcome: PortalOutcome?,
    now: Long,
): VisitorRecord {
    val device = guestDeviceOf(userAgent)
    // A phone's own background checks can send a bare or desktop-looking User-Agent;
    // they must not overwrite what its real browser said.
    val isTelling = device.browser != null && device.system != null &&
        !(device.system == GuestSystem.LINUX && system.isNotEmpty())
    val agent = userAgent.trim().take(MAX_AGENT)
    return copy(
        addresses = (addresses + address).distinct().takeLast(MAX_ADDRESSES),
        firstSeen = if (firstSeen == 0L) now else firstSeen,
        lastSeen = now,
        visits = if (visits == 0) 1 else visits,
        userAgents = if (agent.isEmpty()) userAgents else (userAgents - agent + agent).takeLast(MAX_AGENTS),
        language = language.ifBlank { this.language }.take(MAX_LANGUAGE),
        system = if (isTelling) device.system!!.name else system,
        systemVersion = if (isTelling) device.systemVersion.ifEmpty { systemVersion } else systemVersion,
        model = device.model.ifEmpty { model },
        modelName = modelName?.takeIf { it.isNotBlank() } ?: device.model.ifEmpty { this.modelName },
        browser = if (isTelling) device.browser!!.name else browser,
        wrongTries = wrongTries + if (outcome == PortalOutcome.WRONG) 1 else 0,
        jokeViews = jokeViews + if (outcome == PortalOutcome.JOKE) 1 else 0,
        internetOpenedAt = if (outcome == PortalOutcome.INTERNET) now else internetOpenedAt,
        pageViews = pageViews + 1,
    )
}

/**
 * Keeps the log in files/portal/visitors.json. The portal writes as devices
 * come and go and pages are asked for; the log screen reads it. Writes are
 * spaced out, so a busy hotspot does not write the file on every request.
 */
object VisitorLog {

    private val mutable = MutableStateFlow(VisitorLogState())

    val state: StateFlow<VisitorLogState> = mutable.asStateFlow()

    @Volatile
    private var file: File? = null
    private var lastSaved = 0L
    private var isDirty = false

    /** Loads the saved log once; later calls do nothing. Returns the log file. */
    @Synchronized
    fun load(context: Context): File {
        file?.let { return it }
        val folder = File(context.applicationContext.filesDir, "portal").apply { mkdirs() }
        val saved = File(folder, FILE_NAME)
        file = saved
        mutable.value = VisitorLogState(visitorRecordsOf(runCatching { saved.readText() }.getOrNull()))
        return saved
    }

    /** Devices on the hotspot at one reading. */
    @Synchronized
    fun seen(devices: List<HotspotDevice>, now: Long = System.currentTimeMillis()) {
        if (devices.isEmpty()) return
        var records = mutable.value.records
        for (device in devices) {
            records = upsert(records, visitorKey(device.mac, device.address), device.address) { it.seenOnHotspot(device, now) }
        }
        publish(records, now)
    }

    /** A page one device's browser asked for. [mac] is its hardware address when the hotspot list knows it. */
    @Synchronized
    fun page(
        address: String,
        mac: String?,
        userAgent: String,
        language: String,
        modelName: String?,
        outcome: PortalOutcome?,
        now: Long = System.currentTimeMillis(),
    ) {
        val key = visitorKey(mac, address)
        val records = upsert(mutable.value.records, key, address) { record ->
            record.copy(mac = mac?.lowercase() ?: record.mac).sawPage(address, userAgent, language, modelName, outcome, now)
        }
        publish(records, now)
    }

    /** Forgets one device and everything saved about it. */
    @Synchronized
    fun remove(key: String) {
        mutable.value = VisitorLogState(mutable.value.records.filter { it.key != key })
        isDirty = true
        flush()
    }

    @Synchronized
    fun clear() {
        mutable.value = VisitorLogState()
        isDirty = true
        flush()
    }

    /** Writes the file now if anything changed since the last write. */
    @Synchronized
    fun flush() {
        val target = file ?: return
        if (!isDirty) return
        runCatching {
            val temporary = File(target.parentFile, "$FILE_NAME.tmp")
            temporary.writeText(visitorRecordsToJson(mutable.value.records))
            if (!temporary.renameTo(target)) {
                target.delete()
                temporary.renameTo(target)
            }
            isDirty = false
            lastSaved = System.currentTimeMillis()
        }.onFailure { failure -> SessionLog.warn("visitor log: could not save: ${failure.message}") }
    }

    private fun upsert(
        records: List<VisitorRecord>,
        key: String,
        address: String,
        change: (VisitorRecord) -> VisitorRecord,
    ): List<VisitorRecord> {
        // A device first logged by its IP, before its hardware address was known, joins its record.
        val existing = records.firstOrNull { it.key == key }
            ?: records.firstOrNull { it.key == "ip:$address" && key.startsWith("mac:") }
        val updated = change(existing?.copy(key = key) ?: VisitorRecord(key = key))
        val others = records.filter { it !== existing }
        return (listOf(updated) + others).take(MAX_RECORDS)
    }

    private fun publish(records: List<VisitorRecord>, now: Long) {
        mutable.value = VisitorLogState(records.sortedByDescending { it.lastSeen })
        isDirty = true
        if (now - lastSaved >= SAVE_EVERY_MS) flush()
    }

    private const val FILE_NAME = "visitors.json"
    private const val SAVE_EVERY_MS = 15_000L
}

private const val NEW_VISIT_GAP_MS = 10 * 60_000L
private const val MAX_ADDRESSES = 8
private const val MAX_AGENT = 600
private const val MAX_AGENTS = 5
private const val MAX_LANGUAGE = 80
private const val MAX_RECORDS = 500

fun visitorRecordsToJson(records: List<VisitorRecord>): String {
    val array = JSONArray()
    for (record in records) {
        array.put(
            JSONObject()
                .put("key", record.key)
                .put("mac", record.mac ?: JSONObject.NULL)
                .put("hostname", record.hostname ?: JSONObject.NULL)
                .put("addresses", JSONArray(record.addresses))
                .put("firstSeen", record.firstSeen)
                .put("lastSeen", record.lastSeen)
                .put("visits", record.visits)
                .put("userAgents", JSONArray(record.userAgents))
                .put("language", record.language)
                .put("system", record.system)
                .put("systemVersion", record.systemVersion)
                .put("model", record.model)
                .put("modelName", record.modelName)
                .put("browser", record.browser)
                .put("wrongTries", record.wrongTries)
                .put("jokeViews", record.jokeViews)
                .put("internetOpenedAt", record.internetOpenedAt)
                .put("pageViews", record.pageViews),
        )
    }
    return JSONObject().put("version", 1).put("records", array).toString()
}

fun visitorRecordsOf(json: String?): List<VisitorRecord> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONObject(json).optJSONArray("records") ?: return@runCatching emptyList()
        List(array.length()) { index -> array.optJSONObject(index) }.filterNotNull().mapNotNull { item ->
            val key = item.optString("key").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val addresses = item.optJSONArray("addresses")
            val agents = item.optJSONArray("userAgents")
            VisitorRecord(
                key = key,
                mac = item.optString("mac").takeIf { !item.isNull("mac") && it.isNotEmpty() },
                hostname = item.optString("hostname").takeIf { !item.isNull("hostname") && it.isNotEmpty() },
                addresses = if (addresses == null) emptyList() else List(addresses.length()) { addresses.optString(it) },
                firstSeen = item.optLong("firstSeen"),
                lastSeen = item.optLong("lastSeen"),
                visits = item.optInt("visits"),
                userAgents = if (agents == null) emptyList() else List(agents.length()) { agents.optString(it) },
                language = item.optString("language"),
                system = item.optString("system"),
                systemVersion = item.optString("systemVersion"),
                model = item.optString("model"),
                modelName = item.optString("modelName"),
                browser = item.optString("browser"),
                wrongTries = item.optInt("wrongTries"),
                jokeViews = item.optInt("jokeViews"),
                internetOpenedAt = item.optLong("internetOpenedAt"),
                pageViews = item.optInt("pageViews"),
            )
        }.sortedByDescending { it.lastSeen }
    }.getOrDefault(emptyList())
}
