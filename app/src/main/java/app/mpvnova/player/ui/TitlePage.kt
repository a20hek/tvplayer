package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.Details
import app.mpvnova.player.library.Facts
import app.mpvnova.player.library.NextUp
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video
import app.mpvnova.player.library.playFirst
import app.mpvnova.player.library.readFacts
import java.util.Locale

/** One film or show: Play, and below it the episodes, or what the file is made of. */
@SuppressLint("ViewConstructor")
internal class TitlePage(private val browser: Browser) : Page(browser.stage) {
    private val scene = KeyArt(context, deep = true)
    private val lead = Lead(context, large = true)
    private val play = GlassButton(context, scene.backdrop, Icon.PLAY, "Play")
    private val again = GlassButton(context, scene.backdrop, Icon.AGAIN, description = "Play From Beginning")
    private val seen = GlassButton(context, scene.backdrop, Icon.CHECK, description = "Mark as Watched")
    private val season = GlassButton(context, scene.backdrop, null, "Season 1")
    private var buttons = listOf(play, again, seen)
    private val acts = LinearLayout(context).apply { clipChildren = false }
    private val top = context.layer()
    private val column = context.layer()
    private val episodes = CardField(context, EPISODES, { EpisodeCard(context) }, ::bindEpisode)
    private val facts = List(3) { InfoCard(context, FACTS[it]) }

    private var title: Title? = null
    private var next: NextUp? = null
    private var details: Details? = null
    private var button = 0
    private var fact = 0
    private var below = false
    private var lit = false

