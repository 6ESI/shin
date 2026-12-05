package dev.shizzi

private val INET_ADDRESS = Regex("""\binet (\d{1,3}(?:\.\d{1,3}){3})/\d+""")

/**
 * The phone's private IPv4 address in `ip addr show` output for the hotspot
 * interface: the address guests reach the phone on. Null when there is none.
 */
internal fun parseHotspotAddress(output: String): String? =
    INET_ADDRESS.findAll(output)
        .map { match -> match.groupValues[1] }
        .firstOrNull(::isPrivateIpv4)

/** True for 10.0.0.0/8, 172.16.0.0/12 and 192.168.0.0/16, the ranges hotspots use. */
internal fun isPrivateIpv4(address: String): Boolean {
    val parts = address.split('.').map { part -> part.toIntOrNull() ?: return false }
    if (parts.size != 4 || parts.any { part -> part !in 0..255 }) return false
    return parts[0] == 10 ||
        (parts[0] == 172 && parts[1] in 16..31) ||
        (parts[0] == 192 && parts[1] == 168)
}
