package app.mpvnova.player.library

import app.mpvnova.player.MediaTitleResolver
import app.mpvnova.player.PlayerTitleResolver
import java.io.File
import java.util.Calendar

/** One video file, and what its name and folders say it is. */
internal data class Video(
    val path: String,
    val modifiedMs: Long,
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
) {
    val file: File get() = File(path)
    val isEpisode: Boolean get() = episode != null
}

/**
 * Reads what a file is from its name. A name that is only an episode number gets its show from the folder.
 * [numbered] says that the files beside it are numbered too, so "03 - Title" is an episode and not a film.
 */
internal fun describeVideo(path: String, modifiedMs: Long, numbered: Boolean = false): Video {
    val file = File(path)
    val stem = file.nameWithoutExtension
    val episodeOnly = episodeOnly(stem, numbered)
    val folder = showFolder(file)
    if (episodeOnly != null && folder != null) {
        val (name, year) = splitYear(folder, folder)
        return Video(
            path, modifiedMs, name, year,
            season = episodeOnly.season ?: seasonOf(file) ?: 1,
            episode = episodeOnly.episode,
            episodeTitle = episodeOnly.title,
        )
    }
    val plainName = if (GENERIC_NAME.matches(stem)) folder ?: stem else null
    val readable = "$stem.mkv" // Playlists have endings that the readers don't know.
    val read = if (plainName == null) {
        PlayerTitleResolver.resolve(MediaTitleResolver.resolve(null, readable), null, readable)
    } else null
    val (name, year) = splitYear(plainName ?: read?.title ?: stem, stem)
    val episode = read?.episode
    return Video(
        path, modifiedMs, name, year,
        season = if (episode == null) null else read.season ?: seasonOf(file) ?: 1,
        episode = episode,
        episodeTitle = read?.episodeTitle?.takeIf { episode != null },
    )
}

/** Whether a name starts with a number the way "03.mkv" and "03 - Title.mkv" do. */
internal fun startsWithNumber(name: String): Boolean = LEADING_NUMBER.containsMatchIn(name)

private class EpisodeOnly(val season: Int?, val episode: Int, val title: String?)

private fun episodeOnly(stem: String, numbered: Boolean): EpisodeOnly? {
    val full = SEASON_EPISODE.find(stem)
    val match = full ?: EPISODE_WORD.find(stem) ?: (if (numbered) LEADING_NUMBER.find(stem) else null) ?: return null
    val rest = stem.substring(match.range.last + 1).trim(' ', '.', '_', '-')
    val title = if (rest.isEmpty()) null else MediaTitleResolver.resolve(null, "$rest.mkv")
        ?.takeIf { it.any(Char::isLetter) && !RELEASE_START.containsMatchIn(it) }
    val numbers = match.groupValues.drop(1).filter { it.isNotEmpty() }.map { it.toInt() }
    return EpisodeOnly(if (full != null) numbers.first() else null, numbers.last(), title)
}

/** The folder that names the show: the one the file is in, or the one above a "Season 2". */
private fun showFolder(file: File): String? {
    var folder = file.parentFile
    while (folder != null && SEASON_FOLDER.matches(folder.name)) folder = folder.parentFile
    // Below a drive's own folder, such as /storage/emulated/0 or /storage/1234-ABCD.
    val name = folder?.takeIf { it.path.count { char -> char == '/' } > 2 }?.name ?: return null
    val show = name.replace(SEASON_SUFFIX, "")
    return if (GENERIC_FOLDER.matches(show)) null else MediaTitleResolver.resolve(null, "$show.mkv")
}

/** The season a folder's name gives. "Specials" has no number, and is season 0. */
private fun seasonOf(file: File): Int? = file.parentFile?.name?.let { folder ->
    (SEASON_FOLDER.find(folder) ?: SEASON_SUFFIX.find(folder))?.let { it.groupValues[1].toIntOrNull() ?: 0 }
}

/** Takes a year off the end of [title]. A year without brackets counts only when the name went on after it. */
private fun splitYear(title: String, source: String): Pair<String, Int?> {
    val match = TRAILING_YEAR.find(title) ?: return title to null
    val year = match.groupValues[2].toInt()
    val bracketed = match.value.endsWith(')') || match.value.endsWith(']')
    val wentOn = source.trimEnd().length > source.lastIndexOf(match.groupValues[2]) + match.groupValues[2].length
    val known = year <= Calendar.getInstance().get(Calendar.YEAR) + 1 && (bracketed || wentOn)
    return if (known) match.groupValues[1].trim() to year else title to null
}

private val SEASON_EPISODE = Regex("""(?i)^[\[(]?S?(\d{1,2})[ ._-]?[Ex](\d{1,3})(?=$|\D)""")
private val EPISODE_WORD = Regex("""(?i)^(?:E|Ep|Episode)[ ._-]*(\d{1,3})(?=$|\D)""")
private val LEADING_NUMBER = Regex("""^(\d{1,3})(?=$|\.\w+$|[ ._]*-|[._ ]\D)""")
private val SEASON_FOLDER = Regex("""(?i)^(?:season|series|s)[ ._-]*(\d{1,2})$|^specials$""")
private val SEASON_SUFFIX = Regex("""(?i)[ ._-]+[\[(]?(?:season|s)[ ._-]*(\d{1,2})(?=$|\D).*$""")
private val TRAILING_YEAR = Regex("""^(.*[^\s(\[._])[ ._]*[(\[]?\b((?:19|20)\d{2})[)\]]?$""")
private val GENERIC_NAME = Regex("""(?i)^(?:movie|film|video|main|title[ _]?t?\d+|\d{5}|vts[ _\d]*)$""")
private val GENERIC_FOLDER = Regex(
    "(?i)^(?:movies?|films?|videos?|tv|tv[ ._-]?shows?|shows?|series|anime|downloads?|media|dcim|camera|" +
        "new folder.*)$",
)
private val RELEASE_START = Regex("""(?i)^\W*(?:2160p|1080p|720p|480p|web|blu|bd|hdtv|x26|h26|hevc|av1)""")