    init {
        setBackgroundColor(Ink.PAGE)
        column.addView(top, FrameLayout.LayoutParams(FILL, u(CANVAS_HEIGHT)))
        top.addView(scene, FrameLayout.LayoutParams(FILL, FILL))
        top.place(lead, left = SIDE, bottom = 214, width = 760)
        listOf(play, again, seen, season).forEachIndexed { index, view ->
            acts.addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { if (index > 0) marginStart = u(22) })
        }
        top.place(acts, left = SIDE, bottom = 118)
        column.place(episodes, left = SIDE, top = BELOW, right = 0, height = EPISODES.height)
        facts.forEachIndexed { index, card ->
            val left = SIDE + index * (FACT_WIDTH + FACT_GAP)
            column.place(card, left = left, top = BELOW, width = FACT_WIDTH, height = 250)
        }
        addView(column, LayoutParams(FILL, u(PAGE_HEIGHT)))
    }

    fun show(shown: Title) {
        title = shown
        details = null
        button = 0
        fact = 0
        below = false
        scene.show(null)
        fill(shown, fresh = true)
        settle(animated = false)
    }

    /** After playing something, or a change on the drives. */
    fun refresh() {
        val old = title ?: return
        val now = browser.shelf.title(old.id) ?: return
        title = now
        light(false)
        fill(now, fresh = false)
        if (lit) light(true)
    }

    private fun fill(shown: Title, fresh: Boolean) {
        val upNext = playFirst(shown, browser.history).also { next = it }
        buttons = if (shown.seasons.size > 1) listOf(play, again, seen, season) else listOf(play, again, seen)
        button = minOf(button, buttons.lastIndex)
        season.visibility = if (season in buttons) View.VISIBLE else View.GONE
        play.title(playLabel(shown, upNext))
        lead.show(shown, lengthOf(shown, null))
        lead.signs(emptyList())
        Artwork.show(scene, shown, { Pictures.hero(shown, it) }, large = true, put = scene::show)
        episodes.visibility = if (shown.isShow) View.VISIBLE else View.GONE
        facts.forEach { it.visibility = if (shown.isShow) View.GONE else View.VISIBLE }
        if (shown.isShow) {
            episodes.show(shown.videos, if (fresh || !below) shown.videos.indexOf(upNext.video) else episodes.selected)
            seasonLabel()
        }
        Artwork.details(episodes, shown) { found ->
            details = found
            if (shown.isShow) episodes.rebind()
        }
        Artwork.later(lead, { readFacts(upNext.video) }) { found -> showFacts(shown, upNext.video, found) }
    }

    private fun playLabel(shown: Title, upNext: NextUp): String {
        val verb = if (upNext.progress != null) "Resume" else "Play"
        val video = upNext.video
        return when {
            !shown.isShow -> verb
            shown.seasons.size > 1 -> "$verb S${video.season}, E${video.episode}"
            else -> "$verb Episode ${video.episode}"
        }
    }

    private fun lengthOf(shown: Title, found: Facts?): String? = when {
        shown.isShow && shown.seasons.size > 1 -> "${shown.seasons.size} Seasons"
        shown.isShow -> if (shown.videos.size == 1) "1 Episode" else "${shown.videos.size} Episodes"
        else -> found?.durationMs?.takeIf { it > 0 }?.let(::minutes)
    }

    private fun showFacts(shown: Title, video: Video, found: Facts?) {
        lead.standing(lengthOf(shown, found))
        lead.signs(listOfNotNull(found?.quality, found?.sound, "CC".takeIf { found?.subtitles?.isNotEmpty() == true }))
        val gigabytes = video.file.length() / BYTES_PER_GB
        val size = if (gigabytes >= 1) "%.1f GB".format(Locale.ROOT, gigabytes)
        else "%.0f MB".format(Locale.ROOT, gigabytes * 1000)
        val kind = listOfNotNull(video.file.extension.uppercase(Locale.ROOT), found?.lines, found?.codec)
        facts[0].say(listOf(kind.joinToString(" · "), size))
        facts[1].say(found?.audio.orEmpty().ifEmpty { listOf("No Languages Given") })
        facts[2].say(found?.subtitles.orEmpty().ifEmpty { listOf("None") })
    }

    private fun bindEpisode(card: Card, video: Video) {
        val shown = title ?: return
        val open = browser.mayReveal(video, shown)
        val known = details?.episode(video)
        val progress = browser.history(video.path)
        card as EpisodeCard
        val name = if (open) known?.name ?: video.episodeTitle else null
        val number = listOfNotNull(
            "SEASON ${video.season}".takeIf { shown.seasons.size > 1 },
            "EPISODE ${video.episode}".takeIf { name != null },
        ).joinToString(" · ")
        val about = known?.about?.takeIf { open }.orEmpty()
        card.show(number, name ?: "Episode ${video.episode}", about, seen = progress?.isFinished == true)
        val underway = progress?.takeIf { it.isUnderway }
        card.line(underway?.left()?.let { "$it left" } ?: "Play", underway?.fraction ?: 0f)
        Artwork.show(card.art, shown, { Pictures.episode(shown, video, it, open) }, EpisodeCard.RUN_OUT) {
            card.art.bitmap = it
        }
    }

    override fun focus(on: Boolean) {
        lit = on
        light(on)
    }

    private fun light(on: Boolean) = when {
        !below -> buttons[button].light(on)
        title?.isShow == true -> episodes.light(on)
        else -> facts[fact].light(on)
    }

    override val canHold: Boolean get() = below && title?.isShow == true

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.UP -> if (below) move(down = false)
            Key.DOWN -> if (!below) move(down = true)
            Key.LEFT, Key.RIGHT -> sideways(key)
            Key.OK -> press()
            Key.PLAY -> next?.let { browser.play(if (canHold) episodes.current ?: it.video else it.video) }
            Key.HOLD -> episodes.current?.let { video ->
                episodes.currentCard?.let { browser.menuFor(it, video, title, wholeTitle = false) }
            }
            Key.BACK -> if (below) move(down = false) else browser.closeTitle()
            else -> Unit
        }
    }

    private fun sideways(key: Key) {
        val step = if (key == Key.LEFT) -1 else 1
        if (canHold) {
            episodes.move(key)
            seasonLabel()
            return
        }
        val size = if (below) facts.size else buttons.size
        val from = if (below) fact else button
        if (from + step !in 0 until size) return
        light(false)
        if (below) fact += step else button += step
        light(true)
    }

    private fun seasonLabel() = season.title("Season ${episodes.current?.season ?: 1}")

    private fun move(down: Boolean) {
        light(false)
        below = down
        light(true)
        settle(animated = true)
    }

    private fun settle(animated: Boolean) {
        val y = if (!below) 0 else if (title?.isShow == true) SHOW_SHIFT else FILM_SHIFT
        column.animate().translationY(-uf(y)).setInterpolator(Spring.GLIDE)
            .setDuration(if (animated) Spring.GLIDE_MS else 0).start()
    }

    private fun press() {
        val shown = title ?: return
        val upNext = next ?: return
        if (below) {
            if (shown.isShow) {
                episodes.currentCard?.press()
                episodes.current?.let { browser.play(it) }
            }
            return
        }
        buttons[button].press()
        when (buttons[button]) {
            play -> browser.play(upNext.video)
            again -> browser.play(upNext.video, fromStart = true)
            seen -> {
                val done = browser.history(upNext.video.path)?.isFinished == true
                browser.mark(listOf(upNext.video), !done)
            }
            else -> chooseSeason(shown)
        }
    }

    private fun chooseSeason(shown: Title) {
        val now = episodes.current?.season
        val entries = shown.seasons.map { number ->
            Entry(if (number == 0) "Specials" else "Season $number", chosen = number == now) {
                episodes.select(shown.videos.indexOfFirst { it.season == number })
                seasonLabel()
                move(down = true)
            }
        }
        Menu(browser.stage, entries, Corner(left = SEASON_MENU_LEFT, bottom = 210))
    }

    private companion object {
        val EPISODES = Shape(width = 410, height = 430, gapX = 40, visible = 4)
        val FACTS = listOf("File", "Audio", "Subtitles")
        const val SIDE = 80
        const val BELOW = 1037
        const val PAGE_HEIGHT = 1700
        const val SHOW_SHIFT = 690
        const val FILM_SHIFT = 560
        const val FACT_WIDTH = 560
        const val FACT_GAP = 40
        const val SEASON_MENU_LEFT = 560
        const val BYTES_PER_GB = 1_000_000_000f
    }
}

/** A few lines about the file. */
@SuppressLint("ViewConstructor")
private class InfoCard(context: android.content.Context, heading: String) : LinearLayout(context), Lit {
    private val lines = context.label(25, leading = 1.5, lines = 4)
    private val bright = roundRect(Ink.white(0.18), uf(24))
    private val dim = roundRect(Ink.white(0.07), uf(24))

    override var lit = false
        set(value) {
            if (field == value) return
            field = value
            background = if (value) bright else dim
            grow(if (value) 1.05f else 1f, 0f)
        }

    init {
        orientation = VERTICAL
        background = dim
        setPadding(u(32), u(28), u(32), u(28))
        addView(context.label(22, Weight.SEMIBOLD, Ink.white(0.55)).apply { text = heading })
        addView(lines, LayoutParams(FILL, LayoutParams.WRAP_CONTENT).apply { topMargin = u(14) })
    }

    fun say(words: List<String>) { lines.text = words.take(4).joinToString("\n") }
}
