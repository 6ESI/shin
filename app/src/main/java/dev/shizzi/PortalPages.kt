package dev.shizzi

/**
 * The pages guests see. Each is one self-contained HTML document: guests have
 * no internet while they read it, so nothing loads from anywhere else. Light
 * and dark follow the guest's phone through prefers-color-scheme.
 *
 * Arabic pages are right to left. Every value that mixes scripts or carries
 * digits and punctuation (an address, a model code, a time) sits in its own
 * <bdi> so its direction cannot reorder the text around it.
 */
object PortalPages {

    /**
     * What the joke page tells a guest about their own visit. [name] is what
     * their device called itself when it joined, already cleaned by
     * [guestNameOf]; [modelName] is the name their model is sold under, or the
     * model code when the built-in list does not know it.
     */
    data class Visit(
        val address: String,
        val device: GuestDevice,
        val attempts: Int,
        val hour: Int,
        val minute: Int,
        val name: String? = null,
        val modelName: String = device.model,
        /** The Wi-Fi hardware address the device uses on this hotspot. */
        val mac: String? = null,
    )

    /** What the owner set up that the page draws besides its own parts. */
    data class Extras(
        /** The page's parts and the owner's blocks, top to bottom. */
        val pieces: List<PortalPiece>,
        /** Where media files are fetched from: the server's /media/ for guests, a folder for the preview. */
        val mediaPrefix: String = "/media/",
        /** A message from the owner to this guest, shown at the top. */
        val note: String? = null,
        /** The editor's preview: videos are drawn as their still picture with a play mark. */
        val isPreview: Boolean = false,
    )

    fun login(
        language: PortalLanguage,
        isWrong: Boolean,
        theme: PortalTheme? = null,
        extras: Extras = Extras(PortalLayout.defaultPieces(PortalPageKind.LOGIN)),
    ): String {
        val text = LoginText.of(language)
        val error = if (isWrong) """<p class="error" role="alert">${text.wrong}</p>""" else ""
        val parts = extras.pieces.joinToString("\n") { piece ->
            when (piece) {
                is PortalPiece.Custom -> blockHtml(piece.block, language, extras.mediaPrefix, extras.isPreview)
                is PortalPiece.Builtin -> when (piece.part) {
                    BuiltinPart.LOGIN_HEADER -> """
                        <header class="hero">
                          ${tools(language, theme)}
                          <div class="ring">$WIFI_ICON</div>
                          <h1 dir="ltr">Free Public Wi-Fi</h1>
                          <p>${text.tagline}</p>
                        </header>"""
                    BuiltinPart.LOGIN_CARD -> """
                        <main class="card">
                          <h2>${text.title}</h2>
                          <p class="sub">${text.description}</p>
                          <form method="post" action="/login?${choiceQuery(language, theme)}" autocomplete="off" data-swap>
                            <label for="p">${text.label}</label>
                            <input id="p" name="p" type="password" inputmode="text" required autofocus>
                            $error
                            <button type="submit">${text.connect}</button>
                          </form>
                          <p class="secure">$LOCK_ICON<span>${text.secure}</span></p>
                        </main>"""
                    BuiltinPart.LOGIN_FOOT -> """<p class="foot">${text.terms}</p>"""
                    else -> ""
                }
            }
        }
        return page(language, theme, noteHtml(extras.note) + parts + "\n" + PAGE_SCRIPT)
    }

