package app.mpvnova.player.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.view.View
import app.mpvnova.player.HttpsCall
import app.mpvnova.player.HttpsClient
import app.mpvnova.player.HttpsRequest
import app.mpvnova.player.OnlineService
import app.mpvnova.player.isHttpSuccess
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.WeakHashMap
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

/** Where a picture comes from. */
internal sealed interface Picture {
    val key: String

    /** A frame of a file. Without [atMs] it is one from early on, past the opening. */
    data class Frame(val video: Video, val width: Int, val atMs: Long? = null) : Picture {
        override val key = "${video.path}|${video.modifiedMs}|${atMs?.div(FRAME_STEP_MS) ?: "early"}|$width"
    }

    /** A picture on TMDB's image server, in one of its sizes. */
    data class Online(val path: String, val size: String) : Picture {
        override val key = "$size$path"
    }

    private companion object { const val FRAME_STEP_MS = 10_000L }
}

/** Something done to a picture before it is shown, under a name of its own. */
internal class Finish(val name: String, val draw: (Bitmap) -> Bitmap)

/**
 * Something to find. What fills the screen comes first. Then come the wishes of the latest [moment], which are for what
 * is looked at now, in the order they were made.
 */
private class Wish(val large: Boolean, val moment: Int, val number: Int, val work: () -> Unit) :
    Runnable, Comparable<Wish> {
    override fun run() = work()
    override fun compareTo(other: Wish) = compareValuesBy(this, other, { !it.large }, { -it.moment }, { it.number })
}

