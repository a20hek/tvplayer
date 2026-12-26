package app.mpvnova.player

internal data class PlayerTitlePresentation(
    val title: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
)

internal object PlayerTitleResolver {
    /** What [name] says, the name of a file without its ending. */
    fun resolve(name: String): PlayerTitlePresentation? {
        val fileName = "$name.mkv" // The release parser wants an ending that it knows.
        return resolveCleaned(
            AnimeReleaseTitle.cleanSource(MediaTitleResolver.resolve(name), fileName),
            AnimeReleaseTitle.cleanSource(name, fileName),
            AnimeReleaseTitle.parse(fileName),
        )
    }

    private fun resolveCleaned(
        displayTitle: String?,
        name: String?,
        release: PlayerTitlePresentation?,
    ): PlayerTitlePresentation? {
        return displayTitle.trimmedOrNull()?.let { fallbackTitle ->
            val candidates = listOfNotNull(fallbackTitle, name).mapNotNull(::episodeTitleParts)
            val primaryParts = candidates.firstOrNull()
            if (primaryParts == null) {
                release ?: cleanTitleBrackets(fallbackTitle).takeIf { it.isNotBlank() }
                    ?.let { PlayerTitlePresentation(it) }
            } else {
                val matchingParts = candidates.filter { candidate ->
                    candidate.season == primaryParts.season && candidate.episode == primaryParts.episode &&
                        compatibleEpisodeSeries(primaryParts.title, candidate.title)
                }
                val seriesTitle = matchingParts.firstOrNull { candidate ->
                    isExpandedEpisodeSeries(primaryParts.title, candidate.title)
                }?.title ?: reconcileAbsoluteEpisode(primaryParts, release)
                primaryParts.copy(
                    title = seriesTitle,
                    episodeTitle = matchingParts.firstNotNullOfOrNull { it.episodeTitle },
                )
            }
        }?.let(::cleanEpisodeTitle)
    }

    private fun reconcileAbsoluteEpisode(primary: PlayerTitlePresentation, release: PlayerTitlePresentation?): String {
        val title = release?.takeIf {
            it.season == primary.season && (it.episode == null || it.episode == primary.episode)
        }?.title
            ?: return primary.title
        val redundantEpisode = Regex("""^${Regex.escape(title)}\s+-\s*\d{1,4}$""", RegexOption.IGNORE_CASE)
        return if (redundantEpisode.matches(primary.title)) title else primary.title
    }

    private fun episodeTitleParts(candidate: String): PlayerTitlePresentation? {
        return SEASON_EPISODE_MARKER.find(candidate)?.let { seasonEpisode ->
            val seriesTitle = normalizeReleaseTitle(
                candidate.substring(0, seasonEpisode.range.first)
            ) ?: return@let null
            val suffix = candidate.substring(seasonEpisode.range.last + 1)
            val releaseTag = RELEASE_TAG_PATTERN.find(suffix)
            // "Show.S01E02.mkv.mp4" leaves an ending here, not a title.
            val episodeTitle = normalizeReleaseTitle(
                if (releaseTag == null) suffix else suffix.substring(0, releaseTag.range.first)
            )?.takeUnless { MEDIA_EXTENSION.matches(".$it") }
            PlayerTitlePresentation(
                title = seriesTitle,
                season = seasonEpisode.groupValues[1].toInt(),
                episode = seasonEpisode.groupValues[2].toInt(),
                episodeTitle = episodeTitle,
            )
        }
    }

    private val RELEASE_TAG_PATTERN = Regex("(?i)\\[(?:dvd|dvdrip)(?=[ ._\\-\\]])|$RELEASE_TAGS")
}
