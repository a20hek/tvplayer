package app.mpvnova.player

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.text.Normalizer
import java.util.Locale

/** Verify aliases returned by search instead of accepting a popular but unrelated result. */
internal class TmdbCandidateMatching(
    private val query: TmdbTitleQuery,
    private val token: String,
) {
    /** The ids of all that have the name, or else an alias like it. Null when not every alias could be checked. */
    fun sameName(candidates: List<JSONObject>): List<Int>? {
        val nameKey = if (query.isEpisode) "name" else "title"
        val dateKey = if (query.isEpisode) "first_air_date" else "release_date"
        val eligible = candidates.filter {
            query.year == null || tmdbDateYear(it.optString(dateKey)) == query.year
        }
        val name = normalizedTmdbTitle(query.title)
        val exact = eligible.filter { candidate ->
            listOfNotNull(candidate.safeTitle(nameKey), candidate.safeTitle("original_$nameKey"))
                .any { normalizedTmdbTitle(it) == name }
        }
        if (exact.isNotEmpty()) return exact.map { it.getInt("id") }
        if (eligible.size > MAX_ALIAS_CANDIDATES) return null
        return aliasMatches(eligible.map { it.getInt("id") }, name, nameKey)
    }

    /** Tells shows of the same name apart by the title of the episode. Null when that leaves any doubt. */
    fun withThisEpisode(shows: List<Int>): Int? {
        val episodeTitle = query.episodeTitle?.let(::normalizedTmdbTitle) ?: return null
        if (shows.size > MAX_ALIAS_CANDIDATES) return null
        val matches = shows.filter { id ->
            val episode = try {
                requestTmdbJson("tv/$id/season/${query.season}/episode/${query.episode}?language=en-US", token)
            } catch (error: TmdbHttpException) {
                if (error.status == HttpURLConnection.HTTP_NOT_FOUND) return@filter false
                throw error
            }
            if (episode.strictInt("season_number") != query.season ||
                episode.strictInt("episode_number") != query.episode) return null
            val name = episode.safeTitle("name") ?: return null
            normalizedTmdbTitle(name) == episodeTitle
        }
        return matches.singleOrNull()
    }

    private fun aliasMatches(ids: List<Int>, name: String, nameKey: String): List<Int>? =
        ids.filter { id ->
            val parts = "append_to_response=alternative_titles,translations"
            val details = requestTmdbJson("${query.type}/$id?$parts&language=en-US", token)
            if (details.strictInt("id") != id) return null
            val alternatives = details.optJSONObject("alternative_titles")
                ?.optJSONArray(if (query.isEpisode) "results" else "titles") ?: return null
            val translations = details.optJSONObject("translations")?.optJSONArray("translations") ?: return null
            val foundAlternative = alternatives.hasMatchingTitle("title", name) { it } ?: return null
            translations.hasMatchingTitle(nameKey, name, foundAlternative) { it.optJSONObject("data") } ?: return null
        }

    companion object {
        private const val MAX_ALIAS_CANDIDATES = 4
    }
}

private inline fun JSONArray.hasMatchingTitle(
    key: String, name: String, alreadyMatched: Boolean = false, select: (JSONObject) -> JSONObject?,
): Boolean? {
    var matched = alreadyMatched
    for (index in 0 until length()) {
        val entry = optJSONObject(index)?.let(select)?.takeIf { it.opt(key) is String } ?: return null
        if (!matched) matched = entry.safeTitle(key)?.let(::normalizedTmdbTitle) == name
    }
    return matched
}

private val LATIN_DIACRITICS = Regex("[\\u0300-\\u036f]")
private val TITLE_FORMATTING = Regex("[^\\p{L}\\p{N}!?+%&]")
private val TMDB_DATE = Regex("""([0-9]{4})-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12][0-9]|3[01])""")

internal fun normalizedTmdbTitle(value: String): String {
    // Preserve distinguishing !/!!, plus/percent signs, and Japanese voiced marks.
    val decomposed = Normalizer.normalize(value, Normalizer.Form.NFKD).replace(LATIN_DIACRITICS, "")
    return Normalizer.normalize(decomposed, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace(TITLE_FORMATTING, "")
}

internal fun tmdbDateYear(value: String): Int? = TMDB_DATE.matchEntire(value)?.groupValues?.get(1)?.toIntOrNull()
