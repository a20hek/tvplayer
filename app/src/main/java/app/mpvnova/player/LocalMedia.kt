package app.mpvnova.player

import java.io.File
import java.util.Locale

/** Decides which files the app lists, opens and hands to mpv. */
internal object LocalMedia {
    /** Files that only point at other files on the same disk. */
    val PLAYLIST_EXTENSIONS = setOf("edl", "m3u", "m3u8")

    val VIDEO_EXTENSIONS = PLAYLIST_EXTENSIONS + setOf(
        "264", "265", "3g2", "3gp", "3gpp", "asf", "avi", "divx", "dv", "evo", "f4v", "flv", "h264",
        "h265", "hevc", "m1v", "m2t", "m2ts", "m2v", "m4v", "mk3d", "mkv", "mov", "mp4", "mpe", "mpeg",
        "mpg", "mts", "mxf", "nut", "ogm", "ogv", "qt", "rm", "rmvb", "tod", "trp", "ts", "vob", "webm",
        "wm", "wmv", "y4m",
    )

    val AUDIO_EXTENSIONS = setOf(
        "aac", "ac3", "dts", "dtshd", "eac3", "flac", "m4a", "mka", "mlp", "mp2", "mp3", "oga", "ogg",
        "opus", "thd", "truehd", "wav", "wma",
    )

    val SUBTITLE_EXTENSIONS = setOf("ass", "srt", "ssa", "sub", "vtt")

    /** Android mounts internal storage and every USB drive below this folder. */
    private val STORAGE_ROOT = File("/storage")

    /**
     * The file [path] really leads to, or null unless it is a readable file on shared storage whose
     * own name, not just a link's name, ends in one of [extensions].
     */
    fun resolve(path: String?, extensions: Set<String>, storageRoot: File = STORAGE_ROOT): File? {
        val requested = path?.takeIf { it.startsWith('/') && '\u0000' !in it }?.let(::File)
        val actual = requested?.canonicalFileOrNull() ?: return null
        val allowed = requested.hasExtensionIn(extensions) && actual.hasExtensionIn(extensions) &&
            actual.startsWith(storageRoot)
        return actual.takeIf { allowed && it.isFile && it.canRead() }
    }

    /** What the browser shows: folders, and the files that end in one of [extensions]. */
    fun isListed(file: File, extensions: Set<String>): Boolean = file.isDirectory || file.hasExtensionIn(extensions)
}

internal fun File.hasExtensionIn(extensions: Set<String>): Boolean =
    extension.lowercase(Locale.ROOT) in extensions
