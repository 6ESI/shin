package dev.shizzi

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** The guest pages the owner can arrange in the editor. */
enum class PortalPageKind { LOGIN, JOKE }

/**
 * The parts every page is built from. They keep their own look and text; the
 * owner can move his own blocks between them, and hide the ones marked
 * [isRemovable] (the joke page's cat placeholder, for his own video).
 */
enum class BuiltinPart(val page: PortalPageKind, val isRemovable: Boolean) {
    LOGIN_HEADER(PortalPageKind.LOGIN, isRemovable = false),
    LOGIN_CARD(PortalPageKind.LOGIN, isRemovable = false),
    LOGIN_FOOT(PortalPageKind.LOGIN, isRemovable = true),
    JOKE_MEDIA(PortalPageKind.JOKE, isRemovable = true),
    JOKE_PUNCHLINE(PortalPageKind.JOKE, isRemovable = true),
    JOKE_ALERT(PortalPageKind.JOKE, isRemovable = false),
    JOKE_BACK(PortalPageKind.JOKE, isRemovable = false),
}

enum class BlockKind { TEXT, IMAGE, VIDEO }

enum class TextSize { SMALL, MEDIUM, LARGE }

enum class BlockColor { NORMAL, RED, BLUE, MUTED }

/** One thing the owner added to a page: a text, a picture or a video. */
data class PortalBlock(
    val id: String,
    val kind: BlockKind,
    val text: String = "",
    val size: TextSize = TextSize.MEDIUM,
    val isBold: Boolean = false,
    val color: BlockColor = BlockColor.NORMAL,
    /** The file name under the portal's media folder, for pictures and videos. */
    val media: String = "",
    /** Videos: play with sound when the phone allows it. */
    val hasSound: Boolean = true,
    /** Videos: start again from the beginning when they end. */
    val loops: Boolean = true,
) {
    companion object {
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)
    }
}

/** A place on a page: one of the built-in parts or one of the owner's blocks. */
sealed interface PortalPiece {
    data class Builtin(val part: BuiltinPart) : PortalPiece
    data class Custom(val block: PortalBlock) : PortalPiece
}

/** How both pages are arranged, top to bottom. */
data class PortalLayout(
    val login: List<PortalPiece> = defaultPieces(PortalPageKind.LOGIN),
    val joke: List<PortalPiece> = defaultPieces(PortalPageKind.JOKE),
) {
    fun pieces(page: PortalPageKind): List<PortalPiece> = when (page) {
        PortalPageKind.LOGIN -> login
        PortalPageKind.JOKE -> joke
    }

    fun withPieces(page: PortalPageKind, pieces: List<PortalPiece>): PortalLayout = when (page) {
        PortalPageKind.LOGIN -> copy(login = pieces)
        PortalPageKind.JOKE -> copy(joke = pieces)
    }

    /** Every media file a block still uses, videos' still pictures included, so the store can delete the rest. */
    fun mediaInUse(): Set<String> = (login + joke)
        .mapNotNull { piece -> (piece as? PortalPiece.Custom)?.block?.takeIf { it.media.isNotEmpty() } }
        .flatMap { block -> if (block.kind == BlockKind.VIDEO) listOf(block.media, posterName(block.media)) else listOf(block.media) }
        .toSet()

    companion object {
        fun defaultPieces(page: PortalPageKind): List<PortalPiece> =
            BuiltinPart.entries.filter { it.page == page }.map { PortalPiece.Builtin(it) }
    }
}

/**
 * Where a new block goes: on the sign-in page under the header, on the joke
 * page at the very top, where the cat video belongs.
 */
fun PortalLayout.adding(page: PortalPageKind, block: PortalBlock): PortalLayout {
    val pieces = pieces(page).toMutableList()
    val at = when (page) {
        PortalPageKind.LOGIN -> pieces.indexOfFirst { it == PortalPiece.Builtin(BuiltinPart.LOGIN_HEADER) } + 1
        PortalPageKind.JOKE -> 0
    }
    pieces.add(at.coerceIn(0, pieces.size), PortalPiece.Custom(block))
    return withPieces(page, pieces)
}

/** Moves the piece at [index] one place up (negative [by]) or down (positive). */
fun PortalLayout.moving(page: PortalPageKind, index: Int, by: Int): PortalLayout {
    val pieces = pieces(page).toMutableList()
    val target = index + by
    if (index !in pieces.indices || target !in pieces.indices) return this
    val piece = pieces.removeAt(index)
    pieces.add(target, piece)
    return withPieces(page, pieces)
}

/** Removes the owner's block, or hides a built-in part that may be hidden. */
fun PortalLayout.removing(page: PortalPageKind, index: Int): PortalLayout {
    val pieces = pieces(page).toMutableList()
    val piece = pieces.getOrNull(index) ?: return this
    if (piece is PortalPiece.Builtin && !piece.part.isRemovable) return this
    pieces.removeAt(index)
    return withPieces(page, pieces)
}

/** Replaces the owner's block with the same id. */
fun PortalLayout.updating(page: PortalPageKind, block: PortalBlock): PortalLayout =
    withPieces(page, pieces(page).map { piece ->
        if (piece is PortalPiece.Custom && piece.block.id == block.id) PortalPiece.Custom(block) else piece
    })

/** The built-in parts the owner hid, which "show again" can bring back. */
fun PortalLayout.hiddenParts(page: PortalPageKind): List<BuiltinPart> {
    val shown = pieces(page).mapNotNull { (it as? PortalPiece.Builtin)?.part }.toSet()
    return BuiltinPart.entries.filter { it.page == page && it !in shown }
}

