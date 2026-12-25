package app.mpvnova.player.ui

import app.mpvnova.player.Progress
import app.mpvnova.player.library.Details
import app.mpvnova.player.library.NextUp
import app.mpvnova.player.library.Picture
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video

/** Which pictures to try for what, the best first. Frames from the files are always there to fall back on. */
internal object Pictures {
    private const val HERO_WIDTH = 1280
    private const val CARD_WIDTH = 640

    /** A show is shown by its first episode, so its frame never gives anything away. */
    fun hero(title: Title, details: Details?): List<Picture> = listOfNotNull(
        details?.backdrop?.let { Picture.Online(it, "w1280") }, Picture.Frame(title.videos.first(), HERO_WIDTH),
    )

    fun poster(title: Title, details: Details?): List<Picture> = listOfNotNull(
        details?.poster?.let { Picture.Online(it, "w342") }, Picture.Frame(title.videos.first(), CARD_WIDTH),
    )

    fun logo(details: Details?): List<Picture> =
        listOfNotNull(details?.logo?.let { Picture.Online(it, "w500") })

    fun card(next: NextUp, details: Details?): List<Picture> = listOfNotNull(
        details?.backdrop?.let { Picture.Online(it, "w780") }, left(next.video, next.progress),
    )

    fun file(video: Video, progress: Progress?): List<Picture> = listOf(left(video, progress))

    /** An episode's own picture, or the show's when the episode is still to be seen. */
    fun episode(title: Title, video: Video, details: Details?, revealed: Boolean): List<Picture> = if (revealed) {
        listOfNotNull(
            details?.episode(video)?.still?.let { Picture.Online(it, "w500") }, Picture.Frame(video, CARD_WIDTH),
        )
    } else {
        listOfNotNull(
            details?.backdrop?.let { Picture.Online(it, "w780") }, Picture.Frame(title.videos.first(), CARD_WIDTH),
        )
    }

    /** The frame where the video was left. */
    private fun left(video: Video, progress: Progress?) =
        Picture.Frame(video, CARD_WIDTH, progress?.takeIf { it.isUnderway }?.positionMs)
}
