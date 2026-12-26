package app.mpvnova.player

object MediaTitleResolver {
    private val releaseTag = Regex("(?i)$RELEASE_TAGS")

    /** A readable form of [name], the name of a file without its ending or of a folder. */
    fun resolve(name: String): String? {
        val trimmed = name.trim()
        val seasonEpisode = SEASON_EPISODE_MARKER.find(trimmed)
        val tag = if (seasonEpisode == null) releaseTag.find(trimmed) else null
        val displayTitle = when {
            seasonEpisode != null -> trimmed.substring(0, seasonEpisode.range.last + 1)
            tag != null && tag.range.first > 0 -> trimmed.substring(0, tag.range.first)
            else -> trimmed
        }
        return normalizeReleaseTitle(displayTitle)
    }
}
