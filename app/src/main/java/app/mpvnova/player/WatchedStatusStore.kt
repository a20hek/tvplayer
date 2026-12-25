package app.mpvnova.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

private const val WATCHED_STORE_VERSION = 1
private const val WATCHED_STORE_FILE = "watched_status.json"
private const val MAX_WATCHED_ENTRIES = 2_000
private const val WATCHED_THRESHOLD_PERCENT = 90
private const val PERCENT_MAX = 100

internal data class WatchedStatus(
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val updatedAtMs: Long,
) {
    fun progressPercent(): Int {
        if (durationMs <= 0L) return 0
        return ((positionMs * PERCENT_MAX.toLong()) / durationMs).toInt().coerceIn(0, PERCENT_MAX)
    }

    fun isWatched(): Boolean = completed || (durationMs > 0L && progressPercent() >= WATCHED_THRESHOLD_PERCENT)

    fun isInProgress(): Boolean =
        !isWatched() && durationMs > 0L && positionMs >= RecentHistoryStore.MIN_RESUME_POSITION_MS
}

internal object WatchedStatusStore {
    private val lock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "watched-status").apply { isDaemon = true }
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile
    private var snapshot: Map<String, WatchedStatus> = emptyMap()

    private val snapshotVersion = AtomicLong(0L)
    private val pendingWrites = AtomicInteger(0)

    @Volatile
    private var loadedOnce: Boolean = false

    @Volatile
    private var seededFromRecent: Boolean = false

    fun version(): Long = snapshotVersion.get()

    fun keyForLocalPath(path: String): String? {
        val normalized = path.trim().trimEnd('/')
        return if (normalized.startsWith('/')) "file:$normalized" else null
    }

    @JvmStatic
    fun lookupLocalFile(file: File?): WatchedStatus? = file?.let { lookupPath(it.path) }

    fun lookupPath(path: String): WatchedStatus? = keyForLocalPath(path)?.let { snapshot[it] }

    fun ensureLoadedAsync(context: Context, forceReload: Boolean = false, onReady: (() -> Unit)? = null) {
        if (loadedOnce && seededFromRecent && !forceReload) {
            if (pendingWrites.get() == 0) {
                onReady?.invoke()
            } else if (onReady != null) {
                ioExecutor.execute { mainHandler.post { onReady() } }
            }
            return
        }
        val appContext = context.applicationContext
        ioExecutor.execute {
            loadBlocking(appContext)
            if (onReady != null) {
                mainHandler.post { onReady() }
            }
        }
    }

    fun resetLocalProgressAsync(context: Context, file: File, onResult: (Boolean) -> Unit) {
        val app = context.applicationContext
        pendingWrites.incrementAndGet()
        RecentHistoryStore.ioExecutor.execute {
            val keys = setOfNotNull(
                file.path,
                file.absolutePath,
                runCatching { file.canonicalPath }.getOrNull(),
            ).mapNotNull(::keyForLocalPath).toSet()
            val resetOk = try {
                RecentHistoryStore.resetProgress(app, file)
                true
            } catch (_: IOException) {
                false
            }
            if (!resetOk) {
                pendingWrites.decrementAndGet()
                mainHandler.post { onResult(false) }
                return@execute
            }
            ioExecutor.execute {
                val success = try {
                    removeLocalStatus(app.filesDir, keys)
                } finally {
                    pendingWrites.decrementAndGet()
                }
                mainHandler.post { onResult(success) }
            }
        }
    }

    fun clearInProgressAsync(context: Context, paths: List<String>) {
        val keys = paths.mapNotNull(::keyForLocalPath).distinct()
        if (keys.isEmpty()) return
        val appContext = context.applicationContext
        pendingWrites.incrementAndGet()
        ioExecutor.execute {
            try {
                clearInProgressKeysLocked(appContext.filesDir, keys)
            } finally {
                pendingWrites.decrementAndGet()
            }
        }
    }

    private fun clearInProgressKeysLocked(filesDir: File, keys: List<String>) = synchronized(lock) {
        val current = LinkedHashMap(if (loadedOnce) snapshot else readEntriesLocked(filesDir))
        val unwatched = keys.filter { current[it]?.isWatched() == false }
        unwatched.forEach(current::remove)
        val changed = unwatched.isNotEmpty()
        if (changed) {
            val updated = trimMap(current)
            if (writeEntriesLocked(filesDir, updated)) {
                snapshot = updated
                snapshotVersion.incrementAndGet()
                loadedOnce = true
            }
        }
    }

    private fun removeLocalStatus(filesDir: File, keys: Set<String>): Boolean = synchronized(lock) {
        val current = LinkedHashMap(if (loadedOnce) snapshot else readEntriesLocked(filesDir))
        var removedAny = false
        for (key in keys) {
            if (current.remove(key) != null) removedAny = true
        }
        if (removedAny) {
            val updated = trimMap(current)
            if (!writeEntriesLocked(filesDir, updated)) return@synchronized false
            snapshot = updated
            snapshotVersion.incrementAndGet()
            loadedOnce = true
        }
        true
    }

    fun recordProgressAsync(
        context: Context,
        item: RecentHistoryItem,
        completed: Boolean,
    ) {
        val key = keyForLocalPath(item.path) ?: return
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        val entry = WatchedStatus(
            positionMs = if (completed) 0L else item.positionMs.coerceAtLeast(0L),
            durationMs = item.durationMs.coerceAtLeast(0L),
            completed = completed,
            updatedAtMs = now,
        )
        pendingWrites.incrementAndGet()
        ioExecutor.execute {
            try {
                recordKeysLocked(appContext.filesDir, listOf(key), entry)
            } finally {
                pendingWrites.decrementAndGet()
            }
        }
    }

    private fun loadBlocking(context: Context) {
        val filesDir = context.filesDir
        val recent = RecentHistoryStore.loadStored(context)
        synchronized(lock) {
            val map = LinkedHashMap(readEntriesLocked(filesDir))
            var seeded = false
            recent.forEach { item ->
                val key = keyForLocalPath(item.path)
                if (key != null &&
                    key !in map &&
                    item.durationMs > 0L &&
                    item.positionMs >= RecentHistoryStore.MIN_RESUME_POSITION_MS
                ) {
                    map[key] = WatchedStatus(
                        positionMs = item.positionMs,
                        durationMs = item.durationMs,
                        completed = false,
                        updatedAtMs = item.lastPlayedAtMs,
                    )
                    seeded = true
                }
            }
            if (seeded) {
                writeEntriesLocked(filesDir, trimMap(map))
            }
            val nextSnapshot = HashMap(map)
            if (nextSnapshot != snapshot || !loadedOnce) {
                snapshot = nextSnapshot
                snapshotVersion.incrementAndGet()
            }
            loadedOnce = true
            seededFromRecent = true
        }
    }

    private fun recordKeysLocked(
        filesDir: File,
        keys: List<String>,
        status: WatchedStatus,
    ) = synchronized(lock) {
        val current = LinkedHashMap(if (loadedOnce) snapshot else readEntriesLocked(filesDir))
        val statusWatched = status.isWatched()
        var changed = false
        for (key in keys) {
            val existing = current[key]
            if (!statusWatched && status.positionMs < RecentHistoryStore.MIN_RESUME_POSITION_MS) {
                if (existing == null || existing.isWatched()) continue
            }
            val merged = if (statusWatched) {
                status.copy(
                    completed = true,
                    durationMs = if (status.durationMs > 0L) status.durationMs else existing?.durationMs ?: 0L,
                )
            } else {
                status
            }
            current[key] = merged
            changed = true
        }
        val finalMap = if (changed) {
            val trimmed = trimMap(current)
            writeEntriesLocked(filesDir, trimmed)
            trimmed
        } else {
            current
        }
        snapshot = HashMap(finalMap)
        if (changed || !loadedOnce) {
            snapshotVersion.incrementAndGet()
        }
        loadedOnce = true
    }

    private fun trimMap(map: Map<String, WatchedStatus>): Map<String, WatchedStatus> {
        if (map.size <= MAX_WATCHED_ENTRIES) return map
        return map.entries
            .sortedByDescending { it.value.updatedAtMs }
            .take(MAX_WATCHED_ENTRIES)
            .associate { it.key to it.value }
    }

    private fun readEntriesLocked(filesDir: File): Map<String, WatchedStatus> {
        val file = File(filesDir, WATCHED_STORE_FILE)
        if (!file.isFile) return emptyMap()
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("entries") ?: return@runCatching emptyMap()
            val result = LinkedHashMap<String, WatchedStatus>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val key = obj?.optString("key", "")?.trim().orEmpty()
                if (obj != null && key.isNotEmpty()) {
                    result[key] = WatchedStatus(
                        positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                        durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                        completed = obj.optBoolean("completed", false),
                        updatedAtMs = obj.optLong("updatedAtMs", 0L).coerceAtLeast(0L),
                    )
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun writeEntriesLocked(filesDir: File, map: Map<String, WatchedStatus>): Boolean {
        val target = File(filesDir, WATCHED_STORE_FILE)
        val tmp = File(filesDir, "$WATCHED_STORE_FILE.tmp")
        val arr = JSONArray()
        map.forEach { (key, status) ->
            arr.put(
                JSONObject().apply {
                    put("key", key)
                    put("positionMs", status.positionMs)
                    put("durationMs", status.durationMs)
                    put("completed", status.completed)
                    put("updatedAtMs", status.updatedAtMs)
                },
            )
        }
        val payload = JSONObject().apply {
            put("version", WATCHED_STORE_VERSION)
            put("entries", arr)
        }.toString()
        return try {
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
            true
        } catch (_: IOException) {
            tmp.delete()
            false
        }
    }
}
