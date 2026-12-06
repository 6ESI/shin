package dev.shizzi

/** What a password typed on the sign-in page leads to. */
enum class PortalOutcome { WRONG, JOKE, INTERNET }

/** The two passwords the portal checks, as the user set them in the app. */
data class PortalPasswords(val joke: String, val internet: String)

/**
 * Trims the password and turns Arabic-Indic (٠١٢) and Persian (۰۱۲) digits into
 * 0-9, so a guest typing on an Arabic keyboard is not told the password is wrong.
 */
fun normalizePassword(typed: String): String = buildString {
    for (character in typed.trim()) {
        append(
            when (character) {
                in '٠'..'٩' -> '0' + (character - '٠')
                in '۰'..'۹' -> '0' + (character - '۰')
                else -> character
            },
        )
    }
}

/**
 * Decides what a typed password opens. An empty password never matches, and an
 * empty setting is switched off. If both passwords are the same, the internet
 * wins, so the user can never lock themselves out of their own internet.
 */
fun judgePassword(typed: String, passwords: PortalPasswords): PortalOutcome {
    val entered = normalizePassword(typed)
    if (entered.isEmpty()) return PortalOutcome.WRONG

    val internet = normalizePassword(passwords.internet)
    val joke = normalizePassword(passwords.joke)
    return when {
        internet.isNotEmpty() && entered == internet -> PortalOutcome.INTERNET
        joke.isNotEmpty() && entered == joke -> PortalOutcome.JOKE
        else -> PortalOutcome.WRONG
    }
}

/** The language a guest's page is written in. */
enum class PortalLanguage(val key: String) { ARABIC("ar"), ENGLISH("en") }

/** A look the guest picked on the page; none means it follows their phone. */
enum class PortalTheme(val key: String) { LIGHT("light"), DARK("dark") }

/** The language and look one page is drawn in. */
data class PageChoice(val language: PortalLanguage, val theme: PortalTheme? = null)

/**
 * What the guest picked with the page's own buttons wins: first in the link
 * they followed, then in the cookie it left. Otherwise the language comes from
 * their phone and the look follows their phone.
 */
fun pageChoiceOf(query: String, cookieHeader: String?, acceptLanguage: String?): PageChoice {
    val language = queryParam(query, "lang")?.let(::languageOfKey)
        ?: cookieValue(cookieHeader, "lang")?.let(::languageOfKey)
        ?: portalLanguageOf(acceptLanguage)
    val theme = queryParam(query, "theme")?.let(::themeOfKey)
        ?: cookieValue(cookieHeader, "theme")?.let(::themeOfKey)
    return PageChoice(language, theme)
}

/** The Set-Cookie values that remember what the link asked for, so later pages keep it. */
fun rememberedChoice(query: String): List<String> = buildList {
    queryParam(query, "lang")?.let(::languageOfKey)?.let { add("lang=${it.key}; Path=/; Max-Age=$YEAR_SECONDS; SameSite=Lax") }
    queryParam(query, "theme")?.let(::themeOfKey)?.let { add("theme=${it.key}; Path=/; Max-Age=$YEAR_SECONDS; SameSite=Lax") }
}

private const val YEAR_SECONDS = 31_536_000

private fun languageOfKey(key: String) = PortalLanguage.entries.firstOrNull { it.key == key }

private fun themeOfKey(key: String) = PortalTheme.entries.firstOrNull { it.key == key }

internal fun queryParam(query: String, name: String): String? =
    query.split('&').firstNotNullOfOrNull { pair ->
        if (pair.substringBefore('=') == name) pair.substringAfter('=', "") else null
    }

internal fun cookieValue(header: String?, name: String): String? =
    header.orEmpty().split(';').firstNotNullOfOrNull { part ->
        val cookie = part.trim()
        if (cookie.substringBefore('=') == name) cookie.substringAfter('=', "") else null
    }

/**
 * Picks the guest's language from their browser's Accept-Language header: the
 * first of Arabic or English it lists, in order of preference. Arabic when the
 * header names neither, since most guests here read Arabic.
 */
fun portalLanguageOf(acceptLanguage: String?): PortalLanguage {
    val tags = acceptLanguage.orEmpty()
        .split(',')
        .map { part -> part.substringBefore(';').trim().lowercase() }
        .filter { tag -> tag.isNotEmpty() }
    for (tag in tags) {
        if (tag == "ar" || tag.startsWith("ar-")) return PortalLanguage.ARABIC
        if (tag == "en" || tag.startsWith("en-")) return PortalLanguage.ENGLISH
    }
    return PortalLanguage.ARABIC
}

