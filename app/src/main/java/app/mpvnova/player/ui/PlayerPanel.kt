package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mpvnova.player.Preferences
import app.mpvnova.player.WatchHistory
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.Details
import app.mpvnova.player.library.Finish
import app.mpvnova.player.library.Picture
import app.mpvnova.player.library.Video
import app.mpvnova.player.library.mayReveal
import app.mpvnova.player.library.readFacts
import app.mpvnova.player.playback.Chapter
import app.mpvnova.player.playback.Player

/** What lies below the player's controls: about the video, its chapters, and the other episodes. */
internal enum class Tab(val title: String) { INFO("Info"), EPISODES("Episodes"), CHAPTERS("Chapters") }

/** The tabs that have something to show for what is playing. */
internal fun tabsFor(player: Player): List<Tab> = listOfNotNull(
    Tab.INFO,
    Tab.EPISODES.takeIf { player.title.videos.size > 1 && player.title.isShow },
    Tab.CHAPTERS.takeIf { player.chapters.size > 1 },
)

@SuppressLint("ViewConstructor")
internal class PlayerPanel(stage: Stage, private val player: Player) : FrameLayout(stage.context) {
    private val episodes = CardField(context, CARDS, { WideCard(context) }, ::bindEpisode)
    private val chapters = CardField(context, CARDS, { WideCard(context) }, ::bindChapter)
    private val about = AboutPanel(stage)
    private var tab = Tab.INFO
    private var details: Details? = null
    private val hidesSpoilers get() = Preferences.of(context).getBoolean(PREF_HIDE_SPOILERS, true)

    init {
        clipChildren = false
        place(about, left = 80, top = 46, right = 80, height = 330)
        for (field in listOf(episodes, chapters)) place(field, left = 80, top = 56, right = 0, height = CARDS.height)
    }

    fun show(next: Tab) {
        tab = next
        about.visibility = if (tab == Tab.INFO) View.VISIBLE else View.GONE
        episodes.visibility = if (tab == Tab.EPISODES) View.VISIBLE else View.GONE
        chapters.visibility = if (tab == Tab.CHAPTERS) View.VISIBLE else View.GONE
        when (tab) {
            Tab.INFO -> about.show(player.title, player.video)
            Tab.EPISODES -> {
                val all = player.title.videos
                episodes.show(all, all.indexOf(player.video))
                Artwork.details(episodes, player.title) { found ->
                    details = found
                    episodes.rebind()
                }
            }
            Tab.CHAPTERS -> {
                val now = player.positionMs
                chapters.show(player.chapters, player.chapters.indexOfLast { it.atMs <= now }.coerceAtLeast(0))
            }
        }
    }

    fun light(on: Boolean) = when (tab) {
        Tab.INFO -> about.again.light(on)
        Tab.EPISODES -> episodes.light(on)
        Tab.CHAPTERS -> chapters.light(on)
    }

    fun move(key: Key) {
        if (tab == Tab.EPISODES) episodes.move(key) else if (tab == Tab.CHAPTERS) chapters.move(key)
    }

    /** Does what the highlighted thing is for. */
    fun press() {
        when (tab) {
            Tab.INFO -> {
                about.again.press()
                player.seek(0)
            }
            Tab.EPISODES -> episodes.current?.let {
                episodes.currentCard?.press()
                if (it != player.video) player.open(it)
            }
            Tab.CHAPTERS -> chapters.current?.let {
                chapters.currentCard?.press()
                player.seek(it.atMs)
            }
        }
        player.setPaused(false)
    }

    private fun bindEpisode(card: Card, video: Video) {
        val title = player.title
        val playing = video == player.video
        val open = playing || mayReveal(video, title, hidesSpoilers, WatchHistory::get)
        val name = if (open) details?.episode(video)?.name ?: video.episodeTitle else null
        val progress = WatchHistory[video.path]
        card as WideCard
        card.caption(name?.let { "${video.episode}. $it" } ?: "Episode ${video.episode}")
        when {
            playing -> card.line("Playing", player.positionMs.toFloat() / maxOf(1, player.durationMs))
            progress?.isUnderway == true -> card.line(progress.left()?.let { "$it left" }.orEmpty(), progress.fraction)
            progress?.isFinished == true -> card.line("Watched", 0f)
            else -> card.line("Play", 0f)
        }
        Artwork.show(card.art, title, { Pictures.episode(title, video, it, open) }) { card.art.bitmap = it }
    }

    /** What is still to come stays a blur while spoilers are hidden. */
    private fun bindChapter(card: Card, chapter: Chapter) {
        val index = player.chapters.indexOf(chapter)
        val open = chapter.atMs <= player.positionMs || !hidesSpoilers || !player.title.isShow
        card as WideCard
        card.caption(chapter.title ?: "Chapter ${index + 1}")
        card.line(clock(chapter.atMs), 0f)
        val picture = Picture.Frame(player.video, FRAME_WIDTH, chapter.atMs + PAST_THE_CUT_MS)
        Artwork.show(card.art, null, { listOf(picture) }, HAZE.takeUnless { open }) { card.art.bitmap = it }
    }

    companion object {
        const val HEIGHT = 420
        private const val FRAME_WIDTH = 640
        private const val PAST_THE_CUT_MS = 3_000L
        private val CARDS = Shape(width = 320, height = 180, gapX = 40, visible = 5)
        private val HAZE = Finish("haze") { picture: Bitmap ->
            Bitmap.createScaledBitmap(picture, 64, 36, true).blurred(3, 1.2f)
        }
    }
}

/** The poster and what the video is about. */
@SuppressLint("ViewConstructor")
private class AboutPanel(stage: Stage) : LinearLayout(stage.context) {
    private val poster = PosterCard(context, 220, 330, 18)
    private val name = context.label(40, Weight.BOLD, leading = 1.2, tracking = -0.03)
    private val about = context.label(25, color = Ink.white(0.76), leading = 1.42, lines = 4)
    val again = GlassButton(context, stage.backdrop, Icon.AGAIN, "From Beginning")

    init {
        clipChildren = false
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(poster)
        val words = LinearLayout(context).apply {
            orientation = VERTICAL
            clipChildren = false
            addView(name)
            addView(about, LayoutParams(u(820), LayoutParams.WRAP_CONTENT).apply { topMargin = u(10) })
            addView(again, across(top = 26).apply { width = LayoutParams.WRAP_CONTENT })
        }
        addView(words, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = u(44) })
    }

    fun show(title: app.mpvnova.player.library.Title, video: Video) {
        val number = listOfNotNull(video.number(), video.episodeTitle).joinToString(" · ")
        name.text = number.ifEmpty { title.name }
        about.say(null)
        poster.title(title.name)
        poster.poster(isPoster = false)
        Artwork.show(poster.art, title, { found ->
            Pictures.poster(title, found)
        }) { poster.art.bitmap = it }
        Artwork.details(this, title) { found ->
            val episode = found?.episode(video)
            episode?.name?.let { name.text = it }
            poster.poster(found?.poster != null)
            val words = episode?.about ?: found?.about
            if (words != null) about.say(words) else describe(video)
        }
    }

    /** Without TMDB there is still the file to tell about. */
    private fun describe(video: Video) = Artwork.later(about, { readFacts(video) }) { found ->
        val picture = listOfNotNull(found?.lines, found?.codec).joinToString(" · ")
        val sound = found?.audio.orEmpty().joinToString(", ")
        about.say(listOf(picture, sound).filter { it.isNotEmpty() }.joinToString("\n"))
    }
}