    fun joke(
        language: PortalLanguage,
        visit: Visit,
        theme: PortalTheme? = null,
        extras: Extras = Extras(PortalLayout.defaultPieces(PortalPageKind.JOKE)),
    ): String {
        val text = JokeText.of(language)
        val call = guestCallOf(visit.name, visit.device, visit.modelName)
        val rows = buildList {
            add(row(text.address, bdi(visit.address, "ltr")))
            visit.mac?.let { add(row(text.mac, bdi(it, "ltr"))) }
            visit.name?.let { add(row(text.name, bdi(it, "ltr"))) }
            if (visit.modelName.isNotEmpty()) add(row(text.model, bdi(visit.modelName, "ltr")))
            describeDevice(visit.device, language)?.let { add(row(text.type, bdi(it, text.direction))) }
            add(row(text.time, bdi(formatTime(visit.hour, visit.minute, language), text.direction)))
            add(row(text.attempts, bdi(countAttempts(visit.attempts, language), text.direction)))
        }.joinToString("\n")

        val parts = extras.pieces.joinToString("\n") { piece ->
            when (piece) {
                is PortalPiece.Custom -> blockHtml(piece.block, language, extras.mediaPrefix, extras.isPreview)
                is PortalPiece.Builtin -> when (piece.part) {
                    BuiltinPart.JOKE_MEDIA -> """<div class="media" aria-hidden="true">&#x1F639;</div>"""
                    BuiltinPart.JOKE_PUNCHLINE -> """<h1 class="punch">${text.punchline}</h1>"""
                    BuiltinPart.JOKE_ALERT -> """
                        <section class="alert">
                          <h2>$WARNING_ICON<span>${text.weKnow}${callText(call, language)}</span></h2>
                          $rows
                        </section>"""
                    BuiltinPart.JOKE_BACK -> """<a class="back" href="/?${choiceQuery(language, theme)}">${text.back}</a>"""
                    else -> ""
                }
            }
        }
        return page(
            language,
            theme,
            noteHtml(extras.note) + """<main class="joke">""" + parts + "</main>\n" + PAGE_SCRIPT,
        )
    }

    /**
     * One of the owner's blocks. Text keeps its line breaks and is escaped;
     * pictures and videos come from the portal's own media folder, so the
     * guest needs no internet to see them.
     */
    internal fun blockHtml(
        block: PortalBlock,
        language: PortalLanguage,
        mediaPrefix: String,
        isPreview: Boolean = false,
    ): String = when (block.kind) {
        BlockKind.TEXT -> {
            if (block.text.isBlank()) {
                ""
            } else {
                val size = when (block.size) {
                    TextSize.SMALL -> "s-s"
                    TextSize.MEDIUM -> "s-m"
                    TextSize.LARGE -> "s-l"
                }
                val color = when (block.color) {
                    BlockColor.NORMAL -> ""
                    BlockColor.RED -> " c-red"
                    BlockColor.BLUE -> " c-blue"
                    BlockColor.MUTED -> " c-muted"
                }
                val bold = if (block.isBold) " b" else ""
                val body = escapeHtml(block.text.trim()).replace("\r\n", "\n").replace("\n", "<br>")
                """<p class="blk txt $size$bold$color" dir="auto">$body</p>"""
            }
        }
        BlockKind.IMAGE ->
            if (!isPortalMediaName(block.media)) "" else """<img class="blk img" src="$mediaPrefix${block.media}" alt="">"""
        BlockKind.VIDEO -> {
            val poster = "$mediaPrefix${posterName(block.media)}"
            if (!isPortalMediaName(block.media)) {
                ""
            } else if (isPreview) {
                // An embedded page viewer may not draw a playing video inside a small framed
                // box, so the editor shows the video's still picture and a play mark.
                """<div class="blk vidbox still"><img class="vid" src="$poster" alt="" onerror="this.style.visibility='hidden'">""" +
                    """<span class="playmark" aria-hidden="true">&#9654;</span></div>"""
            } else {
                val loop = if (block.loops) " loop" else ""
                val quiet = if (block.hasSound) "" else " muted autoplay"
                val sound = if (block.hasSound) "1" else "0"
                val unmute = if (language == PortalLanguage.ARABIC) "اضغط للصوت" else "Tap for sound"
                """<div class="blk vidbox"><video class="vid" src="$mediaPrefix${block.media}" poster="$poster" playsinline webkit-playsinline preload="auto" controls$loop$quiet data-sound="$sound"></video>""" +
                    """<button type="button" class="unmute" hidden>$SPEAKER_ICON<span>$unmute</span></button></div>"""
            }
        }
    }

    private fun noteHtml(note: String?): String =
        if (note.isNullOrBlank()) "" else """<div class="note" role="status" dir="auto">${escapeHtml(note.trim()).replace("\n", "<br>")}</div>""" + "\n"

