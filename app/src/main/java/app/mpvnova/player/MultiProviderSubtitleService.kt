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

    /** What every service found. One that fails only counts when no other answers. */
    fun search(query: OpenSubtitlesQuery): List<OpenSubtitlesResult> {
        val targets = SubtitleProviderSettings.enabledProviders(context)
        val needsImdb = SubtitleProvider.WYZIE in targets || SubtitleProvider.SUBDL in targets
        val imdbId = if (needsImdb) resolveImdbIdForQuery(query) else null
        val results = mutableListOf<OpenSubtitlesResult>()
        var firstError: OpenSubtitlesException? = null
        var succeeded = 0
        for (provider in targets) {
            try {
                results += searchSingleProvider(provider, query, imdbId)
                succeeded++
            } catch (error: OpenSubtitlesException) {
                if (error.reason == OpenSubtitlesFailureReason.CANCELLED) throw error
                if (firstError == null) firstError = error
            }
        }
        if (succeeded == 0) firstError?.let { throw it }
        return results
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

    private fun resolveImdbIdForQuery(query: OpenSubtitlesQuery): String? =
        findImdbId(query, if (DetailsStore.isOn(context)) TmdbSettings.key(context) else "")

    private fun searchSingleProvider(
        provider: SubtitleProvider,
        query: OpenSubtitlesQuery,
        imdbId: String?,
    ): List<OpenSubtitlesResult> = when (provider) {
        SubtitleProvider.OPENSUBTITLES -> openSubtitles.search(account(), query)
        SubtitleProvider.WYZIE -> wyzie.search(keyOf(provider), query, imdbId)
        SubtitleProvider.SUBDL -> subdl.search(keyOf(provider), query, imdbId)
    }
}
