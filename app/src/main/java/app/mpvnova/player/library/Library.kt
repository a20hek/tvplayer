package app.mpvnova.player.library

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import app.mpvnova.player.BuildConfig
import app.mpvnova.player.LocalMedia
import app.mpvnova.player.WatchHistory
import app.mpvnova.player.hasExtensionIn
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/** Everything there is to watch. [ready] is false until the drives have been looked through once. */
internal class Shelf(val drives: List<Drive>, val videos: List<Video>, val ready: Boolean) {
    val titles: List<Title> = titlesOf(videos).sortedBy { it.name.lowercase(Locale.ROOT) }

    /** What to choose from on each drive. Made here, off the main thread, because sorting many files takes long. */
    val folders: List<Folder> = drives.flatMap { foldersOf(it, videos) }
    private val byPath = titles.flatMap { title -> title.videos.map { it.path to title } }.toMap()

    fun titleOf(path: String): Title? = byPath[path]
    fun title(id: String): Title? = titles.firstOrNull { it.id == id }
}

/** Looks through the drives off the main thread, and remembers the result so the next start is instant. */
internal object Library {
    @Volatile
    var shelf = Shelf(emptyList(), emptyList(), ready = false)
        private set
    private val listeners = mutableSetOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "library").apply { isDaemon = true } }

    /** Calls [listener] on the main thread whenever [shelf] changes. */
    fun listen(listener: () -> Unit) { listeners += listener }
    fun stopListening(listener: () -> Unit) { listeners -= listener }

    /** Shows what was there last time, then looks again. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute {
            WatchHistory.load(app)
            if (!shelf.ready) readIndex(app)?.let { publish(it) }
            val drives = connectedDrives(app)
            val videos = scan(drives, shelf.videos.associateBy { it.path })
            val changed = !shelf.ready || videos != shelf.videos || drives != shelf.drives
            if (changed) {
                val fresh = Shelf(drives, videos, ready = true)
                writeIndex(app, fresh)
                publish(fresh)
            }
        }
    }

    private fun publish(fresh: Shelf) {
        shelf = fresh
        main.post { listeners.toList().forEach { it() } }
    }

    /** A new version may read names better, so it starts a new one. */
    private fun index(context: Context) =
        AtomicFile(File(context.cacheDir, "library-${BuildConfig.VERSION_CODE}.json"))

    private fun readIndex(context: Context): Shelf? = try {
        val root = JSONObject(String(index(context).readFully(), Charsets.UTF_8))
        Shelf(
            root.getJSONArray("drives").objects().map {
                Drive(it.getString("path"), it.getString("name"), it.getBoolean("removable"))
            },
            root.getJSONArray("videos").objects().map(::videoFrom),
            ready = true,
        )
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun writeIndex(context: Context, shelf: Shelf) {
        val drives = JSONArray(shelf.drives.map {
            JSONObject().put("path", it.path).put("name", it.name).put("removable", it.removable)
        })
        val root = JSONObject().put("drives", drives).put("videos", JSONArray(shelf.videos.map(::jsonOf)))
        index(context).replaceWith(root.toString())
    }
}

/** Writes the whole file or leaves the old one. Losing it is harmless: it is only a memory. */
internal fun AtomicFile.replaceWith(text: String): Boolean {
    val output = try { startWrite() } catch (_: IOException) { return false }
    return try {
        output.write(text.toByteArray(Charsets.UTF_8))
        finishWrite(output)
        true
    } catch (_: IOException) {
        failWrite(output)
        false
    }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)

private fun jsonOf(video: Video) = JSONObject()
    .put("path", video.path).put("modified", video.modifiedMs).put("title", video.title).put("year", video.year)
    .put("season", video.season).put("episode", video.episode).put("name", video.episodeTitle)

private fun videoFrom(json: JSONObject) = Video(
    path = json.getString("path"),
    modifiedMs = json.getLong("modified"),
    title = json.getString("title"),
    year = json.intOrNull("year"),
    season = json.intOrNull("season"),
    episode = json.intOrNull("episode"),
    episodeTitle = if (json.has("name")) json.getString("name") else null,
)

private fun JSONObject.intOrNull(key: String): Int? = if (has(key)) getInt(key) else null

private const val MAX_DEPTH = 9
private val SKIPPED_FOLDERS = setOf(
    "android", "lost.dir", "bdmv", "video_ts", "\$recycle.bin", "system volume information", "found.000",
)
private val EXTRA = Regex("""(?i)(?:^|[ ._-])(?:sample|trailer)$""")

/** Every video below [drives]. A file that hasn't changed keeps what was read from its name before. */
internal fun scan(drives: List<Drive>, known: Map<String, Video>): List<Video> = drives.flatMap { drive ->
    File(drive.path).walkTopDown().maxDepth(MAX_DEPTH)
        .onEnter { it.path == drive.path || (!it.isHidden && it.name.lowercase(Locale.ROOT) !in SKIPPED_FOLDERS) }
        .filter { it.isWatchable() }
        .groupBy { it.parentFile }
        .flatMap { (_, files) ->
            val numbered = files.count { startsWithNumber(it.name) } > 1
            files.map { file ->
                val modified = file.lastModified()
                known[file.path]?.takeIf { it.modifiedMs == modified } ?: describeVideo(file.path, modified, numbered)
            }
        }
}.distinctBy { it.path }

private fun File.isWatchable(): Boolean = !name.startsWith('.') && hasExtensionIn(LocalMedia.VIDEO_EXTENSIONS) &&
    !EXTRA.containsMatchIn(nameWithoutExtension) && isFile
