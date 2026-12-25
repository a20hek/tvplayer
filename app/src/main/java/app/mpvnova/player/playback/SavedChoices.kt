package app.mpvnova.player.playback

import android.content.Context
import android.util.AtomicFile
import app.mpvnova.player.library.objects
import app.mpvnova.player.library.replaceWith
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** What was chosen while watching a title, so the next episode starts the same way. */
internal data class Choices(
    val audio: SavedTrack? = null,
    val subtitle: SavedTrack? = null,
    val subtitleDelayMs: Int = 0,
) {
    /** The tracks of another file that match, leaving out what mpv should choose by itself. */
    fun of(tracks: List<Track>): List<TrackChoice> {
        val sound = audio?.match(tracks.filter { it.type == Track.AUDIO }, Track.AUDIO)
        // Subtitles were chosen for that sound. Without it, mpv's own choice fits better.
        val text = subtitle?.takeIf { audio == null || sound != null }
        val textId = text?.match(tracks.filter { it.type == Track.SUBTITLE }, Track.SUBTITLE)
        return listOfNotNull(
            sound?.let { TrackChoice(Track.AUDIO, it) },
            if (text?.off == true) TrackChoice(Track.SUBTITLE, null)
            else textId?.let { TrackChoice(Track.SUBTITLE, it) },
        )
    }
}

/** The [Choices] for each title, newest last, in one small file. */
internal object SavedChoices {
    private const val MAX_TITLES = 400
    private const val TEXT_LIMIT = 200
    private val known = LinkedHashMap<String, Choices>()
    private val disk = Executors.newSingleThreadExecutor { Thread(it, "choices").apply { isDaemon = true } }
    private var loaded = false

    /** Blocking the first time. */
    @Synchronized
    fun of(context: Context, title: String): Choices {
        load(context)
        return known[title] ?: Choices()
    }

    @Synchronized
    fun save(context: Context, title: String, choices: Choices) {
        load(context)
        known.remove(title)
        known[title] = choices
        while (known.size > MAX_TITLES) known.remove(known.keys.first())
        val list = JSONArray(known.map { (id, kept) ->
            JSONObject().put("title", id).put("audio", kept.audio?.let(::jsonOf))
                .put("subtitle", kept.subtitle?.let(::jsonOf)).put("delay", kept.subtitleDelayMs)
        })
        val file = file(context)
        disk.execute { file.replaceWith(JSONObject().put("titles", list).toString()) }
    }

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            JSONObject(String(file(context).readFully(), Charsets.UTF_8)).getJSONArray("titles").objects().forEach {
                known[it.getString("title")] = Choices(
                    it.optJSONObject("audio")?.let(::trackFrom), it.optJSONObject("subtitle")?.let(::trackFrom),
                    it.optInt("delay"),
                )
            }
        } catch (_: IOException) {
            // Nothing was chosen yet.
        } catch (_: JSONException) {
            // A damaged file is replaced by the next choice.
        }
    }

    private fun jsonOf(track: SavedTrack) = JSONObject()
        .put("title", track.title.take(TEXT_LIMIT)).put("language", track.language.take(TEXT_LIMIT))
        .put("forced", track.forced).put("off", track.off)
        .put("index", track.duplicateIndex).put("count", track.duplicateCount)

    private fun trackFrom(json: JSONObject) = SavedTrack(
        json.optString("title"), json.optString("language"), json.optBoolean("forced"), json.optBoolean("off"),
        json.optInt("index", -1), json.optInt("count"),
    )

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.filesDir, "choices.json"))
}