/** Shows a hidden built-in part again, in its usual place among the others. */
fun PortalLayout.restoring(page: PortalPageKind, part: BuiltinPart): PortalLayout {
    if (part.page != page) return this
    val pieces = pieces(page).toMutableList()
    if (PortalPiece.Builtin(part) in pieces) return this
    val order = BuiltinPart.entries
    val next = pieces.indexOfFirst { piece ->
        piece is PortalPiece.Builtin && order.indexOf(piece.part) > order.indexOf(part)
    }
    pieces.add(if (next < 0) pieces.size else next, PortalPiece.Builtin(part))
    return withPieces(page, pieces)
}

/** Fills in what an older or damaged file lacks: every page keeps its parts that cannot be hidden. */
fun PortalLayout.repaired(): PortalLayout {
    fun fix(page: PortalPageKind, pieces: List<PortalPiece>): List<PortalPiece> {
        val kept = pieces.filter { piece -> piece !is PortalPiece.Builtin || piece.part.page == page }
            .distinctBy { piece -> if (piece is PortalPiece.Builtin) piece.part.name else (piece as PortalPiece.Custom).block.id }
        var fixed = PortalLayout().withPieces(page, kept)
        for (part in BuiltinPart.entries.filter { it.page == page && !it.isRemovable }) {
            fixed = fixed.restoring(page, part)
        }
        return fixed.pieces(page)
    }
    return PortalLayout(login = fix(PortalPageKind.LOGIN, login), joke = fix(PortalPageKind.JOKE, joke))
}

/** The layout as the JSON the store keeps on disk. */
fun PortalLayout.toJson(): String = JSONObject()
    .put("version", 1)
    .put("login", piecesToJson(login))
    .put("joke", piecesToJson(joke))
    .toString()

/** Reads [toJson]'s output; anything unreadable falls back to the plain pages. */
fun portalLayoutOf(json: String?): PortalLayout {
    if (json.isNullOrBlank()) return PortalLayout()
    return runCatching {
        val root = JSONObject(json)
        PortalLayout(
            login = piecesOf(root.optJSONArray("login")) ?: PortalLayout.defaultPieces(PortalPageKind.LOGIN),
            joke = piecesOf(root.optJSONArray("joke")) ?: PortalLayout.defaultPieces(PortalPageKind.JOKE),
        ).repaired()
    }.getOrDefault(PortalLayout())
}

private fun piecesToJson(pieces: List<PortalPiece>): JSONArray {
    val array = JSONArray()
    for (piece in pieces) {
        when (piece) {
            is PortalPiece.Builtin -> array.put(JSONObject().put("builtin", piece.part.name))
            is PortalPiece.Custom -> {
                val block = piece.block
                array.put(
                    JSONObject()
                        .put("id", block.id)
                        .put("kind", block.kind.name)
                        .put("text", block.text)
                        .put("size", block.size.name)
                        .put("bold", block.isBold)
                        .put("color", block.color.name)
                        .put("media", block.media)
                        .put("sound", block.hasSound)
                        .put("loop", block.loops),
                )
            }
        }
    }
    return array
}

private fun piecesOf(array: JSONArray?): List<PortalPiece>? {
    if (array == null) return null
    val pieces = ArrayList<PortalPiece>()
    for (index in 0 until array.length()) {
        val item = array.optJSONObject(index) ?: continue
        val builtin = item.optString("builtin")
        if (builtin.isNotEmpty()) {
            BuiltinPart.entries.firstOrNull { it.name == builtin }?.let { pieces.add(PortalPiece.Builtin(it)) }
            continue
        }
        val kind = BlockKind.entries.firstOrNull { it.name == item.optString("kind") } ?: continue
        val media = item.optString("media")
        if (kind != BlockKind.TEXT && !isPortalMediaName(media)) continue
        pieces.add(
            PortalPiece.Custom(
                PortalBlock(
                    id = item.optString("id").ifEmpty { PortalBlock.newId() },
                    kind = kind,
                    text = item.optString("text"),
                    size = TextSize.entries.firstOrNull { it.name == item.optString("size") } ?: TextSize.MEDIUM,
                    isBold = item.optBoolean("bold"),
                    color = BlockColor.entries.firstOrNull { it.name == item.optString("color") } ?: BlockColor.NORMAL,
                    media = if (kind == BlockKind.TEXT) "" else media,
                    hasSound = item.optBoolean("sound", true),
                    loops = item.optBoolean("loop", true),
                ),
            ),
        )
    }
    return pieces
}

private val MEDIA_NAME = Regex("""[a-z0-9]{6,40}\.(jpg|jpeg|png|webp|gif|mp4|webm|3gp|mkv|mov)""")

/** A media file name the store made itself: safe to put in a URL and a path. */
fun isPortalMediaName(name: String): Boolean = MEDIA_NAME.matches(name)

/** The still picture saved next to a video, shown until it plays and in the editor's preview. */
fun posterName(video: String): String = video.substringBeforeLast('.') + "p.jpg"

/** The Content-Type a media file is served with. */
fun portalMediaType(name: String): String = when (name.substringAfterLast('.')) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "mp4" -> "video/mp4"
    "webm" -> "video/webm"
    "3gp" -> "video/3gpp"
    "mkv" -> "video/x-matroska"
    "mov" -> "video/quicktime"
    else -> "application/octet-stream"
}

/** The extension to save a picked file under, from its type; null when it is not a picture or a video. */
fun portalMediaExtension(mimeType: String?): String? = when (mimeType?.lowercase()) {
    "image/jpeg", "image/jpg" -> "jpg"
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "video/mp4" -> "mp4"
    "video/webm" -> "webm"
    "video/3gpp" -> "3gp"
    "video/x-matroska" -> "mkv"
    "video/quicktime" -> "mov"
    else -> null
}
