package app.mpvnova.player

import android.content.Context
import android.util.AtomicFile
import app.mpvnova.player.library.objects
import app.mpvnova.player.library.readJson
import app.mpvnova.player.library.replaceWith
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Where a file was left. */
internal data class Progress(val positionMs: Long, val durationMs: Long, val completed: Boolean, val atMs: Long) {
    val fraction: Float get() = fractionOf(positionMs, durationMs)

    /** Whoever stops during the credits has seen it. */
    val isFinished: Boolean get() = completed || fraction >= SEEN_FRACTION
    val isUnderway: Boolean get() = !isFinished && positionMs >= WatchHistory.MIN_POSITION_MS

    private companion object { const val SEEN_FRACTION = 0.92f }
}

/** How far in that is, from 0 to 1. Nothing while the length isn't known. */
internal fun fractionOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

/** What was watched and how far. Reads come from memory; writes reach the disk on a thread of their own. */
internal object WatchHistory {
    /** Less than this is a peek, not watching. */
    const val MIN_POSITION_MS = 5_000L
    private const val MAX_ENTRIES = 5_000
    private val entries = ConcurrentHashMap<String, Progress>()
    private val disk = Executors.newSingleThreadExecutor { Thread(it, "watch-history").apply { isDaemon = true } }
    private var loaded = false

    operator fun get(path: String): Progress? = entries[path]

    /** Reads the file once. Blocking. */
    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        // A damaged file is replaced by the next write.
        file(context).readJson { json ->
            json.getJSONArray("entries").objects().forEach {
                entries.putIfAbsent(
                    it.getString("path"),
                    Progress(it.getLong("position"), it.getLong("duration"), it.getBoolean("done"), it.getLong("at")),
                )
            }
        }
    }

    fun record(context: Context, path: String, positionMs: Long, durationMs: Long, completed: Boolean) {
        val old = entries[path]
        val peek = !completed && positionMs < MIN_POSITION_MS
        if (peek && (old == null || old.isFinished)) return
        val duration = if (durationMs > 0) durationMs else old?.durationMs ?: 0L
        entries[path] = Progress(if (completed) 0L else positionMs, duration, completed, System.currentTimeMillis())
        save(context)
    }

    fun mark(context: Context, paths: List<String>, seen: Boolean) {
        val now = System.currentTimeMillis()
        for (path in paths) {
            if (seen) entries[path] = Progress(0L, entries[path]?.durationMs ?: 0L, completed = true, now)
            else entries.remove(path)
        }
        save(context)
    }

    private fun save(context: Context) {
        val app = context.applicationContext
        disk.execute {
            load(app)
            val kept = entries.entries.sortedByDescending { it.value.atMs }.take(MAX_ENTRIES)
            val list = JSONArray(kept.map { (path, progress) ->
                JSONObject().put("path", path).put("position", progress.positionMs)
                    .put("duration", progress.durationMs).put("done", progress.completed).put("at", progress.atMs)
            })
            file(app).replaceWith(JSONObject().put("entries", list).toString())
        }
    }

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "watch_history.json"))
}
