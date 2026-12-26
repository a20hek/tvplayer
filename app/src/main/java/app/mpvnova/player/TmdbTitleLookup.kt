package app.mpvnova.player

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.ConcurrentHashMap

internal data class TmdbTitleQuery(
    val title: String,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val episodeTitle: String? = null,
) {
    val isEpisode: Boolean get() = season != null && episode != null

    /** What TMDB's addresses call it. */
    val type: String get() = if (isEpisode) "tv" else "movie"
}

/** Finds the id TMDB has for a title. Null when there is any doubt. */
internal object TmdbTitleLookup {
    private const val MAX_SEARCH_PAGES = 2

    /** Shows by name and year. The next subtitle search for one needn't look for it again. */
    private val knownShows = ConcurrentHashMap<Pair<String, Int?>, Int>()

    @Suppress("ReturnCount")
    fun lookup(query: TmdbTitleQuery, token: String): Int? {
        val show = (normalizedTmdbTitle(query.title) to query.year).takeIf { query.isEpisode }
        show?.let { knownShows[it] }?.let { return it }

        val candidates = searchCandidates(searchPath(query), token) ?: return null
        val matching = TmdbCandidateMatching(query, token)
        val ids = matching.sameName(candidates) ?: return null
        // TMDB numbers the episodes of some shows differently, so a missing one says nothing about a sole match.
        val id = ids.singleOrNull() ?: return matching.withThisEpisode(ids)
        if (show != null) knownShows[show] = id
        return id
    }

    private fun searchPath(query: TmdbTitleQuery): String = addressOf(
        "search/${query.type}", "query" to query.title, "include_adult" to false, "language" to "en-US",
        (if (query.isEpisode) "first_air_date_year" else "year") to query.year,
    )

    @Suppress("ReturnCount") // Only complete, bounded search results can establish uniqueness.
    private fun searchCandidates(path: String, token: String): List<JSONObject>? {
        val first = requestTmdbJson(path, token)
        val pages = first.strictInt("total_pages") ?: return null
        val total = first.strictInt("total_results")?.takeIf { it >= 0 } ?: return null
        if (pages > MAX_SEARCH_PAGES || pages < 0) return null
        if (pages == 0 && total != 0) return null
        val candidates = mutableListOf<JSONObject>()
        for (page in 1..maxOf(pages, 1)) {
            val response = if (page == 1) first else requestTmdbJson("$path&page=$page", token)
            if (!hasSearchEnvelope(response, page, pages, total)) return null
            candidates += pageCandidates(response) ?: return null
        }
        val unique = candidates.distinctBy { it.strictInt("id") }
        if (candidates.size != total || unique.size != total) return null
        return unique
    }

    private fun hasSearchEnvelope(response: JSONObject, page: Int, pages: Int, total: Int): Boolean =
        response.strictInt("page") == page && response.strictInt("total_pages") == pages &&
            response.strictInt("total_results") == total

    // Malformed rows make the entire candidate set indeterminate.
    private fun pageCandidates(response: JSONObject): List<JSONObject>? {
        val results = response.optJSONArray("results") ?: return null
        return (0 until results.length()).map { index ->
            val result = results.optJSONObject(index) ?: return null
            result.takeIf { (it.strictInt("id") ?: 0) > 0 } ?: return null
        }
    }
}

private const val MAX_TMDB_TITLE_LENGTH = 512

internal fun JSONObject.safeTitle(key: String): String? = (opt(key) as? String)?.trim()?.takeIf {
    it.length in 1..MAX_TMDB_TITLE_LENGTH && TmdbQueryTitle.hasSearchableText(it)
}

internal fun JSONObject.strictInt(key: String): Int? = opt(key) as? Int

private const val TMDB_MAX_RESPONSE_BYTES = 512 * 1024

internal class TmdbHttpException(val status: Int) : IOException("TMDB request failed with HTTP $status")

/** Tests put their own here. */
internal var tmdbClient = HttpsClient()

/** [path] with its parameters, below TMDB's version 3 API. Blocking; interrupting the thread ends it. */
internal fun requestTmdbJson(path: String, key: String): JSONObject {
    val address = addressOf("https://api.themoviedb.org/3/$path", "api_key" to key)
    val (status, text) = tmdbClient.fetchText(
        HttpsCall(), HttpsRequest(OnlineService.TMDB_API, address, TMDB_MAX_RESPONSE_BYTES),
    )
    if (!isHttpSuccess(status)) throw TmdbHttpException(status)
    return parseStrictJson(text) as? JSONObject ?: throw JSONException("Not an object")
}

/** Like [requestTmdbJson], but null when TMDB has nothing at [path]. */
internal fun requestTmdbJsonOrNull(path: String, key: String): JSONObject? = try {
    requestTmdbJson(path, key)
} catch (error: TmdbHttpException) {
    if (error.status == HttpURLConnection.HTTP_NOT_FOUND) null else throw error
}
