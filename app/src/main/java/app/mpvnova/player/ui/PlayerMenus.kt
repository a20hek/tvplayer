package app.mpvnova.player.ui

import app.mpvnova.player.playback.Player
import app.mpvnova.player.playback.TextSize
import kotlin.math.roundToInt

private const val MS_PER_SECOND = 1000.0

/** The three menus over the video: subtitles, sound and speed. */
internal class PlayerMenus(private val stage: Stage, private val player: Player, private val find: () -> Unit) {
    enum class Kind(val icon: Icon, val title: String) {
        SUBTITLES(Icon.SUBTITLES, "Subtitles"), AUDIO(Icon.AUDIO, "Audio"), SPEED(Icon.SPEED, "Speed")
    }

    fun open(kind: Kind) {
        val entries = when (kind) {
            Kind.SUBTITLES -> subtitles()
            Kind.AUDIO -> sound()
            Kind.SPEED -> speeds()
        }
        Menu(stage, listOf(Entry(kind.title)) + entries, Corner(right = 80, bottom = 300))
    }

    private fun subtitles(): List<Entry> {
        val tracks = player.subtitles
        val none = tracks.none { it.selected }
        return listOf(Entry("Off", chosen = none) { player.chooseSubtitle(null) }) +
            tracks.map { Entry(player.nameOf(it), chosen = it.selected) { player.chooseSubtitle(it) } } +
            listOf(
                Entry(""),
                Entry(
                    "Delay", Icon.CLOCK, value = { signed(player.subtitleDelayMs / MS_PER_SECOND, 1, "s") },
                    adjust = { player.subtitleDelayMs = moved(player.subtitleDelayMs, it * TEXT_STEP_MS) },
                ),
                Entry("Size", Icon.SIZE, value = { player.textSize.title }, adjust = ::resize),
                Entry("Find Online", Icon.SEARCH, more = true) { find() },
            )
    }

    private fun moved(delayMs: Int, by: Int) = (delayMs + by).coerceIn(-MOST_MS, MOST_MS)

    private fun resize(step: Int) {
        TextSize.entries.getOrNull(player.textSize.ordinal + step)?.let(player::changeTextSize)
    }

    private fun sound(): List<Entry> =
        player.sounds.map { Entry(player.nameOf(it), chosen = it.selected) { player.chooseSound(it) } } + listOf(
            Entry(""),
            Entry(
                "Delay", Icon.CLOCK, value = { signed(player.soundDelayMs.toDouble(), 0, "ms") },
                adjust = { player.soundDelayMs = moved(player.soundDelayMs, it * SOUND_STEP_MS) },
            ),
        )

    private fun speeds(): List<Entry> = SPEEDS.map { speed ->
        val percent = (speed * 100).roundToInt()
        val name = if (percent == 100) "Normal" else "${(percent / 100.0).toString().trimEnd('0').trimEnd('.')}×"
        Entry(name, chosen = speed == player.speed) {
            if (!player.changeSpeed(speed)) stage.toast(Icon.SPEED, "Not While Sound Is Passed Through")
        }
    }

    private companion object {
        const val TEXT_STEP_MS = 100
        const val SOUND_STEP_MS = 25
        const val MOST_MS = 60_000
        val SPEEDS = listOf(0.75, 1.0, 1.25, 1.5, 2.0)
    }
}
