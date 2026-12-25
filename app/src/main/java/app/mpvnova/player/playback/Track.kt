package app.mpvnova.player.playback

import app.mpvnova.player.library.SUBTITLE_FILE
import app.mpvnova.player.library.channelName
import app.mpvnova.player.library.languageName
import app.mpvnova.player.library.languageOfFile
import app.mpvnova.player.strictInt
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One picture, sound or subtitle of the file being played. [id] counts within its [type]. */
internal data class Track(
    val id: Int,
    val title: String,
    val lang: String,
    val forced: Boolean = false,
    val type: String = SUBTITLE,
    val channels: Int = 0,
    /** The file it comes from, when that isn't the video. */
    val file: String? = null,
    val selected: Boolean = false,
) {
    companion object {
        const val AUDIO = "audio"
        const val SUBTITLE = "sub"
    }
}

internal class Chapter(val title: String?, val atMs: Long)

private const val MS_PER_SECOND = 1000

internal fun tracksFrom(json: String?): List<Track> = objectsIn(json).mapNotNull { entry ->
    val id = entry.strictInt("id") ?: return@mapNotNull null
    val file = entry.text("external-filename").ifEmpty { null }
    // mpv calls a file beside the video what its name adds to the video's.
    val title = entry.text("title")
    Track(
        id = id,
        title = title,
        lang = entry.text("lang").ifEmpty { file?.let { languageOfFile(title) }.orEmpty() },
        forced = entry.optBoolean("forced"),
        type = entry.text("type"),
        channels = entry.strictInt("demux-channel-count") ?: 0,
        file = file,
        selected = entry.optBoolean("selected"),
    )
}

internal fun chaptersFrom(json: String?): List<Chapter> = objectsIn(json).mapNotNull { entry ->
    val seconds = entry.optDouble("time", Double.NaN).takeIf { it.isFinite() } ?: return@mapNotNull null
    Chapter(entry.text("title").trim().ifEmpty { null }, (seconds * MS_PER_SECOND).toLong())
}

private fun JSONObject.text(key: String): String = (opt(key) as? String).orEmpty()

private fun objectsIn(json: String?): List<JSONObject> = try {
    JSONArray(json ?: "[]").let { list -> (0 until list.length()).mapNotNull(list::optJSONObject) }
} catch (_: JSONException) {
    emptyList()
}

private const val MAX_NAME = 34

/**
 * What to call [track] in a menu that lists [all]. The names people give tracks are long and full of codecs, so they
 * only show where the language alone doesn't tell two tracks apart.
 */
internal fun nameOf(track: Track, all: List<Track>, online: Set<String> = emptySet()): String {
    fun plain(it: Track): String {
        val language = languageName(it.lang)
        if (language == null && it.file != null) return SUBTITLE_FILE
        return listOfNotNull(
            language ?: it.title.take(MAX_NAME).ifEmpty { "Track ${it.id}" }, kindOf(it, online),
        ).joinToString(" · ")
    }
    val name = plain(track)
    val twins = all.filter { it.type == track.type && plain(it) == name }
    return when {
        twins.size < 2 -> name
        track.title.isNotBlank() && twins.count { it.title == track.title } == 1 ->
            "${name.substringBefore(" · ")} · ${track.title.take(MAX_NAME)}"
        else -> "$name ${twins.indexOf(track) + 1}"
    }
}

private fun kindOf(track: Track, online: Set<String>): String? = when {
    track.type == Track.AUDIO -> channelName(track.channels)
    track.file in online -> "Online"
    isCompanionSubtitleTrack(track.title, track.forced) -> "Signs"
    HEARING.containsMatchIn(track.title) -> "SDH"
    track.file != null -> "File"
    else -> null
}

private val HEARING = Regex("""(?i)\b(?:sdh|cc|hearing|closed)\b""")
