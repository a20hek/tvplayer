package app.mpvnova.player

internal data class PlayerTitlePresentation(
    val title: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
)

internal object PlayerTitleResolver {
    fun resolve(displayTitle: String?, fileName: String?): PlayerTitlePresentation? {
        val display = AnimeReleaseTitle.cleanSource(displayTitle, fileName)
        val filename = AnimeReleaseTitle.cleanSource(fileName, fileName)
        return resolveCleaned(display, filename, AnimeReleaseTitle.parse(fileName))?.let { presentation ->
            presentation.copy(episodeTitle = presentation.episodeTitle ?: filenameEpisodeTitle(fileName, presentation))
        }
    }

    private fun resolveCleaned(
        displayTitle: String?,
        fileName: String?,
        release: PlayerTitlePresentation?,
    ): PlayerTitlePresentation? {
        return displayTitle.trimmedOrNull()?.let { fallbackTitle ->
            val candidates = listOfNotNull(fallbackTitle, fileName).mapNotNull(::episodeTitleParts)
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

    private fun filenameEpisodeTitle(filename: String?, identity: PlayerTitlePresentation): String? {
        val name = filename.trimmedOrNull()?.replace(MEDIA_EXTENSION, "") ?: return null
        val marker = SEASON_EPISODE_CAPTURE_PATTERN.find(name) ?: return null
        // Episode-only filenames can supply a subtitle, never a series identity.
        if (marker.range.first != 0 || marker.groupValues[1].toIntOrNull() != identity.season ||
            marker.groupValues[2].toIntOrNull() != identity.episode) return null
        val suffix = cleanEpisodeTitle(identity.copy(episodeTitle = name)).episodeTitle ?: return null
        val releaseTag = RELEASE_TAG_PATTERN.find(suffix)
        val title = normalizeTitle(releaseTag?.let { suffix.substring(0, it.range.first) } ?: suffix)
        return title?.takeUnless { isReleaseMetadata(it) || isReleaseGroupCredit(it) ||
            sameSeriesTitle(it, identity.title) }
    }

    private fun reconcileAbsoluteEpisode(primary: PlayerTitlePresentation, release: PlayerTitlePresentation?): String {
        val title = release?.takeIf {
            it.season == primary.season && (it.episode == null || it.episode == primary.episode)
        }?.title
            ?: return primary.title
        val redundantEpisode = Regex("""^${Regex.escape(title)}\s+-\s*\d{1,4}$""", RegexOption.IGNORE_CASE)
        return if (redundantEpisode.matches(primary.title)) title else primary.title
    }

    private fun isReleaseMetadata(title: String): Boolean {
        val isPath = title.contains("://") || title.contains('\\')
        val isFilename = MEDIA_EXTENSION.containsMatchIn(title) ||
            SEASON_EPISODE_CAPTURE_PATTERN.containsMatchIn(title)
        val isCredit = RELEASE_TAG_PATTERN.containsMatchIn(title) || ENCODER_CREDIT_PATTERN.containsMatchIn(title)
        return isPath || isFilename || isCredit
    }

    private fun episodeTitleParts(candidate: String?): PlayerTitlePresentation? {
        val withoutExtension = candidate.trimmedOrNull()?.replace(MEDIA_EXTENSION, "") ?: return null
        return SEASON_EPISODE_CAPTURE_PATTERN.find(withoutExtension)?.let { seasonEpisode ->
            val seriesTitle = normalizeTitle(
                withoutExtension.substring(0, seasonEpisode.range.first)
            ) ?: return@let null
            val suffix = withoutExtension.substring(seasonEpisode.range.last + 1)
            val releaseTag = RELEASE_TAG_PATTERN.find(suffix)
            // "Show.S01E02.mkv.mp4" leaves an ending here, not a title.
            val episodeTitle = normalizeTitle(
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

    private fun normalizeTitle(value: String): String? {
        return value.trim()
            .replace(RELEASE_SEPARATOR_PATTERN, " ")
            .let(::cleanTitleBrackets)
            .trim(' ', '-', '_', '.')
            .replace(RELEASE_WHITESPACE_PATTERN, " ")
            .trimmedOrNull()
    }

    private val SEASON_EPISODE_CAPTURE_PATTERN =
        Regex("""(?i)(?:^|[ ._\-\[(])S(\d{1,2})E(\d{1,3})(?:E\d{1,3})?(?=$|[ ._\-\])])""")
    private val RELEASE_SEPARATOR_PATTERN = Regex("[._]+")
    private val RELEASE_WHITESPACE_PATTERN = Regex("\\s+")
    private val RELEASE_TAG_PATTERN = Regex(
        "(?i)\\[(?:dvd|dvdrip)(?=[ ._\\-\\]])|(?:^|[ ._\\-\\[(])(?:" +
            "2160p|1080p|720p|480p|web[-_. ]?dl|webrip|blu[-_. ]?ray|bluray|bd|bdrip|hdrip|remux|" +
            "nf|cr|amzn|hulu|dsnp|multi|repack|proper|x264|x265|" +
            "h[ ._-]?264|h[ ._-]?265|hevc|av1|aac|eac3|ddp?5[ ._-]?1|flac" +
            ")(?=$|[ ._\\-\\])])"
    )
    private val ENCODER_CREDIT_PATTERN = Regex(
        """(?i)\b(?:encoded|encoding|ripped|rip|muxed|uploaded|release)\s+by\b|\bwww\.|\.(?:com|net|org)\b""",
    )
}
