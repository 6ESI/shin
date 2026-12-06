package dev.shizzi

import android.content.Context
import android.net.MacAddress
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads and changes the hotspot's own settings (its network name and the
 * devices it keeps out) through WifiManager's soft AP configuration. Runs in
 * the helper, as the shell user, which holds NETWORK_SETTINGS; an app could
 * not. Builder and setter are system APIs, so they are reached by reflection.
 *
 * Experimental on Samsung: One UI keeps its own hotspot settings next to
 * Android's, and may restart the hotspot to apply a new name.
 */
class HotspotConfig(private val context: Context) {

    private val wifiManager: Any
        get() = context.getSystemService(Context.WIFI_SERVICE) ?: error("wifi service unavailable")

    private val configClass: Class<*> get() = Class.forName("android.net.wifi.SoftApConfiguration")

    private val builderClass: Class<*> get() = Class.forName("android.net.wifi.SoftApConfiguration\$Builder")

    /** {"ssid": ..., "blocked": [...]} as the hotspot has them now. */
    fun info(): String = describe(current())

    fun rename(ssid: String): String {
        val name = ssid.trim()
        require(name.isNotEmpty()) { "empty network name" }
        require(name.toByteArray(Charsets.UTF_8).size <= MAX_SSID_BYTES) { "network name longer than 32 bytes" }
        val builder = builderOf(current())
        setSsid(builder, name)
        apply(build(builder))
        SessionLog.info("hotspot: renamed")
        return describe(current())
    }

    fun setBlocked(mac: String, isBlocked: Boolean): String {
        val address = MacAddress.fromString(mac.trim().lowercase())
        val config = current()
        val blocked = blockedOf(config).toMutableList()
        if (isBlocked && address !in blocked) blocked.add(address)
        if (!isBlocked) blocked.remove(address)

        val builder = builderOf(config)
        builderClass.getMethod("setBlockedClientList", List::class.java).invoke(builder, blocked)
        apply(build(builder))
        SessionLog.info("hotspot: ${if (isBlocked) "blocked" else "unblocked"} a device (${blocked.size} blocked)")
        return describe(current())
    }

    private fun current(): Any =
        wifiManager.javaClass.getMethod("getSoftApConfiguration").invoke(wifiManager)
            ?: error("no hotspot configuration")

    private fun builderOf(config: Any): Any = builderClass.getConstructor(configClass).newInstance(config)

    private fun build(builder: Any): Any = builderClass.getMethod("build").invoke(builder)!!

    private fun apply(config: Any) {
        val accepted = wifiManager.javaClass.getMethod("setSoftApConfiguration", configClass)
            .invoke(wifiManager, config) as? Boolean ?: false
        check(accepted) { "the phone refused the hotspot setting" }
    }

    /** Android 13 names networks by bytes (WifiSsid); older ones by a String. */
    private fun setSsid(builder: Any, name: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val wifiSsidClass = Class.forName("android.net.wifi.WifiSsid")
            val wifiSsid = wifiSsidClass.getMethod("fromBytes", ByteArray::class.java)
                .invoke(null, name.toByteArray(Charsets.UTF_8))
            val viaBytes = runCatching {
                builderClass.getMethod("setWifiSsid", wifiSsidClass).invoke(builder, wifiSsid)
            }
            if (viaBytes.isSuccess) return
        }
        builderClass.getMethod("setSsid", String::class.java).invoke(builder, name)
    }

    private fun ssidOf(config: Any): String? {
        val viaBytes = runCatching {
            val wifiSsid = configClass.getMethod("getWifiSsid").invoke(config) ?: return@runCatching null
            val bytes = wifiSsid.javaClass.getMethod("getBytes").invoke(wifiSsid) as ByteArray
            String(bytes, Charsets.UTF_8)
        }.getOrNull()
        if (viaBytes != null) return viaBytes
        return runCatching { configClass.getMethod("getSsid").invoke(config) as String? }.getOrNull()
    }

    @Suppress("UNCHECKED_CAST")
    private fun blockedOf(config: Any): List<MacAddress> =
        runCatching { configClass.getMethod("getBlockedClientList").invoke(config) as List<MacAddress> }
            .getOrDefault(emptyList())

    private fun describe(config: Any): String {
        val blocked = JSONArray()
        blockedOf(config).forEach { address -> blocked.put(address.toString()) }
        val ssid: Any = ssidOf(config) ?: JSONObject.NULL
        return JSONObject().put("ssid", ssid).put("blocked", blocked).toString()
    }

    private companion object {
        const val MAX_SSID_BYTES = 32
    }
}
