package dev.shizzi

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Keeps how the guest pages are arranged, and the pictures and videos on them,
 * in the app's own storage: files/portal/layout.json and files/portal/media/.
 * The editor writes through here and the portal server reads from here; both
 * live in the app's one process, so one holder is enough.
 */
object PortalLayoutStore {

    private val mutable = MutableStateFlow(PortalLayout())

    val layout: StateFlow<PortalLayout> = mutable.asStateFlow()

    @Volatile
    private var root: File? = null

    /** Loads the saved layout once; later calls do nothing. Returns the folder the portal keeps its files in. */
    @Synchronized
    fun load(context: Context): File {
        root?.let { return it }
        val folder = File(context.applicationContext.filesDir, "portal").apply { mkdirs() }
        root = folder
        val saved = File(folder, LAYOUT_FILE)
        mutable.value = portalLayoutOf(runCatching { saved.readText() }.getOrNull())
        return folder
    }

    /** The folder the media files live in, or null before [load]. */
    fun mediaDir(): File? = root?.let { File(it, MEDIA_FOLDER).apply { mkdirs() } }

    /** Changes the layout, saves it, and deletes media no block uses any more. */
    suspend fun update(transform: (PortalLayout) -> PortalLayout) = withContext(Dispatchers.IO) {
        val changed = synchronized(this@PortalLayoutStore) {
            val next = transform(mutable.value)
            mutable.value = next
            next
        }
        save(changed)
        deleteUnused(changed)
    }

    /**
     * Copies a picture or video the owner picked into the portal's media
     * folder under a fresh name, and returns that name. Null when it is not a
     * picture or video the guest pages can show, or it could not be read.
     */
    suspend fun importMedia(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val extension = portalMediaExtension(resolver.getType(uri)) ?: return@withContext null
        val folder = mediaDir() ?: return@withContext null
        val name = "${PortalBlock.newId()}.$extension"
        val target = File(folder, name)
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output, BUFFER) } }
        }.getOrNull()
        if (copied == null || target.length() == 0L) {
            target.delete()
            SessionLog.warn("editor: could not copy the picked file")
            return@withContext null
        }
        if (extension in VIDEO_EXTENSIONS) savePoster(target, File(folder, posterName(name)))
        name
    }

    /**
     * Saves one frame of the video as a JPEG. Guests see it until the video
     * starts; the editor's preview shows it instead of the video, which an
     * embedded page viewer may not draw inside a small framed box.
     */
    private fun savePoster(video: File, poster: File) {
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(video.absolutePath)
            val frame = retriever.getScaledFrameAtTime(POSTER_AT_US, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, POSTER_SIZE, POSTER_SIZE)
                ?: retriever.frameAtTime
                ?: return@runCatching
            poster.outputStream().use { output -> frame.compress(Bitmap.CompressFormat.JPEG, POSTER_QUALITY, output) }
            frame.recycle()
        }.onFailure { failure -> SessionLog.warn("editor: no still picture for the video: ${failure.message}") }
        runCatching { retriever.release() }
    }

    /** Makes the still pictures that videos added before they existed still lack. */
    suspend fun ensurePosters() = withContext(Dispatchers.IO) {
        val folder = mediaDir() ?: return@withContext
        for (name in mutable.value.mediaInUse()) {
            val isVideo = name.substringAfterLast('.') in VIDEO_EXTENSIONS
            if (!isVideo) continue
            val poster = File(folder, posterName(name))
            val video = File(folder, name)
            if (!poster.exists() && video.exists()) savePoster(video, poster)
        }
    }

    private fun save(layout: PortalLayout) {
        val folder = root ?: return
        val saved = File(folder, LAYOUT_FILE)
        val temporary = File(folder, "$LAYOUT_FILE.tmp")
        runCatching {
            temporary.writeText(layout.toJson())
            if (!temporary.renameTo(saved)) {
                saved.delete()
                temporary.renameTo(saved)
            }
        }.onFailure { failure -> SessionLog.warn("editor: could not save the layout: ${failure.message}") }
    }

    private fun deleteUnused(layout: PortalLayout) {
        val folder = mediaDir() ?: return
        val inUse = layout.mediaInUse()
        folder.listFiles()?.forEach { file -> if (file.name !in inUse) file.delete() }
    }

    private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "3gp", "mkv", "mov")
    private const val POSTER_AT_US = 500_000L
    private const val POSTER_SIZE = 720
    private const val POSTER_QUALITY = 80
    private const val LAYOUT_FILE = "layout.json"
    private const val MEDIA_FOLDER = "media"
    private const val BUFFER = 64 * 1024
}
