package app.mpvnova.player.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import app.mpvnova.player.library.Video
import app.mpvnova.player.library.frameAt
import app.mpvnova.player.library.letGo
import app.mpvnova.player.library.openRetriever
import app.mpvnova.player.library.orNull
import java.util.concurrent.Executors

/**
 * Finds the picture at a place in the video, for looking ahead while the playhead is moved. Only the newest wish
 * counts, so it keeps up with a fast hand. [found] gets null when there is no picture to be had.
 */
internal class Peeker(private val found: (Bitmap?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "peek").apply { isDaemon = true } }
    private val seen = LruCache<Long, Bitmap>(KEPT)
    private var video: Video? = null

    @Volatile private var wish = NOTHING

    /** For the worker alone. */
    private var retriever: MediaMetadataRetriever? = null

    fun of(next: Video) {
        if (next == video) return
        video = next
        wish = NOTHING
        seen.evictAll()
        worker.execute(::shut)
    }

    fun look(atMs: Long) {
        val from = video ?: return
        val step = atMs / STEP_MS
        if (step == wish) return
        wish = step
        seen[step]?.let { return found(it) }
        worker.execute {
            if (step != wish) return@execute
            val source = retriever ?: openRetriever(from.path)?.also { retriever = it }
            val picture = source?.let { orNull { frameAt(it, step * STEP_MS, WIDTH) } }
            main.post {
                if (picture != null) seen.put(step, picture)
                if (step == wish) found(picture)
            }
        }
    }

    /** Closes the file until the next look. */
    fun rest() {
        wish = NOTHING
        worker.execute(::shut)
    }

    fun close() {
        rest()
        worker.shutdown()
    }

    private fun shut() {
        retriever?.letGo()
        retriever = null
    }

    private companion object {
        const val STEP_MS = 5_000L
        const val WIDTH = 432
        const val KEPT = 60
        const val NOTHING = -1L
    }
}
