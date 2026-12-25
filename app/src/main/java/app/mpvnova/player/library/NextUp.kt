package app.mpvnova.player.library

import app.mpvnova.player.Progress

/** What to play next of a title, and how far in it is. */
internal class NextUp(val title: Title, val video: Video, val progress: Progress?, val atMs: Long)

/**
 * Where to go on: the file last played, or the episode after it when that one is finished.
 * Null when nothing was played yet or everything was seen.
 */
internal fun nextUp(title: Title, history: (String) -> Progress?): NextUp? {
    val played = title.videos.mapNotNull { video -> history(video.path)?.let { video to it } }
    val (last, progress) = played.maxByOrNull { it.second.atMs } ?: return null
    if (progress.isUnderway) return NextUp(title, last, progress, progress.atMs)
    val following = title.takeIf { it.isShow }?.videos?.dropWhile { it != last }?.drop(1)
        ?.firstOrNull { history(it.path)?.isFinished != true } ?: return null
    return NextUp(title, following, history(following.path)?.takeIf { it.isUnderway }, progress.atMs)
}

/** What to press Play on: where to go on, or else the first thing not seen, or else the first thing. */
internal fun playFirst(title: Title, history: (String) -> Progress?): NextUp = nextUp(title, history) ?: NextUp(
    title, title.videos.firstOrNull { history(it.path)?.isFinished != true } ?: title.videos.first(), null, 0L,
)

internal fun continueWatching(titles: List<Title>, history: (String) -> Progress?): List<NextUp> =
    titles.mapNotNull { nextUp(it, history) }.sortedByDescending { it.atMs }

/**
 * With spoilers hidden, only episodes that were started, and the one to watch next, show a name, a picture and
 * what happens in them.
 */
internal fun mayReveal(video: Video, title: Title, hideSpoilers: Boolean, history: (String) -> Progress?): Boolean =
    !hideSpoilers || !video.isEpisode || history(video.path) != null || playFirst(title, history).video == video
