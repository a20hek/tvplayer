package app.mpvnova.player

import java.io.File

object MediaTitleResolver {
    fun fileNameFromPath(path: String?): String? = path?.let { File(it).name }?.takeIf { it.isNotBlank() }

    /** The title inside the file when it has one of its own, otherwise a readable form of its name. */
    fun resolve(mediaTitle: String?, fileName: String?): String? {
        val embedded = mediaTitle?.trim()?.takeIf { it.isNotEmpty() && it != fileName }
        return embedded?.let(::displayTitleFromCandidate) ?: fileName?.let(::displayTitleFromCandidate)
    }

    private fun displayTitleFromCandidate(candidate: String): String? {
        val trimmed = candidate.trim().replace(FINAL_MEDIA_EXTENSION, "")
        val seasonEpisode = SEASON_EPISODE_PATTERN.find(trimmed)
        val releaseTag = if (seasonEpisode == null) RELEASE_TAG_PATTERN.find(trimmed) else null
        val displayTitle = when {
            seasonEpisode != null -> trimmed.substring(0, seasonEpisode.range.last + 1)
            releaseTag != null && releaseTag.range.first > 0 -> trimmed.substring(0, releaseTag.range.first)
            else -> trimmed
        }
        return normalizeReleaseTitle(displayTitle)
    }

    private fun normalizeReleaseTitle(value: String): String? {
        return value
            .replace(RELEASE_SEPARATOR_PATTERN, " ")
            .let(::cleanTitleBrackets)
            .replace(RELEASE_WHITESPACE_PATTERN, " ")
            .trim(' ', '.', '_', '-')
            .takeIf { it.isNotBlank() }
    }

    private val SEASON_EPISODE_PATTERN =
        Regex("""(?i)(?:^|[ ._\-\[(])S\d{1,2}E\d{1,3}(?:E\d{1,3})?(?=$|[ ._\-\])])""")

    private val RELEASE_SEPARATOR_PATTERN = Regex("[._]+")
    private val FINAL_MEDIA_EXTENSION = Regex("""(?i)\.(?:mkv|mp4|m4v|webm|avi|mov|ts|m2ts)$""")
    private val RELEASE_WHITESPACE_PATTERN = Regex("\\s+")

    private val RELEASE_TAG_PATTERN = Regex(
        "(?i)(?:^|[ ._\\-\\[(])(?:" +
            "2160p|1080p|720p|480p|web[-_. ]?dl|webrip|blu[-_. ]?ray|bluray|bd|bdrip|hdrip|remux|" +
            "nf|cr|amzn|hulu|dsnp|multi|repack|proper|x264|x265|" +
            "h[ ._-]?264|h[ ._-]?265|hevc|av1|aac|eac3|ddp?5[ ._-]?1|flac" +
            ")(?=$|[ ._\\-\\])])"
    )
}
