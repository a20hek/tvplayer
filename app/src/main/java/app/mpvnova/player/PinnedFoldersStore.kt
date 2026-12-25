package app.mpvnova.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

private const val PINNED_STORE_FILE = "pinned_folders.json"
private const val MAX_PINNED = 24

internal data class PinnedLocalFolder(
    val path: String,
    val label: String,
    val pinnedAtMs: Long,
) {
    val placeId: String
        get() = "pin:$path"
}

internal object PinnedFoldersStore {
    private val lock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mpvNova-pinned-folders").apply { isDaemon = true }
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    fun loadLocalAsync(context: Context, onResult: (List<PinnedLocalFolder>) -> Unit) {
        val appContext = context.applicationContext
        ioExecutor.execute {
            val items = synchronized(lock) { readLocked(appContext.filesDir) }
                .filter { File(it.path).isDirectory }
            mainHandler.post { onResult(items) }
        }
    }

    fun toggleLocalPinAsync(
        context: Context,
        path: String,
        label: String,
        onResult: (pinned: Boolean, updated: List<PinnedLocalFolder>) -> Unit,
    ) {
        val normalized = normalizeLocalDirPath(path)
        val cleanLabel = label.trim().ifEmpty { File(normalized).name.ifEmpty { normalized } }
        val appContext = context.applicationContext
        ioExecutor.execute {
            val (pinned, updated) = toggleLocalPinLocked(appContext.filesDir, normalized, cleanLabel)
            mainHandler.post { onResult(pinned, updated) }
        }
    }

    fun removeLocalPinAsync(
        context: Context,
        path: String,
        onResult: (List<PinnedLocalFolder>) -> Unit,
    ) {
        val normalized = normalizeLocalDirPath(path)
        val appContext = context.applicationContext
        ioExecutor.execute {
            val updated = synchronized(lock) {
                val next = readLocked(appContext.filesDir).filterNot { it.path == normalized }
                writeLocked(appContext.filesDir, next)
                next
            }
            mainHandler.post { onResult(updated) }
        }
    }

    internal fun normalizeLocalDirPath(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/')
        return if (trimmed == "/") "/" else trimmed.trimEnd('/')
    }

    internal fun toggleLocalPinLocked(
        filesDir: File,
        normalizedPath: String,
        label: String,
    ): Pair<Boolean, List<PinnedLocalFolder>> = synchronized(lock) {
        val pins = readLocked(filesDir)
        val exists = pins.any { it.path == normalizedPath }
        val next = if (exists) {
            pins.filterNot { it.path == normalizedPath }
        } else {
            (pins + PinnedLocalFolder(normalizedPath, label, System.currentTimeMillis()))
                .takeLast(MAX_PINNED)
        }
        writeLocked(filesDir, next)
        (!exists) to next
    }

    private fun readLocked(filesDir: File): List<PinnedLocalFolder> {
        val file = File(filesDir, PINNED_STORE_FILE)
        if (!file.isFile) return emptyList()
        return runCatching { parsePins(JSONArray(file.readText())) }.getOrDefault(emptyList())
    }

    private fun parsePins(arr: JSONArray): List<PinnedLocalFolder> {
        val list = ArrayList<PinnedLocalFolder>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            val path = obj?.optString("path", "")?.let(::normalizeLocalDirPath).orEmpty()
            if (obj != null && path.isNotEmpty()) {
                val label = obj.optString("label", "").trim().ifEmpty { File(path).name.ifEmpty { path } }
                list.add(PinnedLocalFolder(path, label, obj.optLong("pinnedAtMs", 0L)))
            }
        }
        return list
    }

    private fun writeLocked(filesDir: File, pins: List<PinnedLocalFolder>) {
        val target = File(filesDir, PINNED_STORE_FILE)
        val tmp = File(filesDir, "$PINNED_STORE_FILE.tmp")
        val localArr = JSONArray()
        pins.forEach { item ->
            localArr.put(
                JSONObject().apply {
                    put("path", item.path)
                    put("label", item.label)
                    put("pinnedAtMs", item.pinnedAtMs)
                },
            )
        }
        val payload = localArr.toString()
        try {
            tmp.writeText(payload)
            if (!tmp.renameTo(target)) {
                target.writeText(payload)
                tmp.delete()
            }
        } catch (_: IOException) {
            tmp.delete()
        }
    }
}
