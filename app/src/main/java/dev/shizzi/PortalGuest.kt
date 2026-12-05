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
enum class PortalLanguage { ARABIC, ENGLISH }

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

enum class GuestBrowser { SAMSUNG, EDGE, OPERA, FIREFOX, CHROME, SAFARI }

private val ANDROID_VERSION = Regex("""Android (\d+(?:\.\d+)?)""")
private val APPLE_VERSION = Regex("""OS (\d+)[_.]\d""")

// The model sits after the Android version: "Android 14; SM-A546E Build/..." or
// "Android 14; SM-A546E)". Chrome's reduced User-Agent writes "K" instead.
private val ANDROID_MODEL = Regex("""Android [\d.]+; ([^;)]+?)(?: Build/[^;)]*)?[;)]""")
private val PLAIN_MODEL = Regex("""^[A-Za-z0-9][A-Za-z0-9 ._+-]{1,39}$""")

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
    val version = when (system) {
        GuestSystem.ANDROID -> ANDROID_VERSION.find(userAgent)?.groupValues?.get(1)
        GuestSystem.IPHONE, GuestSystem.IPAD -> APPLE_VERSION.find(userAgent)?.groupValues?.get(1)
        else -> null
    }.orEmpty()
    val model = if (system == GuestSystem.ANDROID) androidModelOf(userAgent) else ""

    val browser = when {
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

private fun androidModelOf(userAgent: String): String {
    val model = ANDROID_MODEL.find(userAgent)?.groupValues?.get(1)?.trim().orEmpty()
    return when {
        model == "K" || model.equals("wv", ignoreCase = true) -> ""
        PLAIN_MODEL.matches(model) -> model
        else -> ""
    }
}