    fun opened(language: PortalLanguage, theme: PortalTheme? = null): String {
        val text = OpenedText.of(language)
        return page(
            language,
            theme,
            """
            <header class="hero">
              <div class="ring">$CHECK_ICON</div>
              <h1>${text.title}</h1>
              <p>${text.body}</p>
            </header>
            <p class="foot">${text.hint}</p>
            """,
        )
    }

    /**
     * What follows "نعرف من أنت" / "We know who you are": the guest's device
     * name, "owner of" their iPhone or model, or nothing. Values a device sent
     * sit in their own <bdi>, so a Latin name cannot reorder the Arabic around it.
     */
    internal fun callText(call: GuestCall, language: PortalLanguage): String {
        val isArabic = language == PortalLanguage.ARABIC
        return when (call) {
            is GuestCall.Name -> if (isArabic) " يا ${plainBdi(call.name)}" else ", ${plainBdi(call.name)}"
            is GuestCall.Apple -> {
                val isPad = call.system == GuestSystem.IPAD
                when {
                    isArabic && isPad -> " يا صاحب الآيباد"
                    isArabic -> " يا صاحب الآيفون"
                    isPad -> ", iPad owner"
                    else -> ", iPhone owner"
                }
            }
            is GuestCall.Model -> if (isArabic) " يا صاحب ${plainBdi(call.model)}" else ", ${plainBdi(call.model)} owner"
            GuestCall.Nobody -> ""
        }
    }

    private fun plainBdi(value: String) = "<bdi>${escapeHtml(value)}</bdi>"

    /**
     * The two buttons at the top of the sign-in page: dark or light, and the
     * other language. They are plain links, so they work without scripts; the
     * server remembers the pick in a cookie. Both theme links are in the page
     * and the stylesheet shows the one that switches away from what the guest
     * sees now, whether that came from their phone or from an earlier pick.
     */
    private fun tools(language: PortalLanguage, theme: PortalTheme?): String {
        val text = ToolsText.of(language)
        val other = if (language == PortalLanguage.ARABIC) PortalLanguage.ENGLISH else PortalLanguage.ARABIC
        val otherDir = if (other == PortalLanguage.ARABIC) "rtl" else "ltr"
        return """<div class="tools">""" +
            """<a class="pill icon to-dark" href="/?${choiceQuery(language, PortalTheme.DARK)}" aria-label="${text.toDark}" title="${text.toDark}">$MOON_ICON</a>""" +
            """<a class="pill icon to-light" href="/?${choiceQuery(language, PortalTheme.LIGHT)}" aria-label="${text.toLight}" title="${text.toLight}">$SUN_ICON</a>""" +
            """<a class="pill" href="/?${choiceQuery(other, theme)}" lang="${other.key}" dir="$otherDir" hreflang="${other.key}">${text.otherLanguage}</a>""" +
            """</div>"""
    }

    /** The query that carries the guest's pick to the next page, escaped for an attribute. */
    private fun choiceQuery(language: PortalLanguage, theme: PortalTheme?): String =
        "lang=${language.key}" + theme?.let { "&amp;theme=${it.key}" }.orEmpty()

