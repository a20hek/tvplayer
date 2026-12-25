package app.mpvnova.player.library

import android.content.Context
import android.util.AtomicFile
import app.mpvnova.player.Preferences
import app.mpvnova.player.PlayerTitlePresentation
import app.mpvnova.player.TmdbHttpException
import app.mpvnova.player.TmdbSettings
import app.mpvnova.player.TmdbTitleLookup
import app.mpvnova.player.TmdbTitleQuery
import app.mpvnova.player.requestTmdbJson
import app.mpvnova.player.safeTitle
import app.mpvnova.player.strictInt
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** What TMDB knows about a title. The pictures are paths on its image server. */
internal class Details(private val json: JSONObject) {
    val about: String? get() = text("about")
    val genre: String? get() = text("genre")
    val year: Int? get() = json.strictInt("year")
    val poster: String? get() = text("poster")
    val backdrop: String? get() = text("backdrop")
    val logo: String? get() = text("logo")

    fun episode(video: Video): Episode? =
        json.optJSONObject("episodes")?.optJSONObject("${video.season}x${video.episode}")?.let(::Episode)

    private fun text(key: String): String? = json.optString(key).ifEmpty { null }

    internal class Episode(json: JSONObject) {
        val name: String? = json.optString("name").ifEmpty { null }
        val about: String? = json.optString("about").ifEmpty { null }
        val still: String? = json.optString("still").ifEmpty { null }
    }
}

/** Asks TMDB about a title once, and remembers the answer for a month. Only its name, year and number go out. */
internal object DetailsStore {
    private const val FRESH_MS = 30L * 24 * 60 * 60 * 1000
    private const val UNKNOWN_FRESH_MS = 24L * 60 * 60 * 1000
    private const val OFFLINE_PAUSE_MS = 60_000L
    private val known = ConcurrentHashMap<String, Lookup>()

    @Volatile
    private var offlineUntil = 0L

    /** An answer, which may be that TMDB doesn't know the title. */
    class Lookup(val details: Details?, val seasons: List<Int>)

    fun isOn(context: Context): Boolean =
        Preferences.of(context).getBoolean(TmdbSettings.ENABLED, true) && TmdbSettings.key(context).isNotEmpty()

    /** The answer if it is here already. Doesn't wait for anything. */
    fun peek(title: Title): Lookup? = known[title.id]?.takeIf { it.seasons.containsAll(title.seasons) }

    /** Null means "ask again later". Blocking. */
    fun get(context: Context, title: Title): Lookup? {
        peek(title)?.let { return it }
        if (!isOn(context)) return Lookup(null, title.seasons)
        return synchronized(lockFor(title)) {
            // Someone else may have asked in the meantime.
            peek(title) ?: find(context, title)?.also { known[title.id] = it }
        }
    }

    private fun find(context: Context, title: Title): Lookup? {
        val file = AtomicFile(File(folder(context), fileName(title.id) + ".json"))
        return read(file)?.takeIf { it.seasons.containsAll(title.seasons) } ?: ask(context, title, file)
    }

    /** Forgets everything, for a new key. */
    fun clear(context: Context) {
        known.clear()
        offlineUntil = 0L
        folder(context).listFiles()?.forEach(File::delete)
    }

    private val locks = Array(8) { Any() }
    private fun lockFor(title: Title) = locks[Math.floorMod(title.id.hashCode(), locks.size)]
    private fun folder(context: Context) = File(context.cacheDir, "details").apply { mkdirs() }

    private fun read(file: AtomicFile): Lookup? = try {
        val json = JSONObject(String(file.readFully(), Charsets.UTF_8))
        val age = System.currentTimeMillis() - json.getLong("at")
        val details = json.optJSONObject("details")
        val seasons = json.getJSONArray("seasons").let { list -> (0 until list.length()).map(list::getInt) }
        if (age in 0..(if (details == null) UNKNOWN_FRESH_MS else FRESH_MS)) {
            Lookup(details?.let(::Details), seasons)
        } else null
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun ask(context: Context, title: Title, file: AtomicFile): Lookup? {
        if (System.currentTimeMillis() < offlineUntil) return null
        val json = try {
            fetchDetails(title, TmdbSettings.key(context))
        } catch (_: IOException) {
            offlineUntil = System.currentTimeMillis() + OFFLINE_PAUSE_MS
            return null
        } catch (_: JSONException) {
            null
        }
        val saved = JSONObject().put("at", System.currentTimeMillis()).put("details", json)
            .put("seasons", org.json.JSONArray(title.seasons))
        file.replaceWith(saved.toString())
        return Lookup(json?.let(::Details), title.seasons)
    }
}

/** Finds the title, then keeps the few fields that are shown. */
private fun fetchDetails(title: Title, key: String): JSONObject? {
    val video = title.videos.first()
    val name = title.year?.let { "${title.name} ($it)" } ?: title.name
    val asked = PlayerTitlePresentation(name, video.season, video.episode, video.episodeTitle)
    val id = TmdbTitleQuery.from(asked, video.file.name)?.let { TmdbTitleLookup().lookup(it, key) }?.tmdbId
        ?: return null
    val type = if (title.isShow) "tv" else "movie"
    val images = "append_to_response=images&include_image_language=en"
    val found = requestTmdbJson("$type/$id?language=en-US&$images", key)
    val date = found.optString(if (title.isShow) "first_air_date" else "release_date")
    val kept = JSONObject()
        .put("about", found.optString("overview"))
        .put("genre", found.optJSONArray("genres")?.optJSONObject(0)?.safeTitle("name"))
        .put("year", date.take(YEAR_LENGTH).toIntOrNull())
        .put("poster", imagePath(found, "poster_path"))
        .put("backdrop", imagePath(found, "backdrop_path"))
        .put("logo", logoPath(found))
    if (title.isShow) kept.put("episodes", episodesOf(title.seasons, id, key))
    return kept
}

private fun episodesOf(seasons: List<Int>, id: Int, key: String): JSONObject {
    val kept = JSONObject()
    for (season in seasons) {
        val list = try {
            requestTmdbJson("tv/$id/season/$season?language=en-US", key).optJSONArray("episodes")
        } catch (_: TmdbHttpException) {
            null // TMDB counts the seasons of some shows differently.
        }
        for (episode in list?.objects().orEmpty()) {
            val number = episode.strictInt("episode_number") ?: continue
            kept.put(
                "${season}x$number",
                JSONObject().put("name", episode.safeTitle("name")).put("about", episode.optString("overview"))
                    .put("still", imagePath(episode, "still_path")),
            )
        }
    }
    return kept
}

/** The logo most people voted for, among those Android can draw. */
private fun logoPath(found: JSONObject): String? =
    found.optJSONObject("images")?.optJSONArray("logos")?.objects().orEmpty()
        .filter { it.optString("file_path").endsWith(".png") }
        .maxByOrNull { it.optDouble("vote_average", 0.0) }
        ?.let { imagePath(it, "file_path") }

private fun imagePath(json: JSONObject, key: String): String? =
    (json.opt(key) as? String)?.takeIf(IMAGE_PATH::matches)

private const val YEAR_LENGTH = 4
internal val IMAGE_PATH = Regex("""/[A-Za-z0-9]{8,64}\.(?:jpg|png)""")
