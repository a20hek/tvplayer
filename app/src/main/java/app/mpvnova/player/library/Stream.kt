package app.mpvnova.player.library

/** One track of a video file, as the file describes it. */
internal class Stream(
    val kind: Kind,
    /** Android's media type, or Matroska's own codec name. */
    val codec: String,
    val language: String?,
    val width: Int,
    val height: Int,
    val channels: Int,
) {
    enum class Kind { VIDEO, AUDIO, SUBTITLES, OTHER }
}