    private fun page(language: PortalLanguage, theme: PortalTheme?, body: String): String {
        val isArabic = language == PortalLanguage.ARABIC
        val lang = if (isArabic) "ar" else "en"
        val dir = if (isArabic) "rtl" else "ltr"
        val picked = theme?.let { """ data-theme="${it.key}"""" }.orEmpty()
        return """<!doctype html>
<html lang="$lang" dir="$dir"$picked>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="light dark">
<title>Free Public Wi-Fi</title>
<style>$STYLE</style>
</head>
<body>
${body.trimIndent()}
</body>
</html>
"""
    }

    private fun row(label: String, value: String) =
        """<div class="row"><span class="label">$label</span>$value</div>"""

    private fun bdi(value: String, direction: String) =
        """<bdi class="value" dir="$direction">${escapeHtml(value)}</bdi>"""

    internal fun describeDevice(device: GuestDevice, language: PortalLanguage): String? {
        val isArabic = language == PortalLanguage.ARABIC
        val system = device.system?.let { system ->
            val name = if (isArabic) arabicSystemName(system) else englishSystemName(system)
            val version = device.systemVersion
            when {
                version.isEmpty() -> name
                system == GuestSystem.IPHONE || system == GuestSystem.IPAD -> "$name · iOS $version"
                else -> "$name $version"
            }
        }
        val browser = device.browser?.let { if (isArabic) arabicBrowserName(it) else englishBrowserName(it) }
        return listOfNotNull(system, browser).joinToString(" · ").ifEmpty { null }
    }

    private fun arabicSystemName(system: GuestSystem) = when (system) {
        GuestSystem.ANDROID -> "أندرويد"
        GuestSystem.IPHONE -> "آيفون"
        GuestSystem.IPAD -> "آيباد"
        GuestSystem.WINDOWS -> "ويندوز"
        GuestSystem.MAC -> "ماك"
        GuestSystem.LINUX -> "لينكس"
    }

    private fun englishSystemName(system: GuestSystem) = when (system) {
        GuestSystem.ANDROID -> "Android"
        GuestSystem.IPHONE -> "iPhone"
        GuestSystem.IPAD -> "iPad"
        GuestSystem.WINDOWS -> "Windows"
        GuestSystem.MAC -> "Mac"
        GuestSystem.LINUX -> "Linux"
    }

    private fun arabicBrowserName(browser: GuestBrowser) = when (browser) {
        GuestBrowser.SAMSUNG -> "متصفح سامسونج"
        GuestBrowser.EDGE -> "إيدج"
        GuestBrowser.OPERA -> "أوبرا"
        GuestBrowser.FIREFOX -> "فايرفوكس"
        GuestBrowser.CHROME -> "كروم"
        GuestBrowser.SAFARI -> "سفاري"
        GuestBrowser.WEBVIEW -> "نافذة تسجيل الدخول"
    }

    private fun englishBrowserName(browser: GuestBrowser) = when (browser) {
        GuestBrowser.SAMSUNG -> "Samsung Internet"
        GuestBrowser.EDGE -> "Edge"
        GuestBrowser.OPERA -> "Opera"
        GuestBrowser.FIREFOX -> "Firefox"
        GuestBrowser.CHROME -> "Chrome"
        GuestBrowser.SAFARI -> "Safari"
        GuestBrowser.WEBVIEW -> "Sign-in window"
    }

    /** 12-hour time with Western digits: "10:42 مساءً" or "10:42 PM". */
    internal fun formatTime(hour: Int, minute: Int, language: PortalLanguage): String {
        val twelve = if (hour % 12 == 0) 12 else hour % 12
        val clock = "$twelve:${minute.toString().padStart(2, '0')}"
        val isMorning = hour < 12
        return when (language) {
            PortalLanguage.ARABIC -> if (isMorning) "$clock صباحًا" else "$clock مساءً"
            PortalLanguage.ENGLISH -> if (isMorning) "$clock AM" else "$clock PM"
        }
    }

    /** Counts tries with Arabic's own forms for one, two, a few and many. */
    internal fun countAttempts(count: Int, language: PortalLanguage): String = when (language) {
        PortalLanguage.ARABIC -> when {
            count <= 1 -> "مرة واحدة"
            count == 2 -> "مرتان"
            count <= 10 -> "$count مرات"
            else -> "$count مرة"
        }
        PortalLanguage.ENGLISH -> if (count <= 1) "1 time" else "$count times"
    }

    internal fun escapeHtml(value: String): String = buildString(value.length) {
        for (character in value) {
            when (character) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(character)
            }
        }
    }