/**
 * What the guest's own browser says about their device, read from the
 * User-Agent header it sends with every request. Each part is empty when the
 * browser does not say. Nothing here is looked up anywhere else.
 */
data class GuestDevice(
    val system: GuestSystem?,
    val systemVersion: String,
    val model: String,
    val browser: GuestBrowser?,
)

enum class GuestSystem { ANDROID, IPHONE, IPAD, WINDOWS, MAC, LINUX }

/**
 * WEBVIEW is an app's built-in page viewer, which is what the phone's own
 * "Sign in to network" window is on Android: its User-Agent carries "; wv)".
 */
enum class GuestBrowser { SAMSUNG, EDGE, OPERA, FIREFOX, CHROME, SAFARI, WEBVIEW }

private val ANDROID_VERSION = Regex("""Android (\d+(?:\.\d+){0,2})""")
private val APPLE_VERSION = Regex("""OS (\d+)[_.](\d+)""")
private val SAFARI_VERSION = Regex("""Version/(\d+)""")

// The model sits after the Android version: "Android 14; SM-A546E Build/..." or
// "Android 14; SM-A546E)". Chrome's reduced User-Agent writes "K" instead.
private val ANDROID_MODEL = Regex("""Android [\d.]+; ([^;)]+?)(?: Build/[^;)]*)?[;)]""")
private val PLAIN_MODEL = Regex("""^[A-Za-z0-9][A-Za-z0-9 ._+-]{1,39}$""")

/**
 * Reads the User-Agent, saying nothing it cannot be sure of. Browsers now
 * hide details: Chrome and Samsung Internet send "Android 10; K" whatever the
 * phone (a frozen version and no model), and Safari from iOS 26 sends iOS
 * 18_6 next to its real "Version/26". A frozen version is left out rather
 * than shown wrong; a real one (the sign-in window still sends it) is kept.
 */
fun guestDeviceOf(userAgent: String): GuestDevice {
    val system = when {
        "iPhone" in userAgent -> GuestSystem.IPHONE
        "iPad" in userAgent -> GuestSystem.IPAD
        "Android" in userAgent -> GuestSystem.ANDROID
        "Windows" in userAgent -> GuestSystem.WINDOWS
        "Macintosh" in userAgent || "Mac OS X" in userAgent -> GuestSystem.MAC
        "Linux" in userAgent -> GuestSystem.LINUX
        else -> null
    }
    val rawModel = if (system == GuestSystem.ANDROID) ANDROID_MODEL.find(userAgent)?.groupValues?.get(1)?.trim().orEmpty() else ""
    val isReduced = system == GuestSystem.ANDROID && rawModel == "K"
    val version = when (system) {
        GuestSystem.ANDROID -> if (isReduced) "" else ANDROID_VERSION.find(userAgent)?.groupValues?.get(1)
        GuestSystem.IPHONE, GuestSystem.IPAD -> appleVersionOf(userAgent)
        else -> null
    }.orEmpty()
    val model = if (system == GuestSystem.ANDROID && !isReduced) androidModelOf(rawModel) else ""

    val browser = when {
        system == GuestSystem.ANDROID && "; wv)" in userAgent -> GuestBrowser.WEBVIEW
        "SamsungBrowser" in userAgent -> GuestBrowser.SAMSUNG
        "EdgA" in userAgent || "EdgiOS" in userAgent || "Edg/" in userAgent -> GuestBrowser.EDGE
        "OPR/" in userAgent || "OPT/" in userAgent -> GuestBrowser.OPERA
        "Firefox" in userAgent || "FxiOS" in userAgent -> GuestBrowser.FIREFOX
        "CriOS" in userAgent || "Chrome/" in userAgent -> GuestBrowser.CHROME
        "Safari" in userAgent -> GuestBrowser.SAFARI
        else -> null
    }
    return GuestDevice(system, version, model, browser)
}

/**
 * The iOS major version. Safari's "Version/26" is the real one from iOS 26 on,
 * where the OS field stays at 18_6; an 18_6 with no Version (the sign-in
 * window) may be either, so it is left out.
 */
private fun appleVersionOf(userAgent: String): String? {
    val os = APPLE_VERSION.find(userAgent)?.groupValues ?: return null
    val safari = SAFARI_VERSION.find(userAgent)?.groupValues?.get(1)?.toIntOrNull()
    val isFrozen = os[1] == "18" && os[2] == "6"
    return when {
        safari != null && safari >= 26 -> safari.toString()
        isFrozen -> null
        else -> os[1]
    }
}

private fun androidModelOf(token: String): String {
    // Samsung Internet writes "SAMSUNG SM-G973F"; the code is what the table knows.
    val model = token.removePrefix("SAMSUNG ").removePrefix("samsung ").trim()
    return when {
        model.equals("wv", ignoreCase = true) || model.equals("K", ignoreCase = true) -> ""
        PLAIN_MODEL.matches(model) -> model
        else -> ""
    }
}

