package app.mpvnova.player

import org.json.JSONException
import java.io.IOException
import java.util.Locale

private val EMBEDDED_IMDB_REGEX = Regex("(?:^|[^a-zA-Z0-9])(tt\\d{7,9})(?:$|[^a-zA-Z0-9])")
private val STRICT_IMDB_REGEX = Regex("^tt\\d{7,9}$")
private val TRAILING_YEAR_REGEX = Regex(""" +\(([0-9]{4})\)$""")

internal fun extractEmbeddedImdbId(source: String): String? =
    EMBEDDED_IMDB_REGEX.find(source)?.groupValues?.get(1)?.lowercase(Locale.US)

/** Finds the IMDb id Wyzie needs, and SubDL prefers, through the user's own TMDB key. */
internal class SubtitleImdbLookup(
    private val lookup: TmdbTitleLookup = TmdbTitleLookup(),
) {
    fun resolve(query: OpenSubtitlesQuery, tmdbToken: String): String? {
        extractEmbeddedImdbId(query.title)?.let { return it }
        val title = tmdbQuery(query)
        if (title == null || tmdbToken.isBlank()) return null
        return try {
            lookup.lookup(title, tmdbToken)?.tmdbId?.let { externalImdbId(it, title.isEpisode, tmdbToken) }
        } catch (_: IOException) {
            null
        } catch (_: JSONException) {
            null
        }
    }

    private fun tmdbQuery(query: OpenSubtitlesQuery): TmdbTitleQuery? {
        val normalized = TmdbQueryTitle.normalize(query.title) ?: return null
        val year = TRAILING_YEAR_REGEX.find(normalized)
        val isEpisode = query.season != null && query.episode != null
        return TmdbTitleQuery(
            title = year?.let { normalized.substring(0, it.range.first).trim() } ?: normalized,
            year = if (isEpisode) null else year?.groupValues?.get(1)?.toInt(),
            season = if (isEpisode) query.season else null,
            episode = if (isEpisode) query.episode else null,
        )
    }

    private fun externalImdbId(tmdbId: Int, isEpisode: Boolean, token: String): String? {
        val type = if (isEpisode) "tv" else "movie"
        return requestTmdbJson("$type/$tmdbId/external_ids", token).optString("imdb_id")
            .takeIf(STRICT_IMDB_REGEX::matches)
    }
}