    private class LoginText(
        val tagline: String,
        val title: String,
        val description: String,
        val label: String,
        val connect: String,
        val wrong: String,
        val secure: String,
        val terms: String,
    ) {
        companion object {
            fun of(language: PortalLanguage) = when (language) {
                PortalLanguage.ARABIC -> LoginText(
                    tagline = "إنترنت مجاني وسريع",
                    title = "تسجيل الدخول",
                    description = "اكتب كلمة السر للاتصال بالإنترنت",
                    label = "كلمة السر",
                    connect = "اتصال",
                    wrong = "كلمة السر غير صحيحة. حاول مرة ثانية.",
                    secure = "اتصال آمن ومشفّر",
                    terms = "بالاتصال أنت توافق على شروط الاستخدام",
                )
                PortalLanguage.ENGLISH -> LoginText(
                    tagline = "Free and fast internet",
                    title = "Sign in",
                    description = "Enter the password to connect",
                    label = "Password",
                    connect = "Connect",
                    wrong = "Wrong password. Please try again.",
                    secure = "Secure, encrypted connection",
                    terms = "By connecting you agree to the terms of use",
                )
            }
        }
    }

    private class JokeText(
        val direction: String,
        val punchline: String,
        val weKnow: String,
        val address: String,
        val mac: String,
        val name: String,
        val model: String,
        val type: String,
        val time: String,
        val attempts: String,
        val back: String,
    ) {
        companion object {
            fun of(language: PortalLanguage) = when (language) {
                PortalLanguage.ARABIC -> JokeText(
                    direction = "rtl",
                    punchline = "منك صدق تشتي نت مجاني؟",
                    weKnow = "نعرف من أنت",
                    address = "عنوانك",
                    mac = "العنوان الفعلي (MAC)",
                    name = "اسم جهازك",
                    model = "موديل جهازك",
                    type = "نوع جهازك",
                    time = "وقت دخولك",
                    attempts = "محاولاتك",
                    back = "رجوع",
                )
                PortalLanguage.ENGLISH -> JokeText(
                    direction = "ltr",
                    punchline = "Did you really want free Wi-Fi?",
                    weKnow = "We know who you are",
                    address = "Your IP",
                    mac = "Physical address (MAC)",
                    name = "Device name",
                    model = "Model",
                    type = "Type",
                    time = "Time",
                    attempts = "Attempts",
                    back = "Back",
                )
            }
        }
    }

    private class ToolsText(val toDark: String, val toLight: String, val otherLanguage: String) {
        companion object {
            fun of(language: PortalLanguage) = when (language) {
                PortalLanguage.ARABIC -> ToolsText(toDark = "الوضع الداكن", toLight = "الوضع الفاتح", otherLanguage = "English")
                PortalLanguage.ENGLISH -> ToolsText(toDark = "Dark mode", toLight = "Light mode", otherLanguage = "عربي")
            }
        }
    }

    private class OpenedText(val title: String, val body: String, val hint: String) {
        companion object {
            fun of(language: PortalLanguage) = when (language) {
                PortalLanguage.ARABIC -> OpenedText(
                    title = "تم الاتصال",
                    body = "الإنترنت مفتوح الآن",
                    hint = "إذا بقيت هذه الصفحة ظاهرة، أغلقها وابدأ التصفح.",
                )
                PortalLanguage.ENGLISH -> OpenedText(
                    title = "You're connected",
                    body = "The internet is open now",
                    hint = "If this page stays open, close it and start browsing.",
                )
            }
        }
    }

    private const val WIFI_ICON =
        """<svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12.55a11 11 0 0 1 14.08 0"/><path d="M1.42 9a16 16 0 0 1 21.16 0"/><path d="M8.53 16.11a6 6 0 0 1 6.95 0"/><circle cx="12" cy="20" r="1"/></svg>"""

    private const val CHECK_ICON =
        """<svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 6 9 17l-5-5"/></svg>"""

    private const val LOCK_ICON =
        """<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>"""

    private const val SPEAKER_ICON =
        """<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M11 5 6 9H2v6h4l5 4Z"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/><path d="M19.07 4.93a10 10 0 0 1 0 14.14"/></svg>"""

