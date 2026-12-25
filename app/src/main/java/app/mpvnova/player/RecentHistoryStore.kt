package app.mpvnova.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors

private const val RECENT_HISTORY_VERSION = 2
private const val RECENT_HISTORY_FILE = "recent_history.json"
private const val PREF_SAVE_POSITION = "save_position"
private const val PERCENT_MAX = 100
private const val MILLIS_PER_SEC_LONG = 1_000L
private const val MILLIS_PER_SEC_DOUBLE = 1_000.0
private const val MAX_WATCH_LATER_BYTES = 1024L * 1024L
private const val WATCH_LATER_CACHE_CAP = 128

internal const val WATCH_LATER_DIR = "watch_later"

data class RecentHistoryItem(
    val path: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAtMs: Long,
) {
    val title: String
        get() = File(path).name
    val sourceLabel: String
        get() = File(path).parentFile?.name.orEmpty()
    val containerTag: String
        get() = File(path).extension.uppercase(Locale.ROOT)
}

object RecentHistoryStore {
    const val MAX_RECENT_ENTRIES = 50
    const val MIN_RESUME_POSITION_MS = 5_000L
    const val UNKNOWN_TIME_TEXT = "--:--"

    private val lock = Any()
    private var cachedEntries: List<RecentHistoryItem>? = null
    private val watchLaterStartCache = LinkedHashMap<String, CachedWatchLaterStart>(
        WATCH_LATER_CACHE_CAP,
        0.75f,
        true,
    )
    internal val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "recent-history").apply { isDaemon = true }
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private data class CachedWatchLaterStart(
        val lastModified: Long,
        val length: Long,
        val startSeconds: Double?,
    )

    /** Entries as stored, without looking at mpv's own saved positions. */
    internal fun loadStored(context: Context): List<RecentHistoryItem> =
        synchronized(lock) { readEntriesLocked(context.filesDir) }

    fun loadAllAsync(context: Context, onResult: (List<RecentHistoryItem>) -> Unit) {
        val appContext = context.applicationContext
        ioExecutor.execute {
            val savesPosition = PreferenceManager.getDefaultSharedPreferences(appContext)
                .getBoolean(PREF_SAVE_POSITION, true)
            val items = synchronized(lock) {
                val entries = readEntriesLocked(appContext.filesDir)
                if (savesPosition) {
                    entries.map { withWatchLaterPosition(appContext.filesDir, it) }
                } else {
                    entries
                }
            }
            mainHandler.post { onResult(items) }
        }
    }

    fun upsertAsync(
        context: Context,
        item: RecentHistoryItem,
        preserveExistingPositionIfZero: Boolean = false,
    ) {
        val filesDir = context.applicationContext.filesDir
        ioExecutor.execute { upsert(filesDir, item, preserveExistingPositionIfZero) }
    }

    private fun upsert(
        filesDir: File,
        item: RecentHistoryItem,
        preserveExistingPositionIfZero: Boolean,
    ) = synchronized(lock) {
        val current = readEntriesLocked(filesDir)
        val existing = current.firstOrNull { it.path == item.path }
        val positionMs = if (preserveExistingPositionIfZero && item.positionMs <= 0L && existing != null) {
            existing.positionMs
        } else {
            item.positionMs.coerceAtLeast(0L)
        }
        val updated = buildList {
            add(item.copy(positionMs = positionMs, durationMs = item.durationMs.coerceAtLeast(0L)))
            current.filterTo(this) { it.path != item.path }
        }
            .sortedByDescending { it.lastPlayedAtMs }
            .take(MAX_RECENT_ENTRIES)
        writeEntriesLocked(filesDir, updated)
    }

    fun removeAsync(
        context: Context,
        path: String,
        clearWatchProgress: Boolean = false,
        onResult: ((List<RecentHistoryItem>) -> Unit)? = null,
    ) {
        val appContext = context.applicationContext
        ioExecutor.execute {
            val remaining = synchronized(lock) {
                val next = readEntriesLocked(appContext.filesDir).filterNot { it.path == path }
                writeEntriesLocked(appContext.filesDir, next)
                deleteWatchLaterFile(appContext.filesDir, path)
                next
            }
            if (clearWatchProgress) WatchedStatusStore.clearInProgressAsync(appContext, listOf(path))
            if (onResult != null) mainHandler.post { onResult(remaining) }
        }
    }

    fun clearAllAsync(context: Context, onComplete: () -> Unit) {
        val appContext = context.applicationContext
        ioExecutor.execute {
            val removed = synchronized(lock) {
                val current = readEntriesLocked(appContext.filesDir)
                current.forEach { deleteWatchLaterFile(appContext.filesDir, it.path) }
                writeEntriesLocked(appContext.filesDir, emptyList())
                current
            }
            WatchedStatusStore.clearInProgressAsync(appContext, removed.map { it.path })
            mainHandler.post(onComplete)
        }
    }

    /** Forgets where [file] was left, under every spelling of its path. */
    internal fun resetProgress(context: Context, file: File) {
        val paths = setOfNotNull(
            file.path,
            file.absolutePath,
            runCatching { file.canonicalPath }.getOrNull(),
        )
        val filesDir = context.filesDir
        synchronized(lock) {
            val items = readEntriesLocked(filesDir)
            if (items.any { it.path in paths }) {
                writeEntriesLocked(filesDir, items.map { if (it.path in paths) it.copy(positionMs = 0L) else it })
            }
            // A watch-later file can outlive an item evicted from Recents.
            paths.forEach { deleteWatchLaterFile(filesDir, it) }
        }
    }

    fun progressPercent(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L || positionMs <= 0L) return 0
        return ((positionMs * PERCENT_MAX) / durationMs).toInt().coerceIn(1, PERCENT_MAX)
    }

    fun formatTimeRange(positionMs: Long, durationMs: Long): String {
        if (durationMs <= 0L) return UNKNOWN_TIME_TEXT
        val safePosSec = (positionMs.coerceAtLeast(0L) / MILLIS_PER_SEC_LONG).toInt()
        val safeDurSec = (durationMs / MILLIS_PER_SEC_LONG).toInt()
        return "${Utils.prettyTime(safePosSec)} / ${Utils.prettyTime(safeDurSec)}"
    }

    private fun readEntriesLocked(filesDir: File): List<RecentHistoryItem> {
        cachedEntries?.let { return it }
        val loaded = runCatching {
            decodeRecentHistory(File(filesDir, RECENT_HISTORY_FILE).readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
        cachedEntries = loaded
        return loaded
    }

    private fun writeEntriesLocked(filesDir: File, items: List<RecentHistoryItem>) {
        val target = File(filesDir, RECENT_HISTORY_FILE)
        val temporary = File(filesDir, "$RECENT_HISTORY_FILE.tmp")
        temporary.writeText(encodeRecentHistory(items), Charsets.UTF_8)
        if (!temporary.renameTo(target)) {
            temporary.delete()
            throw IOException("Could not replace the recent history")
        }
        cachedEntries = items
    }

    private fun withWatchLaterPosition(filesDir: File, item: RecentHistoryItem): RecentHistoryItem {
        if (item.positionMs <= 0L) return item
        val file = watchLaterFile(filesDir, item.path)
        val length = file.length()
        if (!file.isFile || length > MAX_WATCH_LATER_BYTES) return item
        val modified = file.lastModified()
        val cached = watchLaterStartCache[file.path]
        val startSeconds = if (cached != null && cached.lastModified == modified && cached.length == length) {
            cached.startSeconds
        } else {
            val parsed = runCatching { parseWatchLaterStartSeconds(file) }.getOrNull()
            if (watchLaterStartCache.size >= WATCH_LATER_CACHE_CAP) {
                watchLaterStartCache.keys.firstOrNull()?.let(watchLaterStartCache::remove)
            }
            watchLaterStartCache[file.path] = CachedWatchLaterStart(modified, length, parsed)
            parsed
        } ?: return item
        val startMs = (startSeconds * MILLIS_PER_SEC_DOUBLE).toLong()
        if (startMs <= 0L) return item
        return item.copy(positionMs = if (item.durationMs > 0L) startMs.coerceAtMost(item.durationMs) else startMs)
    }

    private fun parseWatchLaterStartSeconds(file: File): Double? = file.useLines(Charsets.ISO_8859_1) { lines ->
        lines.map { it.trim().removePrefix("--") }
            .filter { it.startsWith("start=") }
            .mapNotNull { it.substringAfter('=').trim().toDoubleOrNull() }
            .firstOrNull { it.isFinite() && it >= 0.0 }
    }

    private fun deleteWatchLaterFile(filesDir: File, path: String) {
        val file = watchLaterFile(filesDir, path)
        watchLaterStartCache.remove(file.path)
        file.delete()
    }

    private fun watchLaterFile(filesDir: File, path: String): File =
        File(File(filesDir, WATCH_LATER_DIR), watchLaterKeyForPath(path))
}

/** mpv names each saved position after the MD5 of the path it played. */
@OptIn(ExperimentalStdlibApi::class)
internal fun watchLaterKeyForPath(path: String): String =
    MessageDigest.getInstance("MD5").digest(path.toByteArray(Charsets.UTF_8)).toHexString()

internal fun encodeRecentHistory(items: List<RecentHistoryItem>): String {
    val entries = JSONArray()
    items.forEach { item ->
        entries.put(
            JSONObject()
                .put("path", item.path)
                .put("positionMs", item.positionMs)
                .put("durationMs", item.durationMs)
                .put("lastPlayedAtMs", item.lastPlayedAtMs),
        )
    }
    return JSONObject().put("version", RECENT_HISTORY_VERSION).put("items", entries).toString()
}

internal fun decodeRecentHistory(raw: String): List<RecentHistoryItem> {
    val root = JSONObject(raw)
    require(root.optInt("version") == RECENT_HISTORY_VERSION) { "Unsupported recent history version" }
    val entries = root.optJSONArray("items") ?: return emptyList()
    return (0 until entries.length())
        .mapNotNull(entries::optJSONObject)
        .filter { it.optString("path").startsWith('/') }
        .map { entry ->
            RecentHistoryItem(
                path = entry.getString("path"),
                positionMs = entry.optLong("positionMs").coerceAtLeast(0L),
                durationMs = entry.optLong("durationMs").coerceAtLeast(0L),
                lastPlayedAtMs = entry.optLong("lastPlayedAtMs"),
            )
        }
        .distinctBy { it.path }
        .sortedByDescending { it.lastPlayedAtMs }
        .take(RecentHistoryStore.MAX_RECENT_ENTRIES)
}
