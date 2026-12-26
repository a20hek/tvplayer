package app.mpvnova.player

import android.content.Context
import app.mpvnova.player.library.DetailsStore
import java.io.File

/** Searches the services the user has switched on, with the keys saved for them. */
internal class MultiProviderSubtitleService(private val context: Context) {
    private val openSubtitles = OpenSubtitlesClient()
    private val wyzie = WyzieSubtitlesClient()
    private val subdl = SubDlSubtitlesClient()

    fun cancel() {
        openSubtitles.cancel()
        wyzie.cancel()
        subdl.cancel()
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
        val needsImdb = SubtitleProvider.WYZIE in activeTargets || SubtitleProvider.SUBDL in activeTargets
        val imdbId = if (needsImdb) resolveImdbIdForQuery(query) else null
        return executeMultiProviderSearch(activeTargets, query, page, imdbId)
    }

    fun download(result: OpenSubtitlesResult, query: OpenSubtitlesQuery): File = when (result.provider) {
        SubtitleProvider.OPENSUBTITLES -> openSubtitles.download(account(), result, context.cacheDir)
        SubtitleProvider.WYZIE -> wyzie.download(keyOf(result.provider), result, context.cacheDir)
        SubtitleProvider.SUBDL -> subdl.download(keyOf(result.provider), result, context.cacheDir, query)
    }

    private fun account(): OpenSubtitlesCredentials =
        OpenSubtitlesSettings.credentials(context) ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)

    private fun keyOf(provider: SubtitleProvider): String =
        SubtitleProviderSettings.apiKey(context, provider) ?: fail(OpenSubtitlesFailureReason.AUTHENTICATION)

    private fun resolveTargetProviders(providerFilter: String): List<SubtitleProvider> {
        val enabled = SubtitleProviderSettings.enabledProviders(context)
        val specific = SubtitleProvider.fromIdOrNull(providerFilter)
        return if (specific != null && specific in enabled) listOf(specific) else enabled
    }

    private fun resolveImdbIdForQuery(query: OpenSubtitlesQuery): String? =
        findImdbId(query, if (DetailsStore.isOn(context)) TmdbSettings.key(context) else "")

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
        if (succeeded == 0) throw checkNotNull(firstError)
        return OpenSubtitlesSearchPage(results, page, totalPages)
    }

    private fun searchSingleProvider(
        provider: SubtitleProvider,
        query: OpenSubtitlesQuery,
        page: Int,
        imdbId: String?,
    ): OpenSubtitlesSearchPage = when (provider) {
        SubtitleProvider.OPENSUBTITLES -> openSubtitles.search(account(), query, page)
        SubtitleProvider.WYZIE -> OpenSubtitlesSearchPage(wyzie.search(keyOf(provider), query, imdbId), 1, 1)
        SubtitleProvider.SUBDL -> OpenSubtitlesSearchPage(subdl.search(keyOf(provider), query, imdbId), 1, 1)
    }
}