    /**
     * The pages' only script, inline so nothing loads from outside. The sign-in
     * form goes out in the background and the answer replaces the page, so the
     * guest's tap on Connect still counts when the joke page's video starts:
     * phones let a video play with sound only right after a tap. If the phone
     * refuses anyway, the video plays muted and a "tap for sound" button shows.
     * Without scripts the form and the video still work the plain way.
     */
    private const val PAGE_SCRIPT = """<script>
(function(){
var f=document.querySelector('form[data-swap]');
if(f&&window.fetch&&window.URLSearchParams&&window.FormData){
f.addEventListener('submit',function(e){
e.preventDefault();
var b=f.querySelector('button[type=submit]');if(b){b.disabled=true;}
fetch(f.action,{method:'POST',body:new URLSearchParams(new FormData(f)),credentials:'same-origin'})
.then(function(r){return r.text();})
.then(function(h){document.open();document.write(h);document.close();})
.catch(function(){if(b){b.disabled=false;}f.submit();});
});
}
var vs=document.querySelectorAll('video[data-sound="1"]');
for(var i=0;i<vs.length;i++){(function(v){
var u=v.parentNode.querySelector('.unmute');
v.muted=false;
var p=v.play();
if(p&&p.catch){p.catch(function(){v.muted=true;var q=v.play();if(q&&q.catch){q.catch(function(){});}if(u){u.hidden=false;}});}
v.addEventListener('volumechange',function(){if(!v.muted&&u){u.hidden=true;}});
if(u){u.addEventListener('click',function(){v.muted=false;var q=v.play();if(q&&q.catch){q.catch(function(){});}u.hidden=true;});}
})(vs[i]);}
})();
</script>"""

    private const val WARNING_ICON =
        """<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 9v4"/><path d="M12 17h.01"/><path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z"/></svg>"""

    private const val MOON_ICON =
        """<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/></svg>"""

    private const val SUN_ICON =
        """<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="m17.66 17.66 1.41 1.41"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.34 17.66-1.41 1.41"/><path d="m19.07 4.93-1.41 1.41"/></svg>"""

    private const val LIGHT_COLOURS =
        "--bg:#eef1f6;--hero:#1d4ed8;--hero-fg:#ffffff;--ring:rgba(255,255,255,.18);--card:#ffffff;--card-edge:transparent;--fg:#0f172a;--sub:#475569;--field:#f8fafc;--line:#cbd5e1;--foot:#556274;--accent:#1d4ed8;--error:#b91c1c;--alert:#dc2626;--alert-bg:#fef2f2;--shadow:rgba(2,6,23,.12)"

    private const val DARK_COLOURS =
        "--bg:#0b1120;--hero:#0f1b3a;--hero-fg:#e8eefb;--ring:rgba(96,165,250,.18);--card:#121a2e;--card-edge:#24324d;--fg:#e8eefb;--sub:#9fb0c7;--field:#0b1120;--line:#2b3a55;--foot:#8595ad;--accent:#2563eb;--error:#f87171;--alert:#f87171;--alert-bg:#1a0a0a;--shadow:rgba(0,0,0,.45)"