/** Finds pictures off the main thread and keeps them in memory and on disk. */
internal object Artwork {
    private const val WORKERS = 3
    private const val MEMORY_SHARE = 6
    private const val MAX_DISK_BYTES = 200L * 1024 * 1024
    private const val JPEG_QUALITY = 88
    private const val SAME_MOMENT_MS = 60L
    private val main = Handler(Looper.getMainLooper())
    private val tickets = WeakHashMap<View, Ticket>()
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / MEMORY_SHARE).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private var wishes = 0
    private var moment = 0
    private var lastWishMs = 0L
    private val workers = ThreadPoolExecutor(WORKERS, WORKERS, 1, TimeUnit.MINUTES, PriorityBlockingQueue()) { task ->
        Thread(task, "artwork").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private val decoder = Any()

    private class Ticket { @Volatile var live = true }

    /**
     * Gives [put] the first picture of [choose] that can be had, or null. A newer call for the same [target]
     * replaces this one. [choose] gets what TMDB knows about [title], and [finish] may draw the picture anew.
     * [large] is for the one picture that fills the screen.
     */
    fun show(
        target: View,
        title: Title?,
        choose: (Details?) -> List<Picture>,
        finish: Finish? = null,
        large: Boolean = false,
        put: (Bitmap?) -> Unit,
    ) {
        tickets.remove(target)?.live = false
        val context = target.context.applicationContext
        val lookup = title?.let { DetailsStore.peek(it) }
        if (title == null || lookup != null) {
            val first = choose(lookup?.details).firstOrNull() ?: return put(null)
            memory[first.key + finish?.name.orEmpty()]?.let { return put(it) }
        }
        find(target, large) { ticket ->
            val details = title?.let { DetailsStore.get(context, it) }?.details
            val found = choose(details).firstNotNullOfOrNull { picture ->
                val plain = if (ticket.live) load(context, picture) else null
                if (finish == null) plain
                else plain?.let(finish.draw)?.also { memory.put(picture.key + finish.name, it) }
            }
            main.post { if (ticket.live) put(found) }
        }
    }

    /** Runs [work] with what TMDB knows, on the main thread, unless [target] was given something else since. */
    fun details(target: View, title: Title, work: (Details?) -> Unit) {
        tickets.remove(target)?.live = false
        DetailsStore.peek(title)?.let { return work(it.details) }
        val context = target.context.applicationContext
        find(target) { ticket ->
            val details = DetailsStore.get(context, title)?.details
            main.post { if (ticket.live) work(details) }
        }
    }

    /** Runs [read] off the main thread and hands the result to [work], with the same rule. */
    fun <T> later(target: View, read: () -> T, work: (T) -> Unit) {
        tickets.remove(target)?.live = false
        find(target) { ticket ->
            val result = read()
            main.post { if (ticket.live) work(result) }
        }
    }

    /** Runs [work] on a worker unless [target] was given something else by then. */
    private fun find(target: View, large: Boolean = false, work: (Ticket) -> Unit) {
        val ticket = Ticket().also { tickets[target] = it }
        val now = SystemClock.uptimeMillis()
        if (now - lastWishMs > SAME_MOMENT_MS) moment++
        lastWishMs = now
        workers.execute(Wish(large, moment, wishes++) { if (ticket.live) work(ticket) })
    }

    /** Drops the longest unused pictures once they take up too much room. Blocking. */
    fun prune(context: Context) {
        var room = MAX_DISK_BYTES
        folder(context).listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { file ->
            room -= file.length()
            if (room < 0) file.delete()
        }
    }

    private fun load(context: Context, picture: Picture): Bitmap? {
        memory[picture.key]?.let { return it }
        val file = File(folder(context), fileName(picture.key))
        val bitmap = readPicture(file) ?: when (picture) {
            is Picture.Frame -> synchronized(decoder) { frameOf(picture) }?.also { frame ->
                save(file) { frame.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            }
            is Picture.Online -> download(picture)?.let { bytes ->
                save(file) { it.write(bytes) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }
        return bitmap?.also { memory.put(picture.key, it) }
    }

    private fun readPicture(file: File): Bitmap? {
        if (!file.isFile) return null
        file.setLastModified(System.currentTimeMillis())
        return BitmapFactory.decodeFile(file.path)
    }

    /** Keeps a picture for next time. On a full drive it is only shown. */
    private fun save(file: File, write: (OutputStream) -> Unit) {
        try { file.outputStream().use(write) } catch (_: IOException) { file.delete() }
    }

    private fun folder(context: Context) = File(context.cacheDir, "pictures").apply { mkdirs() }
}

private const val EARLY_FRACTION = 0.14
private const val MICROS_PER_MILLI = 1000L
private const val MAX_IMAGE_BYTES = 6 * 1024 * 1024
private const val MAX_IMAGE_SIDE = 4096
private val imageClient = HttpsClient()

private fun frameOf(picture: Picture.Frame): Bitmap? {
    val moment = { durationMs: Long -> picture.atMs ?: (durationMs * EARLY_FRACTION).toLong() }
    return quickFrame(picture.video.file, picture.width, moment) ?: withRetriever(picture.video.path) { retriever ->
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        frameAt(retriever, moment(duration), picture.width)
    }
}

/**
 * What [frameAt] gives for the [moment] in a Matroska file, without the seconds that Android's reader needs for one.
 * Null for other files, and for whatever has to go the usual way. Blocking.
 */
internal fun quickFrame(file: File, width: Int, moment: (Long) -> Long): Bitmap? {
    val small = matroskaKeyFrame(file, moment) ?: return null
    val retriever = MediaMetadataRetriever()
    return try {
        orNull { retriever.setDataSource(InMemory(small)); frameAt(retriever, 0, width) }
    } finally {
        retriever.letGo()
    }
}

private class InMemory(private val data: ByteArray) : MediaDataSource() {
    override fun getSize() = data.size.toLong()
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position !in data.indices) return -1
        val count = min(size, data.size - position.toInt())
        data.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
        return count
    }
    override fun close() = Unit
}

/** The frame nearest to [atMs], no wider than [width]. Blocking, and slow for big files. */
internal fun frameAt(retriever: MediaMetadataRetriever, atMs: Long, width: Int): Bitmap? {
    val mode = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        // Fits the frame inside the box, so the height only has to be large enough.
        return retriever.getScaledFrameAtTime(atMs * MICROS_PER_MILLI, mode, width, width)
    }
    val full = retriever.getFrameAtTime(atMs * MICROS_PER_MILLI, mode) ?: return null
    val scale = min(1f, width / full.width.toFloat())
    return Bitmap.createScaledBitmap(full, (full.width * scale).roundToInt(), (full.height * scale).roundToInt(), true)
}

/** The bytes of a picture that really is one: a JPEG or PNG of a sane size. */
private fun download(picture: Picture.Online): ByteArray? {
    if (!IMAGE_PATH.matches(picture.path)) return null
    val address = "https://image.tmdb.org/t/p/${picture.size}${picture.path}"
    val output = ByteArrayOutputStream()
    val status = try {
        imageClient.fetch(
            HttpsCall(), HttpsRequest(OnlineService.TMDB_IMAGES, address, MAX_IMAGE_BYTES, accept = "image/*"), output,
        )
    } catch (_: IOException) {
        return null
    }
    return output.toByteArray().takeIf { isHttpSuccess(status) && isPicture(it) }
}

private fun isPicture(bytes: ByteArray): Boolean {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    return size.outMimeType in setOf("image/jpeg", "image/png") &&
        size.outWidth in 1..MAX_IMAGE_SIDE && size.outHeight in 1..MAX_IMAGE_SIDE
}

/** A name for a cache file that says nothing about what is in it. */
@OptIn(ExperimentalStdlibApi::class)
internal fun fileName(key: String): String =
    MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)).toHexString()
