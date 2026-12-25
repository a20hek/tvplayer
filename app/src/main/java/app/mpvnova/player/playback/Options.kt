package app.mpvnova.player.playback

import android.content.Context
import android.content.SharedPreferences
import android.system.Os
import androidx.core.content.ContextCompat
import app.mpvnova.player.Preferences
import app.mpvnova.player.mpvSetOptionString

internal const val PREF_DECODER = "video_decoder"
internal const val PREF_AUDIO_LANGUAGE = "audio_language"
internal const val PREF_SUBTITLE_LANGUAGE = "subtitle_language"
internal const val PREF_TEXT_SIZE = "text_size"

/** Set once subtitles were turned off while the sound was in the user's own language. */
internal const val PREF_NO_SUBTITLES_FOR_OWN_LANGUAGE = "no_subtitles_for_own_language"
internal const val DECODER_HARDWARE = "hardware"
internal const val DECODER_COPY = "copy"
internal const val DECODER_SOFTWARE = "software"
internal const val DEFAULT_LANGUAGE = "eng,en"

internal const val VIDEO_OUTPUT = "gpu"
private const val LOCAL_PROTOCOLS = "file,crypto,data"
private const val READ_AHEAD_BYTES = 64 * 1024 * 1024
private const val KEPT_BYTES = 32 * 1024 * 1024

/** The sizes subtitles can have, as a share of mpv's own. */
internal enum class TextSize(val title: String, val scale: Double) {
    SMALL("Small", 0.84), MEDIUM("Medium", 1.0), LARGE("Large", 1.2), EXTRA_LARGE("Extra Large", 1.45);

    companion object {
        fun of(preferences: SharedPreferences): TextSize =
            entries.getOrNull(preferences.getInt(PREF_TEXT_SIZE, 1)) ?: MEDIUM
    }
}

/** Tells a new mpv everything it has to know before it starts. */
internal fun configure(context: Context) {
    for ((name, value) in lockdownOptions()) {
        check(mpvSetOptionString(name, value) >= 0) { "mpv refused $name" }
    }
    val preferences = Preferences.of(context)
    // Without a config dir libass falls back to fontconfig's own lookup.
    Os.setenv("FONTCONFIG_FILE", SubtitleFonts.prepare(context).path, true)
    // The bundled libass draws thick outlines much faster in this mode.
    Os.setenv("LIBASS_EXPERIMENTAL_EDGES", "1", true)
    val options = pictureOptions(context, preferences) + soundOptions(context, preferences) +
        subtitleOptions(preferences) + PLAIN_OPTIONS
    for ((name, value) in options) mpvSetOptionString(name, value)
}

/**
 * mpv must stay offline and run nothing but the file it is given. mpv counts http links inside a
 * playlist as safe. With its own curl client off they all go to FFmpeg, whose protocol list
 * refuses them, both when mpv opens a stream and when a demuxer opens another one.
 */
internal fun lockdownOptions(): List<Pair<String, String>> = listOf(
    "config" to "no",
    "load-scripts" to "no",
    "load-auto-profiles" to "no",
    "load-commands" to "no",
    "load-console" to "no",
    "load-context-menu" to "no",
    "load-positioning" to "no",
    "load-select" to "no",
    "load-stats-overlay" to "no",
    "osc" to "no",
    "ytdl" to "no",
    "input-ipc-server" to "",
    "load-unsafe-playlists" to "no",
    "curl-enabled" to "no",
    "stream-lavf-o" to "protocol_whitelist=[$LOCAL_PROTOCOLS]",
    "demuxer-lavf-o" to "protocol_whitelist=[$LOCAL_PROTOCOLS]",
)

/** The app has its own screen, remote and memory, so mpv's are off. */
private val PLAIN_OPTIONS = listOf(
    "idle" to "yes",
    "osd-level" to "0",
    "osd-on-seek" to "no",
    "osd-bar" to "no",
    "input-default-bindings" to "no",
    "input-builtin-bindings" to "no",
    "autocreate-playlist" to "no",
    "resume-playback" to "no",
    "save-position-on-quit" to "no",
)

private fun pictureOptions(context: Context, preferences: SharedPreferences): List<Pair<String, String>> = listOf(
    "profile" to "fast",
    // There is no surface to draw on yet.
    "vo" to "null",
    "gpu-context" to "android",
    "opengl-es" to "yes",
    // mpv goes on in software by itself when the hardware can't do it.
    "hwdec" to when (preferences.getString(PREF_DECODER, "")) {
        DECODER_HARDWARE -> "mediacodec"
        DECODER_COPY -> "mediacodec-copy"
        DECODER_SOFTWARE -> "no"
        else -> "mediacodec,mediacodec-copy"
    },
    "hwdec-codecs" to "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1",
    "display-fps-override" to ContextCompat.getDisplayOrDefault(context).mode.refreshRate.toString(),
    "video-sync" to "audio",
    "deinterlace" to "no",
    "gpu-shader-cache-dir" to context.cacheDir.path,
    "icc-cache-dir" to context.cacheDir.path,
    "demuxer-max-bytes" to READ_AHEAD_BYTES.toString(),
    "demuxer-max-back-bytes" to KEPT_BYTES.toString(),
)

private fun soundOptions(context: Context, preferences: SharedPreferences): List<Pair<String, String>> {
    val untouched = context.audioPassthroughMpvCodecs(preferences)
    return listOf(
        "alang" to preferences.getString(PREF_AUDIO_LANGUAGE, DEFAULT_LANGUAGE).orEmpty(),
        "audio-set-media-role" to "yes",
        "audio-spdif" to untouched.joinToString(","),
        // Only AudioTrack can pass sound through. With OpenSL ES as a second choice mpv would quietly decode it.
        "ao" to if (untouched.isEmpty()) "audiotrack,opensles" else "audiotrack",
    )
}

private fun subtitleOptions(preferences: SharedPreferences): List<Pair<String, String>> = listOf(
    "slang" to preferences.getString(PREF_SUBTITLE_LANGUAGE, DEFAULT_LANGUAGE).orEmpty(),
    "subs-with-matching-audio" to
        if (preferences.getBoolean(PREF_NO_SUBTITLES_FOR_OWN_LANGUAGE, false)) "forced" else "yes",
    "sub-file-paths" to "subs:sub:subtitles:subtitle",
    "sub-scale" to TextSize.of(preferences).scale.toString(),
    "sub-font" to SubtitleFonts.FAMILY,
    "sub-outline-size" to "2.4",
    "sub-margin-y" to "44",
    // Shows a line that began before the place sought to, as long signs in anime do.
    "demuxer-mkv-subtitle-preroll" to "yes",
)
