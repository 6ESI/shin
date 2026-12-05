package dev.shizzi

import android.content.Context
import java.io.InputStream
import java.util.Locale

/**
 * Turns a phone's model code, as its browser sends it (SM-A546E), into the
 * name it is sold under (Galaxy A54 5G). The table comes from Google Play's
 * public list of Android devices: CI downloads it at build time and ships it
 * inside the app (scripts/device_names.sh), so looking a name up needs no
 * internet. A build without the table still works and shows the code.
 */
class DeviceNames(private val open: () -> InputStream?) {

    private val table: Map<String, String> by lazy {
        runCatching { open()?.use(::parseDeviceNames) }
            .onFailure { failure -> SessionLog.warn("device names: could not read the table: ${failure.message}") }
            .getOrNull()
            .orEmpty()
    }

    /** The name [model] is sold under, or null when the table does not know it. */
    fun nameOf(model: String): String? =
        if (model.isBlank()) null else table[model.trim().lowercase(Locale.ROOT)]

    companion object {
        const val ASSET = "device_names.tsv"

        fun fromAssets(context: Context): DeviceNames {
            val assets = context.applicationContext.assets
            return DeviceNames { runCatching { assets.open(ASSET) }.getOrNull() }
        }
    }
}

/**
 * Reads "model<TAB>name" lines. Keys are lower case; the first name for a
 * model wins, as the table was written in that order.
 */
internal fun parseDeviceNames(input: InputStream): Map<String, String> {
    val names = HashMap<String, String>()
    input.bufferedReader(Charsets.UTF_8).forEachLine { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0 || tab == line.lastIndex) return@forEachLine
        val model = line.substring(0, tab).trim().lowercase(Locale.ROOT)
        val name = line.substring(tab + 1).trim()
        if (model.isNotEmpty() && name.isNotEmpty()) names.putIfAbsent(model, name)
    }
    return names
}
