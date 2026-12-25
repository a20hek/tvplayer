package app.mpvnova.player.library

/** One track of a video file, as the file describes it. */
internal class Stream(
    val kind: Kind,
    /** Android's media type, or Matroska's own codec name. */
    val codec: String,
    val language: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val channels: Int = 0,
) {
    enum class Kind { VIDEO, AUDIO, SUBTITLES, OTHER }
}
