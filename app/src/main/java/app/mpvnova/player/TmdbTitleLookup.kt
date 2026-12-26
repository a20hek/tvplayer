package app.mpvnova.player

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection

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

    @Suppress("ReturnCount")
    fun lookup(query: TmdbTitleQuery, token: String): Int? {
        val tokenFingerprint = tmdbTokenFingerprint(token)
        cachedVerifiedSeries(query, tokenFingerprint)?.let { seriesId ->
            return resolveEpisodeForSeries(seriesId, preloadedEpisode = null, query, token, tokenFingerprint)
        }

        val candidates = searchCandidates(searchPath(query), token) ?: return null
        val match = TmdbCandidateMatching(query, token).select(candidates) ?: return null
        val id = match.item.strictInt("id")?.takeIf { it > 0 } ?: return null
        if (match.item.safeTitle(if (query.isEpisode) "name" else "title") == null) return null
        if (!query.isEpisode) return id
        if (match.episode == null) cacheVerifiedSeries(tokenFingerprint, query, id)
        return resolveEpisodeForSeries(id, match.episode, query, token, tokenFingerprint)
    }

    private fun searchPath(query: TmdbTitleQuery): String = addressOf(
        "search/${query.type}", "query" to query.title, "include_adult" to false, "language" to "en-US",
        (if (query.isEpisode) "first_air_date_year" else "year") to query.year,
    )

    private fun cachedVerifiedSeries(query: TmdbTitleQuery, tokenFingerprint: String): Int? {
        if (!query.isEpisode) return null
        val seriesKey = TmdbSeriesCacheKey(normalizedTmdbTitle(query.title), query.year)
        return TmdbTitleCache.getVerifiedSeries(tokenFingerprint, seriesKey)
    }

    private fun cacheVerifiedSeries(tokenFingerprint: String, query: TmdbTitleQuery, seriesId: Int) {
        val seriesKey = TmdbSeriesCacheKey(normalizedTmdbTitle(query.title), query.year)
        TmdbTitleCache.putVerifiedSeries(tokenFingerprint, seriesKey, seriesId)
    }

    /** [seriesId] if TMDB has the episode, and a name for it. */
    @Suppress("ReturnCount")
    private fun resolveEpisodeForSeries(
        seriesId: Int,
        preloadedEpisode: JSONObject?,
        query: TmdbTitleQuery,
        token: String,
        tokenFingerprint: String,
    ): Int? {
        val season = query.season
        val episode = query.episode
        if (preloadedEpisode == null && season != null && episode != null) {
            TmdbTitleCache.getEpisodeGroupSeason(tokenFingerprint, seriesId, season)?.let { cachedSeason ->
                return resolveCachedEpisodeGroupTitle(cachedSeason, episode)?.let { seriesId }
            }
        }
        val details = episodeDetails(preloadedEpisode, seriesId, query, token)
        if (details != null) {
            if (details.strictInt("season_number") != season ||
                details.strictInt("episode_number") != episode
            ) return null
            return details.safeTitle("name")?.let { seriesId }
        }
        return resolveTmdbEpisodeGroupTitle(seriesId, query, token, tokenFingerprint)?.let { seriesId }
    }

    private fun episodeDetails(
        preloadedEpisode: JSONObject?, id: Int, query: TmdbTitleQuery, token: String,
    ): JSONObject? = preloadedEpisode ?: try {
        requestTmdbJson("tv/$id/season/${query.season}/episode/${query.episode}?language=en-US", token)
    } catch (error: TmdbHttpException) {
        if (error.status == HttpURLConnection.HTTP_NOT_FOUND) null else throw error
    }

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

internal fun JSONObject.strictInt(key: String): Int? {
    val value = opt(key)
    return when {
        value is Int -> value
        value is Long && value in Int.MIN_VALUE..Int.MAX_VALUE -> value.toInt()
        else -> null
    }
}

private const val TMDB_MAX_RESPONSE_BYTES = 512 * 1024

internal class TmdbHttpException(val status: Int) : IOException("TMDB request failed with HTTP $status")

private val tmdbClient = HttpsClient()

/** [path] with its parameters, below TMDB's version 3 API. Blocking; interrupting the thread ends it. */
internal fun requestTmdbJson(path: String, key: String): JSONObject {
    val address = addressOf("https://api.themoviedb.org/3/$path", "api_key" to key)
    val (status, text) = tmdbClient.fetchText(
        HttpsCall(), HttpsRequest(OnlineService.TMDB_API, address, TMDB_MAX_RESPONSE_BYTES),
    )
    if (!isHttpSuccess(status)) throw TmdbHttpException(status)
    return parseStrictJson(text) as? JSONObject ?: throw JSONException("Not an object")
}
