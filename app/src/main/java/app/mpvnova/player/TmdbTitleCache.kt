package app.mpvnova.player

import android.os.SystemClock
import java.security.MessageDigest

internal data class TmdbSeriesCacheKey(
    val normalizedTitle: String,
    val year: Int?,
)

internal data class CachedTmdbEpisodeGroupSeason(
    val titles: Map<Int, String>,
    val ambiguousEpisodes: Set<Int>,
)

private data class TmdbEpisodeGroupSeasonKey(
    val seriesId: Int,
    val season: Int,
)

private data class ExpiringEntry<T>(
    val value: T,
    val expiresAtMs: Long,
)

/**
 * Bounded, access-ordered in-memory TMDB cache, shared by the library and the subtitle search.
 * Entries are isolated by a SHA-256 fingerprint of the active TMDB credential so changing or
 * clearing the credential immediately invalidates cached results without storing the raw token.
 */
internal object TmdbTitleCache {
    private const val INITIAL_CAPACITY = 16
    private const val LOAD_FACTOR = 0.75f
    private const val MAX_SERIES_ENTRIES = 64
    private const val MAX_EPISODE_GROUP_SEASON_ENTRIES = 32
    private const val METADATA_TTL_MS = 24 * 60 * 60 * 1000L

    private var activeTokenFingerprint: String? = null
    private val verifiedSeries = lruMap<TmdbSeriesCacheKey, ExpiringEntry<Int>>()
    private val episodeGroupSeasons =
        lruMap<TmdbEpisodeGroupSeasonKey, ExpiringEntry<CachedTmdbEpisodeGroupSeason>>()

    @Synchronized
    fun getVerifiedSeries(tokenFingerprint: String, key: TmdbSeriesCacheKey): Int? {
        if (!matchesActiveToken(tokenFingerprint)) return null
        val entry = verifiedSeries[key] ?: return null
        if (SystemClock.elapsedRealtime() >= entry.expiresAtMs) {
            verifiedSeries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun putVerifiedSeries(tokenFingerprint: String, key: TmdbSeriesCacheKey, seriesId: Int) {
        if (tokenFingerprint.isEmpty()) return
        ensureTokenScope(tokenFingerprint)
        verifiedSeries[key] = ExpiringEntry(seriesId, SystemClock.elapsedRealtime() + METADATA_TTL_MS)
        trimToCapacity(verifiedSeries, MAX_SERIES_ENTRIES)
    }

    @Synchronized
    fun getEpisodeGroupSeason(
        tokenFingerprint: String,
        seriesId: Int,
        season: Int,
    ): CachedTmdbEpisodeGroupSeason? {
        if (!matchesActiveToken(tokenFingerprint)) return null
        val key = TmdbEpisodeGroupSeasonKey(seriesId, season)
        val entry = episodeGroupSeasons[key] ?: return null
        if (SystemClock.elapsedRealtime() >= entry.expiresAtMs) {
            episodeGroupSeasons.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun putEpisodeGroupSeason(
        tokenFingerprint: String,
        seriesId: Int,
        season: Int,
        seasonData: CachedTmdbEpisodeGroupSeason,
    ) {
        if (tokenFingerprint.isEmpty()) return
        ensureTokenScope(tokenFingerprint)
        episodeGroupSeasons[TmdbEpisodeGroupSeasonKey(seriesId, season)] =
            ExpiringEntry(seasonData, SystemClock.elapsedRealtime() + METADATA_TTL_MS)
        trimToCapacity(episodeGroupSeasons, MAX_EPISODE_GROUP_SEASON_ENTRIES)
    }

    @Synchronized
    fun clear() {
        activeTokenFingerprint = null
        verifiedSeries.clear()
        episodeGroupSeasons.clear()
    }

    private fun matchesActiveToken(tokenFingerprint: String): Boolean =
        tokenFingerprint.isNotEmpty() && activeTokenFingerprint == tokenFingerprint

    private fun ensureTokenScope(tokenFingerprint: String) {
        if (activeTokenFingerprint != tokenFingerprint) {
            verifiedSeries.clear()
            episodeGroupSeasons.clear()
            activeTokenFingerprint = tokenFingerprint
        }
    }

    private fun <K, V> lruMap(): LinkedHashMap<K, V> =
        LinkedHashMap(INITIAL_CAPACITY, LOAD_FACTOR, true)

    private fun <K, V> trimToCapacity(map: LinkedHashMap<K, V>, maxEntries: Int) {
        while (map.size > maxEntries) map.remove(map.keys.first())
    }
}

internal fun tmdbTokenFingerprint(token: String): String =
    if (token.isEmpty()) ""
    else MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8)).toHexString()
