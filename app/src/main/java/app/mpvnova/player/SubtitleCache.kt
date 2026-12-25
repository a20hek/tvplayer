package app.mpvnova.player

import java.io.File

private const val MAX_FILES = 4

/** Downloaded subtitles, in the app's private cache. It only ever deletes files it made itself. */
internal object SubtitleCache {
    private val inUse = mutableSetOf<File>()

    /**
     * Adds a subtitle: [write] fills an empty file and returns its extension. The name is made here.
     * The file stays until [release] or [discard], and nothing is left behind when [write] fails.
     */
    fun add(cacheDir: File, write: (File) -> String): File {
        val partial = reserve(File(cacheDir, "subtitles"))
        try {
            return publish(partial, write(partial))
        } finally {
            discard(partial)
        }
    }

    /** The player is done with [file]. A later download may take its place. */
    @Synchronized
    fun release(file: File) {
        inUse -= file
    }

    @Synchronized
    fun discard(file: File) {
        if (inUse.remove(file)) file.delete()
    }

    @Synchronized
    private fun reserve(directory: File): File {
        directory.mkdirs()
        val files = directory.listFiles() ?: fail(OpenSubtitlesFailureReason.CACHE)
        val surplus = (files.size - MAX_FILES + 1).coerceAtLeast(0)
        val deleted = files.filter { it !in inUse }.sortedBy { it.lastModified() }.take(surplus).count { it.delete() }
        if (deleted < surplus) fail(OpenSubtitlesFailureReason.CACHE)
        return File.createTempFile("subtitle", ".part", directory).also { inUse += it }
    }

    @Synchronized
    private fun publish(partial: File, extension: String): File {
        val file = File(partial.parentFile, "${partial.nameWithoutExtension}.$extension")
        if (!partial.renameTo(file)) fail(OpenSubtitlesFailureReason.CACHE)
        inUse -= partial
        inUse += file
        return file
    }
}
