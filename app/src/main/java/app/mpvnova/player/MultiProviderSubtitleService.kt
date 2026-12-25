package app.mpvnova.player

import android.content.Context
import androidx.preference.PreferenceManager
import java.io.File

/** Searches the services the user has switched on, with the keys saved for them. */
internal class MultiProviderSubtitleService(
    private val context: Context,
    private val openSubtitles: OpenSubtitlesClient = OpenSubtitlesClient(),
    private val wyzie: WyzieSubtitlesClient = WyzieSubtitlesClient(),
    private val subdl: SubDlSubtitlesClient = SubDlSubtitlesClient(),
    private val imdbLookup: SubtitleImdbLookup = SubtitleImdbLookup(),
) {
    fun cancel() {
        openSubtitles.cancel()
        wyzie.cancel()
        subdl.cancel()
    }

    fun languages(): List<OpenSubtitlesLanguage> {
        val osAuth = OpenSubtitlesSettings.takeIf { it.isAvailable(context) }?.credentials(context)
        if (osAuth != null) {
            val remote = runCatching { openSubtitles.languages(osAuth) }.getOrNull()
            if (!remote.isNullOrEmpty()) return remote
        }
        return COMMON_SUBTITLE_LANGUAGES
    }

    fun search(
        providerFilter: String,
        query: OpenSubtitlesQuery,
        page: Int,
    ): OpenSubtitlesSearchPage {
        val targets = resolveTargetProviders(providerFilter)
        if (targets.isEmpty()) fail(OpenSubtitlesFailureReason.AUTHENTICATION)
        val activeTargets = if (page > 1) {
            targets.filter { it == SubtitleProvider.OPENSUBTITLES }
        } else {
            targets
        }
        if (activeTargets.isEmpty()) return OpenSubtitlesSearchPage(emptyList(), page, 1)
        if (activeTargets.size == 1 && activeTargets.first() == SubtitleProvider.OPENSUBTITLES) {
            val auth = OpenSubtitlesSettings.credentials(context) ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            return openSubtitles.search(auth, query, page)
        }
        val needsImdb = SubtitleProvider.WYZIE in activeTargets || SubtitleProvider.SUBDL in activeTargets
        val imdbId = if (needsImdb) resolveImdbIdForQuery(query) else null
        return executeMultiProviderSearch(activeTargets, query, page, imdbId)
    }

    fun download(
        result: OpenSubtitlesResult,
        cacheDir: File,
        query: OpenSubtitlesQuery?,
    ): OpenSubtitlesDownload = when (result.provider) {
        SubtitleProvider.OPENSUBTITLES -> {
            val auth = OpenSubtitlesSettings.credentials(context) ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            openSubtitles.download(auth, result, cacheDir)
        }
        SubtitleProvider.WYZIE -> {
            val key = SubtitleProviderSettings.apiKey(context, SubtitleProvider.WYZIE)
                ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            wyzie.download(key, result, cacheDir)
        }
        SubtitleProvider.SUBDL -> {
            val key = SubtitleProviderSettings.apiKey(context, SubtitleProvider.SUBDL)
                ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            subdl.download(key, result, cacheDir, query)
        }
    }

    private fun resolveTargetProviders(providerFilter: String): List<SubtitleProvider> {
        val enabled = SubtitleProviderSettings.enabledProviders(context)
        val specific = SubtitleProvider.fromIdOrNull(providerFilter)
        return if (specific != null && specific in enabled) listOf(specific) else enabled
    }

    private fun resolveImdbIdForQuery(query: OpenSubtitlesQuery): String? {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val tmdbEnabled = prefs.getBoolean(TmdbSettings.ENABLED, false)
        return imdbLookup.resolve(query, if (tmdbEnabled) TmdbSettings.key(context) else "")
    }

    private fun executeMultiProviderSearch(
        targets: List<SubtitleProvider>,
        query: OpenSubtitlesQuery,
        page: Int,
        imdbId: String?,
    ): OpenSubtitlesSearchPage {
        val results = mutableListOf<OpenSubtitlesResult>()
        var totalPages = 1
        var firstError: Throwable? = null
        var succeeded = 0
        for (provider in targets) {
            if (Thread.currentThread().isInterrupted) fail(OpenSubtitlesFailureReason.CANCELLED)
            val outcome = runCatching { searchSingleProvider(provider, query, page, imdbId) }
            outcome.onSuccess { subPage ->
                succeeded++
                results.addAll(subPage.results)
                if (provider == SubtitleProvider.OPENSUBTITLES) {
                    totalPages = maxOf(totalPages, subPage.totalPages)
                }
            }.onFailure { err ->
                if (err is OpenSubtitlesException && err.reason == OpenSubtitlesFailureReason.CANCELLED) {
                    throw err
                }
                if (firstError == null) firstError = err
            }
        }
        if (succeeded == 0 && firstError != null) throw checkNotNull(firstError)
        return OpenSubtitlesSearchPage(results, page, totalPages)
    }

    private fun searchSingleProvider(
        provider: SubtitleProvider,
        query: OpenSubtitlesQuery,
        page: Int,
        imdbId: String?,
    ): OpenSubtitlesSearchPage = when (provider) {
        SubtitleProvider.OPENSUBTITLES -> {
            val auth = OpenSubtitlesSettings.credentials(context) ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            openSubtitles.search(auth, query, page)
        }
        SubtitleProvider.WYZIE -> {
            if (page > 1) return OpenSubtitlesSearchPage(emptyList(), page, 1)
            val key = SubtitleProviderSettings.apiKey(context, SubtitleProvider.WYZIE)
                ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            OpenSubtitlesSearchPage(wyzie.search(key, query, imdbId), 1, 1)
        }
        SubtitleProvider.SUBDL -> {
            if (page > 1) return OpenSubtitlesSearchPage(emptyList(), page, 1)
            val key = SubtitleProviderSettings.apiKey(context, SubtitleProvider.SUBDL)
                ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)
            OpenSubtitlesSearchPage(subdl.search(key, query, imdbId), 1, 1)
        }
    }
}