/**
 * Turns the name a device gave the hotspot when it joined (its DHCP host name)
 * into one to call the guest by: dashes and underscores become spaces, so
 * Galaxy-A54-5G reads Galaxy A54 5G. Names a device makes up by itself say
 * nothing about its owner and count as no name: Windows' DESKTOP-7H2K9LQ, old
 * Android's android-1a2b3c4d, and a bare iPhone or iPad. Anything that is not
 * plain letters, digits and a few separators is dropped too.
 */
fun guestNameOf(hostname: String?): String? {
    val raw = hostname?.trim().orEmpty()
    if (!PLAIN_HOST_NAME.matches(raw)) return null
    if (GENERATED_HOST_NAMES.any { pattern -> pattern.matches(raw) }) return null
    return raw.replace('-', ' ').replace('_', ' ').replace(SPACES, " ").trim().ifEmpty { null }
}

private val PLAIN_HOST_NAME = Regex("""[\p{L}\p{N}][\p{L}\p{N} ._'-]{0,39}""")
private val SPACES = Regex(" {2,}")
private val GENERATED_HOST_NAMES = listOf(
    Regex("""(?i)(desktop|laptop|win|pc)-[a-z0-9]{5,}"""),
    Regex("""(?i)android[-_][0-9a-f]{6,}"""),
    Regex("""(?i)iphone|ipad|ipod|localhost|unknown|null|none"""),
)

/** How the joke page calls the guest. */
sealed interface GuestCall {
    /** By the name their device gave: "يا Ahmed". */
    data class Name(val name: String) : GuestCall

    /** As the owner of an Apple device, which never names its model. */
    data class Apple(val system: GuestSystem) : GuestCall

    /** As the owner of their model, by the name it is sold under when known. */
    data class Model(val model: String) : GuestCall

    /** Nothing to call them by: the heading stays as it is. */
    object Nobody : GuestCall
}

/** The name first, then an iPhone or iPad, then the model, else nothing. */
fun guestCallOf(name: String?, device: GuestDevice, modelName: String): GuestCall {
    val system = device.system
    return when {
        name != null -> GuestCall.Name(name)
        system != null && (system == GuestSystem.IPHONE || system == GuestSystem.IPAD) -> GuestCall.Apple(system)
        modelName.isNotEmpty() -> GuestCall.Model(modelName)
        else -> GuestCall.Nobody
    }
}

private val DHCP_LEASE_BY_MAC =
    Regex("""hwAddr: ([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5}), netAddr: \d{1,3}(?:\.\d{1,3}){3}/\d+, expTime: -?\d+,\s*hostname: ([^\s,]*)""")

/**
 * Host names by Wi-Fi hardware address (lower case), from the same DHCP log.
 * This is the reliable way to name a device: an IP address can pass from one
 * device to another, its hardware address cannot. A device's newest lease
 * wins; one that gave no name maps to null.
 */
fun parseDhcpNamesByMac(log: String): Map<String, String?> {
    val names = LinkedHashMap<String, String?>()
    for (match in DHCP_LEASE_BY_MAC.findAll(log)) {
        val (mac, hostname) = match.destructured
        names[mac.lowercase()] = hostname.takeIf { it.isNotEmpty() && it != "null" }
    }
    return names
}

private val DHCP_LEASE = Regex("""netAddr: (\d{1,3}(?:\.\d{1,3}){3})/\d+, expTime: -?\d+,\s*hostname: ([^\s,]*)""")

/**
 * Host names by IPv4 address, read from the hotspot's DHCP server log as
 * `dumpsys network_stack` prints it. The log runs oldest to newest, so a later
 * lease for the same address replaces an earlier one, and a lease without a
 * name clears it: the address may have gone to another device.
 */
fun parseDhcpHostnames(log: String): Map<String, String> {
    val names = LinkedHashMap<String, String>()
    for (match in DHCP_LEASE.findAll(log)) {
        val (address, hostname) = match.destructured
        if (hostname.isEmpty() || hostname == "null") names.remove(address) else names[address] = hostname
    }
    return names
}

private val MAC_ADDRESS = Regex("""[0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5}""")

/** A Wi-Fi hardware address written as six pairs: 7e:27:ae:03:65:f4. */
fun isMacAddress(value: String): Boolean = MAC_ADDRESS.matches(value)

/** A guest's address as the socket reports it, without the IPv4-mapped IPv6 prefix. */
fun plainGuestAddress(address: String): String = address.removePrefix("::ffff:")
