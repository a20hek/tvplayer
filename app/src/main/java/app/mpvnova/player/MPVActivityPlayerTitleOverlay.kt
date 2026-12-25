package app.mpvnova.player

import android.view.View
import androidx.core.view.isVisible

internal fun MPVActivity.updatePlayerTitleOverlay() {
    val title = currentVideoTitle?.trim().orEmpty()
    if (!shouldShowPlayerTitleOverlay(title)) {
        hidePlayerTitleOverlay()
        if (!playbackSession.playbackEnded && title.isNotBlank())
            resolvePlayerTitlePresentation(title, prefetchOnly = true)
        return
    }

    val wasHidden = !binding.playerTitleOverlay.isVisible
    val contentChanged = bindPlayerTitlePresentation(resolvePlayerTitlePresentation(title))
    binding.playerTitleOverlay.alpha = 1f
    binding.playerTitleOverlay.setVisibilityIfChanged(View.VISIBLE)
    if (wasHidden)
        updatePlayerToastPlacement()
    if (wasHidden || contentChanged)
        schedulePlayerTitleToastPlacement()
}

private fun MPVActivity.shouldShowPlayerTitleOverlay(title: String): Boolean =
    !playbackSession.playbackEnded &&
        title.isNotBlank() &&
        !overlayChrome.hasOpenDialog &&
        (binding.controls.isVisible || shouldShowTitleWhileControlsHidden())

internal fun MPVActivity.shouldShowTitleWhileControlsHidden(): Boolean =
    !playbackSession.playbackEnded &&
        showTitleOnPause &&
        psc.pause &&
        !decoderFallback.hi10pFallbackResumeAfter &&
        !overlayChrome.hasOpenDialog

private fun MPVActivity.hidePlayerTitleOverlay() {
    val wasVisible = binding.playerTitleOverlay.isVisible
    binding.playerTitleOverlay.setVisibilityIfChanged(View.GONE)
    if (wasVisible)
        updatePlayerToastPlacement()
}

private fun MPVActivity.resolvePlayerTitlePresentation(
    title: String,
    prefetchOnly: Boolean = false,
): PlayerTitlePresentation = tmdbTitleController.resolveInputs(
    inputs = OverlayTitleInputs(
        display = title,
        media = psc.meta.mediaTitle,
        filename = currentFileName,
    ),
    titleCache = overlayTitleCache,
    prefetchOnly = prefetchOnly,
)

internal data class OverlayTitleInputs(
    val display: String,
    val media: String?,
    val filename: String?,
)

internal class OverlayTitleCache {
    @Volatile
    private var last: Pair<OverlayTitleInputs, PlayerTitlePresentation>? = null

    fun peek(inputs: OverlayTitleInputs): PlayerTitlePresentation? =
        last?.let { (previous, title) -> if (inputs == previous) title else null }

    fun put(inputs: OverlayTitleInputs, parsed: PlayerTitlePresentation) {
        last = inputs to parsed
    }
}

private fun MPVActivity.bindPlayerTitlePresentation(presentation: PlayerTitlePresentation): Boolean {
    val season = presentation.season?.let { getString(R.string.player_title_season, it) }
    val episode = presentation.episode?.let { getString(R.string.player_title_episode_number, it) }
    val texts = listOf(
        binding.playerTitleSeason to season,
        binding.playerTitleEpisodeNumber to episode,
        binding.playerTitlePrimary to presentation.title,
        binding.playerTitleSecondary to presentation.episodeTitle,
    )
    val changed = texts.any { (view, text) -> view.text.toString() != text.orEmpty() }
    texts.forEach { (view, text) ->
        view.setTextIfChanged(text)
        view.setVisibilityIfChanged(if (text.isNullOrBlank()) View.GONE else View.VISIBLE)
    }
    binding.playerTitleContextSeparator.setVisibilityIfChanged(
        if (season != null && episode != null) View.VISIBLE else View.GONE,
    )
    binding.playerTitleContextRow.setVisibilityIfChanged(
        if (season != null || episode != null) View.VISIBLE else View.GONE,
    )
    return changed
}

private fun MPVActivity.schedulePlayerTitleToastPlacement() {
    binding.playerTitleOverlay.post {
        if (binding.playerTitleOverlay.isVisible)
            updatePlayerToastPlacement()
    }
}
