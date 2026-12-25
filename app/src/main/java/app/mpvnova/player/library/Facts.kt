package app.mpvnova.player.library

import android.annotation.SuppressLint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import app.mpvnova.player.LocalMedia
import app.mpvnova.player.hasExtensionIn
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** What a file is made of. Android reads it in a process of its own, so a trick file can't reach this app. */
internal class Facts(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val codec: String?,
    val audio: List<String>,
    val channels: Int,
    val subtitles: List<String>,
) {
    /** 4K, HD or nothing worth saying. A wide film has fewer lines, so the width counts too. */
    val quality: String? = when {
        width >= UHD_WIDTH || height >= UHD_HEIGHT -> "4K"
        width >= HD_WIDTH || height >= HD_HEIGHT -> "HD"
        else -> null
    }
    val lines: String? = when {
        width <= 0 || height <= 0 -> null
        quality == "4K" -> "4K"
        else -> "${maxOf(height, (width * WIDESCREEN).roundToInt())}p"
    }
    val sound: String? = when (channels) {
        SURROUND_71 -> "7.1"
        SURROUND_51 -> "5.1"
        else -> null
    }

    private companion object {
        const val UHD_WIDTH = 3200
        const val UHD_HEIGHT = 1800
        const val HD_WIDTH = 1200
        const val HD_HEIGHT = 700
        const val WIDESCREEN = 9f / 16
        const val SURROUND_71 = 8
        const val SURROUND_51 = 6
    }
}

/** Reads [video]'s facts. Blocking. Null when the file can't be read this way; mpv may still play it. */
internal fun readFacts(video: Video): Facts? {
    val matroska = if (video.file.hasExtensionIn(MATROSKA)) matroskaTracks(video.file) else emptyList()
    val tracks = matroska.ifEmpty { androidTracks(video.path) }.ifEmpty { return null }
    val picture = tracks.firstOrNull { it.kind == Stream.Kind.VIDEO }
    val sounds = tracks.filter { it.kind == Stream.Kind.AUDIO }
    val texts = tracks.filter { it.kind == Stream.Kind.SUBTITLES }
    return Facts(
        durationMs = durationOf(video.path) ?: 0,
        width = picture?.width ?: 0,
        height = picture?.height ?: 0,
        codec = picture?.codec?.let(CODECS::get),
        audio = sounds.map { listOfNotNull(it.language, channelName(it.channels)).joinToString(" · ") }
            .filter { it.isNotEmpty() }.distinct(),
        channels = sounds.maxOfOrNull { it.channels } ?: 0,
        subtitles = (texts.map { it.language ?: "In the File" } + subtitlesBeside(video)).distinct(),
    )
}

/** A playlist only names other files, and Android isn't asked to follow it. */
private fun isPlaylist(path: String) = File(path).hasExtensionIn(LocalMedia.PLAYLIST_EXTENSIONS)

@Suppress("TooGenericExceptionCaught", "SwallowedException")
private fun androidTracks(path: String): List<Stream> {
    if (isPlaylist(path)) return emptyList()
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(path)
        (0 until extractor.trackCount).map { trackOf(extractor.getTrackFormat(it)) }
    } catch (_: IOException) {
        emptyList()
    } catch (_: RuntimeException) {
        emptyList()
    } finally {
        extractor.release()
    }
}

private fun trackOf(format: MediaFormat): Stream {
    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
    return Stream(
        kind = when {
            mime.startsWith("video/") -> Stream.Kind.VIDEO
            mime.startsWith("audio/") -> Stream.Kind.AUDIO
            mime.startsWith("text/") -> Stream.Kind.SUBTITLES
            else -> Stream.Kind.OTHER
        },
        codec = mime,
        language = languageName(format.getString(MediaFormat.KEY_LANGUAGE)),
        width = format.intOf(MediaFormat.KEY_WIDTH),
        height = format.intOf(MediaFormat.KEY_HEIGHT),
        channels = format.intOf(MediaFormat.KEY_CHANNEL_COUNT),
    )
}

private fun MediaFormat.intOf(key: String): Int = if (containsKey(key)) getInteger(key) else 0

private fun durationOf(path: String): Long? = withRetriever(path) { retriever ->
    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
}

/** Runs [work] on a file. Android's media code answers whatever it can't read with a plain RuntimeException. */
internal fun <T> withRetriever(path: String, work: (MediaMetadataRetriever) -> T?): T? {
    val retriever = openRetriever(path) ?: return null
    return try { orNull { work(retriever) } } finally { retriever.letGo() }
}

/** [path] ready to be asked, or null. Whoever opens it also closes it. */
internal fun openRetriever(path: String): MediaMetadataRetriever? {
    if (isPlaylist(path)) return null
    val retriever = MediaMetadataRetriever()
    val opened = orNull { retriever.setDataSource(path); retriever }
    if (opened == null) retriever.letGo()
    return opened
}

internal fun MediaMetadataRetriever.letGo() {
    try { release() } catch (_: IOException) { /* It is gone either way. */ }
}

@Suppress("TooGenericExceptionCaught", "SwallowedException")
internal fun <T> orNull(read: () -> T?): T? = try { read() } catch (_: RuntimeException) { null }

private fun subtitlesBeside(video: Video): List<String> {
    val stem = video.file.nameWithoutExtension
    return video.file.parentFile?.listFiles().orEmpty()
        .filter { it.name.startsWith(stem) && it.hasExtensionIn(LocalMedia.SUBTITLE_EXTENSIONS) }
        .map { languageName(languageOfFile(it.name.removePrefix(stem))) ?: SUBTITLE_FILE }
}

/** What to call subtitles beside the video whose name doesn't say which language they are in. */
internal const val SUBTITLE_FILE = "Subtitle File"

@Suppress("MagicNumber") // The usual loudspeaker layouts.
internal fun channelName(channels: Int): String? = when (channels) {
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1"
    8 -> "7.1"
    else -> null
}

private val MATROSKA = setOf("mkv", "webm")
@SuppressLint("InlinedApi")
private val CODECS = mapOf(
    MediaFormat.MIMETYPE_VIDEO_AVC to "H.264",
    MediaFormat.MIMETYPE_VIDEO_HEVC to "HEVC",
    MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION to "Dolby Vision",
    MediaFormat.MIMETYPE_VIDEO_VP9 to "VP9",
    "video/av01" to "AV1",
    MediaFormat.MIMETYPE_VIDEO_MPEG4 to "MPEG-4",
    MediaFormat.MIMETYPE_VIDEO_MPEG2 to "MPEG-2",
    "V_MPEG4/ISO/AVC" to "H.264",
    "V_MPEGH/ISO/HEVC" to "HEVC",
    "V_VP9" to "VP9",
    "V_AV1" to "AV1",
    "V_MPEG4/ISO/ASP" to "MPEG-4",
    "V_MPEG2" to "MPEG-2",
)
