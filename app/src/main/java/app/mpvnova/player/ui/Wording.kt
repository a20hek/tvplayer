package app.mpvnova.player.ui

import app.mpvnova.player.Progress
import app.mpvnova.player.library.Details
import app.mpvnova.player.library.NextUp
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video
import app.mpvnova.player.playback.MS_PER_SECOND
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MS_PER_MINUTE = 60_000f
private const val MINUTES_PER_HOUR = 60
private const val SECONDS_PER_MINUTE = 60
private const val DOT = " · "

/** "TV Show · Drama · 2013" */
internal fun kindLine(title: Title, details: Details?): String = listOfNotNull(
    if (title.isShow) "TV Show" else "Movie",
    details?.genre,
    (details?.year ?: title.year)?.toString(),
).joinToString(DOT)

/** "S1, E3" */
internal fun Video.number(): String? = episode?.let { "S${season ?: 1}, E$it" }

/** "3. Title", or "Episode 3" without a [name]. */
internal fun Video.numbered(name: String?): String = name?.let { "$episode. $it" } ?: "Episode $episode"

/** "1h 24m" */
internal fun minutes(ms: Long): String {
    val all = maxOf(1, (ms / MS_PER_MINUTE).roundToInt())
    val hours = all / MINUTES_PER_HOUR
    val rest = all % MINUTES_PER_HOUR
    return listOfNotNull("${hours}h".takeIf { hours > 0 }, "${rest}m".takeIf { rest > 0 }).joinToString(" ")
}

internal fun Progress.left(): String? = if (durationMs > 0) minutes(durationMs - positionMs) else null

/** The line at the foot of a card: "S1, E3 · 12m". */
internal fun footOf(next: NextUp): String {
    val time = next.progress?.left()
    return listOfNotNull(next.video.number(), time).joinToString(DOT).ifEmpty { "Play" }
}

/** What Play goes on with: "Season 1, Episode 3 · 12m left". */
internal fun standing(next: NextUp): String? {
    val video = next.video
    val number = video.episode?.let { episode ->
        if (next.title.seasons.size > 1) "Season ${video.season}, Episode $episode" else "Episode $episode"
    }
    return listOfNotNull(number, next.progress?.left()?.let { "$it left" }).joinToString(DOT).ifEmpty { null }
}

/** "1:02:33" or "4:05" */
internal fun clock(ms: Long): String {
    val seconds = maxOf(0, ms / MS_PER_SECOND)
    val minutes = seconds / SECONDS_PER_MINUTE
    val hours = minutes / MINUTES_PER_HOUR
    val tail = "%02d".format(Locale.ROOT, seconds % SECONDS_PER_MINUTE)
    return if (hours > 0) "$hours:%02d:$tail".format(Locale.ROOT, minutes % MINUTES_PER_HOUR) else "$minutes:$tail"
}

/** A delay with its sign: "+0.3 s". */
internal fun signed(value: Double, decimals: Int, unit: String): String {
    val sign = if (value > 0) "+" else if (value < 0) "−" else ""
    return "$sign%.${decimals}f $unit".format(Locale.ROOT, abs(value))
}