    // Colours match the approved design (model A). Dark values were checked for
    // contrast: body text and labels pass 4.5:1 on their backgrounds. The page
    // follows the phone unless the guest picked a look with the page's button,
    // which sets data-theme on <html> and wins over the phone either way.
    private val STYLE = """
:root{$LIGHT_COLOURS}
@media (prefers-color-scheme:dark){:root:not([data-theme=light]){$DARK_COLOURS}}
:root[data-theme=dark]{$DARK_COLOURS;color-scheme:dark}
:root[data-theme=light]{color-scheme:light}
*{box-sizing:border-box}
html,body{margin:0;min-height:100%;background:var(--bg);color:var(--fg)}
body{font-family:system-ui,-apple-system,"Segoe UI",Roboto,"Noto Sans Arabic","Noto Sans",Tahoma,sans-serif;line-height:1.5;max-width:520px;margin:0 auto}
.hero{background:var(--hero);color:var(--hero-fg);padding:40px 24px 56px;text-align:center}
.hero h1{margin:12px 0 4px;font-size:26px;font-weight:700}
.hero p{margin:0;font-size:15px;opacity:.92}
.ring{width:66px;height:66px;border-radius:50%;background:var(--ring);display:inline-flex;align-items:center;justify-content:center}
.tools{display:flex;justify-content:flex-end;gap:8px;margin:-26px -10px 14px}
.pill{min-width:44px;height:44px;padding:0 16px;border-radius:22px;background:var(--ring);color:var(--hero-fg);display:inline-flex;align-items:center;justify-content:center;text-decoration:none;font-size:14px;font-weight:700}
.pill.icon{padding:0}
.pill:focus-visible{outline:2px solid var(--hero-fg);outline-offset:2px}
.to-light{display:none}
@media (prefers-color-scheme:dark){:root:not([data-theme=light]) .to-dark{display:none}:root:not([data-theme=light]) .to-light{display:inline-flex}}
:root[data-theme=dark] .to-dark{display:none}
:root[data-theme=dark] .to-light{display:inline-flex}
.card{margin:16px 20px 0;background:var(--card);border:1px solid var(--card-edge);border-radius:16px;box-shadow:0 8px 28px var(--shadow);padding:26px 22px}
.hero+.card{margin-top:-32px}
.card h2{margin:0;font-size:20px}
.sub{margin:6px 0 18px;font-size:14px;color:var(--sub)}
form{display:flex;flex-direction:column;gap:10px}
label{font-size:14px;font-weight:600}
input{height:52px;border:1.5px solid var(--line);border-radius:10px;padding:0 14px;font:inherit;font-size:17px;background:var(--field);color:var(--fg);width:100%}
input:focus{outline:2px solid var(--accent);outline-offset:1px;border-color:var(--accent)}
button{height:54px;border:0;border-radius:10px;background:var(--accent);color:#fff;font:inherit;font-size:17px;font-weight:700;cursor:pointer;margin-top:4px}
.error{margin:0;color:var(--error);font-size:14px;font-weight:600}
.secure{display:flex;align-items:center;gap:8px;margin:16px 0 0;font-size:13px;color:var(--sub)}
.foot{margin:0;padding:22px 24px 28px;text-align:center;font-size:12px;color:var(--foot)}
.joke{padding:20px;display:flex;flex-direction:column;gap:16px}
.media{height:220px;border-radius:18px;background:var(--card);border:1px solid var(--line);display:flex;align-items:center;justify-content:center;font-size:96px}
.punch{margin:0;font-size:28px;line-height:1.35;text-align:center}
.alert{background:var(--alert-bg);border:1.5px solid var(--alert);border-radius:16px;padding:16px 18px;display:flex;flex-direction:column;gap:11px}
.alert h2{display:flex;align-items:center;gap:8px;margin:0;color:var(--alert);font-size:16px}
.row{display:flex;justify-content:space-between;align-items:center;gap:12px;font-size:14px}
.label{color:var(--sub)}
.value{font-weight:600;text-align:end}
.back{height:52px;border:1.5px solid var(--line);border-radius:12px;color:var(--fg);text-decoration:none;font-weight:600;display:flex;align-items:center;justify-content:center}
[hidden]{display:none!important}
.blk{margin:16px 20px 0}
.joke .blk{margin:0}
.txt{line-height:1.6;text-align:center;overflow-wrap:anywhere}
.s-s{font-size:14px}.s-m{font-size:18px}.s-l{font-size:26px;line-height:1.35}
.b{font-weight:700}
.c-red{color:var(--alert)}.c-blue{color:var(--accent)}.c-muted{color:var(--sub)}
.img{display:block;width:calc(100% - 40px);height:auto;border-radius:14px}
.joke .img{width:100%}
.vidbox{position:relative}
.vid{display:block;width:100%;max-height:70vh;border-radius:18px;background:#000}
.still{min-height:180px;border-radius:18px;background:#000}
.still .vid{height:auto;object-fit:cover}
.playmark{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;font-size:54px;color:#fff;text-shadow:0 2px 12px rgba(0,0,0,.7);pointer-events:none}
.unmute{position:absolute;bottom:56px;inset-inline-end:12px;height:44px;margin:0;padding:0 16px;border-radius:22px;display:inline-flex;align-items:center;gap:8px;font-size:15px;box-shadow:0 4px 14px rgba(0,0,0,.35)}
.note{margin:12px 20px 0;padding:12px 14px;border-radius:12px;background:var(--card);border:1.5px solid var(--accent);color:var(--fg);font-weight:600;line-height:1.6}
""".trimIndent().replace("\n", "")
}
