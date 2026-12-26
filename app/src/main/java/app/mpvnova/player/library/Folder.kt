package app.mpvnova.player.library

import java.util.Locale

/** A folder on a drive, and every video below it in the order of their names. */
internal class Folder(val drive: Drive, val name: String, val videos: List<Video>)

/** The folders of [drive] to choose from. [all] may hold videos of other drives too. */
internal fun foldersOf(drive: Drive, all: List<Video>): List<Folder> {
    var root = drive.path + "/"
    val videos = all.filter { it.path.startsWith(root) }
    fun group() = videos.groupBy { it.path.removePrefix(root).substringBefore('/', missingDelimiterValue = "") }
    var folders = group()
    // A folder that holds everything says nothing, so its own folders are shown instead.
    while (folders.size == 1 && folders.keys.first().isNotEmpty()) {
        root += folders.keys.first() + "/"
        folders = group()
    }
    return folders.toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (folder, inside) ->
        Folder(drive, folder.ifEmpty { root.trimEnd('/').substringAfterLast('/') }, sortedByName(inside))
    }
}

/** "Episode 2" before "Episode 10". Sorting compares a name many times, so what it compares is made only once. */
internal fun sortedByName(videos: List<Video>): List<Video> =
    videos.map { it to sortKey(it.path) }.sortedBy { (_, key) -> key }.map { (video) -> video }

/** [path] in small letters, its numbers filled up with zeros. By hand, because a pattern takes four times as long. */
private fun sortKey(path: String): String = buildString {
    val name = path.lowercase(Locale.ROOT)
    var at = 0
    while (at < name.length) {
        var end = at
        while (end < name.length && name.codePointAt(end).let(Character::isDigit)) end = name.offsetByCodePoints(end, 1)
        if (end > at) repeat(NUMBER_WIDTH - (end - at)) { append('0') } else end++
        append(name, at, end)
        at = end
    }
}

private const val NUMBER_WIDTH = 6
