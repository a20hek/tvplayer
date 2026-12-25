package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.NextUp
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.continueWatching
import app.mpvnova.player.library.playFirst

/** What to go on with, large, and below it the shelves. */
@SuppressLint("ViewConstructor")
internal class HomePage(private val browser: Browser) : Page(browser.stage) {
    private val scene = KeyArt(context, deep = false)
    private val lead = Lead(context, large = false)
    private val play = GlassButton(context, scene.backdrop, Icon.PLAY, "Play")
    private val seen = GlassButton(context, scene.backdrop, Icon.CHECK, description = "Mark as Watched")
    private val info = GlassButton(context, scene.backdrop, Icon.INFO, description = "More Info")
    private val buttons = listOf(play, seen, info)
    private val dots = Dots(context)
    private val next = ImageView(context).apply { setImageDrawable(IconDrawable(Icon.RIGHT, u(40))) }
    private val where = Whereabouts(context, scene.backdrop, Icon.HOME, "Home")
    private val top = context.layer()
    private val column = context.layer()
    private val nothing = Nothing(browser)

    private val watching = Row("Continue Watching", CardField(context, WIDE, { WideCard(context) }, ::bindWide))
    private val recent = Row("Recently Added", CardField(context, POSTER, { PosterCard(context) }, ::bindPoster))
    private val shows = Row("TV Shows", CardField(context, POSTER, { PosterCard(context) }, ::bindPoster))
    private val films = Row("Movies", CardField(context, POSTER, { PosterCard(context) }, ::bindPoster))
    private var rows = emptyList<Row<*>>()

    private var heroes = emptyList<NextUp>()
    private var hero = 0
    private var button = 0

    /** 0 is the picture at the top, 1 the first shelf. */
    private var row = 0
    private var lit = false

    private inner class Row<T : Any>(name: String, val cards: CardField<T>) {
        val heading: TextView = context.label(32, Weight.BOLD, Ink.white(0.50), leading = 1.19, tracking = -0.022)
            .apply { text = name }
        val view = context.layer().apply {
            place(heading, left = SIDE, top = 0)
            place(cards, left = SIDE, top = HEADING, right = 0)
        }
        var y = 0

        fun show(items: List<T>, height: Int): Boolean {
            cards.show(items)
            view.visibility = if (items.isEmpty()) GONE else VISIBLE
            this.height = height
            return items.isNotEmpty()
        }

        var height = 0

        fun light(on: Boolean) {
            cards.light(on)
            heading.setTextColor(if (on) android.graphics.Color.WHITE else Ink.white(0.50))
            heading.animate().translationY(if (on) -uf(RISE) else 0f).setInterpolator(Spring.POP)
                .setDuration(Spring.POP_MS).start()
        }
    }

    init {
        setBackgroundColor(Ink.PAGE)
        column.addView(top, FrameLayout.LayoutParams(FILL, u(CANVAS_HEIGHT)))
        top.addView(scene, FrameLayout.LayoutParams(FILL, FILL))
        top.place(lead, left = SIDE, bottom = 404, width = 640)
        val acts = android.widget.LinearLayout(context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            clipChildren = false
            buttons.forEachIndexed { index, view -> addView(view, spaced(if (index == 0) 0 else 22)) }
            addView(next, spaced(24))
        }
        top.place(acts, left = SIDE, bottom = 306)
        top.place(dots, top = 852, height = 28)
        (dots.layoutParams as FrameLayout.LayoutParams).gravity =
            android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
        listOf(watching, recent, shows, films).forEach {
            column.addView(it.view, FrameLayout.LayoutParams(FILL, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        addView(column, LayoutParams(FILL, u(PAGE_HEIGHT)))
        addView(nothing, LayoutParams(FILL, FILL))
        place(where, left = 37, top = 46)
    }

    private fun spaced(before: Int) = android.widget.LinearLayout.LayoutParams(
        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { marginStart = u(before) }

    fun refresh() {
        val shelf = browser.shelf
        val going = continueWatching(shelf.titles, browser.history)
        val newest = shelf.titles.sortedByDescending { it.addedMs }
        val before = heroes.getOrNull(hero)?.title?.id
        heroes = (going + newest.filter { new -> going.none { it.title.id == new.id } }
            .map { playFirst(it, browser.history) }).take(HEROES)
        hero = heroes.indexOfFirst { it.title.id == before && row > 0 }.coerceAtLeast(0)
        if (lit) light(false)
        // Before the shelves, so its picture is the first to be made.
        if (heroes.isNotEmpty()) showHero(turned = false)
        // With only a handful of titles, the shelf of new ones has shown them all.
        val (series, movies) = shelf.titles.takeIf { it.size > POSTER.visible }.orEmpty().partition { it.isShow }
        rows = listOfNotNull(
            watching.takeIf { it.show(going.take(ROW_LENGTH), WIDE.height) },
            recent.takeIf { it.show(newest.take(ROW_LENGTH), POSTER.height) },
            shows.takeIf { it.show(series.take(ROW_LENGTH), POSTER.height) },
            films.takeIf { it.show(movies.take(ROW_LENGTH), POSTER.height) },
        )
        var y = SHELVES_TOP
        rows.forEach { shown ->
            shown.y = y
            shown.view.translationY = uf(y)
            y += HEADING + shown.height + SHELF_GAP
        }
        row = row.coerceAtMost(rows.size)
        val empty = heroes.isEmpty()
        nothing.show(empty)
        column.visibility = if (empty) INVISIBLE else VISIBLE
        settle()
        if (lit) light(true)
    }

    private fun showHero(turned: Boolean) {
        val shown = heroes[hero]
        dots.show(heroes.size, hero)
        next.visibility = if (heroes.size > 1) VISIBLE else GONE
        play.title(if (shown.progress != null) "Resume" else "Play")
        lead.show(shown.title, standing(shown))
        if (turned) lead.slideIn()
        Artwork.show(scene, shown.title, { Pictures.hero(shown.title, it) }, large = true, put = scene::show)
    }

    private fun bindWide(card: Card, item: NextUp) {
        card as WideCard
        card.title(item.title.name)
        card.line(footOf(item), item.progress?.fraction ?: 0f)
        card.logo(null)
        Artwork.show(card.art, item.title, { Pictures.card(item, it) }) { card.art.bitmap = it }
        Artwork.show(card, item.title, { Pictures.logo(it) }, put = card::logo)
    }

    private fun bindPoster(card: Card, item: Title) = (card as PosterCard).show(item)

    override fun focus(on: Boolean) {
        lit = on
        light(on)
    }

    private fun light(on: Boolean) {
        if (heroes.isEmpty()) return nothing.light(on)
        if (row == 0) buttons[button].light(on) else rows[row - 1].light(on)
    }

    override val canHold: Boolean get() = row > 0

    override fun key(key: Key, repeats: Int) {
        if (heroes.isEmpty()) {
            return if (key == Key.LEFT || key == Key.BACK) browser.openSidebar() else nothing.press(key)
        }
        when (key) {
            Key.UP -> if (row > 0) moveTo(row - 1)
            Key.DOWN -> if (row < rows.size) moveTo(row + 1)
            Key.LEFT, Key.RIGHT -> sideways(key, repeats)
            Key.OK -> press()
            Key.PLAY -> playSelected()
            Key.HOLD -> holdCard()
            Key.BACK -> if (row > 0) moveTo(0) else browser.openSidebar()
            else -> Unit
        }
    }

    private fun sideways(key: Key, repeats: Int) {
        val step = if (key == Key.LEFT) -1 else 1
        if (row > 0) {
            // Holding Left stops at the first card instead of falling into the sidebar.
            if (!rows[row - 1].cards.move(key) && step < 0 && repeats == 0) browser.openSidebar()
            return
        }
        when {
            button + step in buttons.indices -> pick(button + step)
            step > 0 && heroes.size > 1 && repeats == 0 -> {
                hero = (hero + 1) % heroes.size
                showHero(turned = true)
                pick(0)
            }
            step < 0 && repeats == 0 -> browser.openSidebar()
        }
    }

    private fun pick(index: Int) {
        buttons[button].light(false)
        button = index
        buttons[button].light(true)
    }

    private fun moveTo(target: Int) {
        light(false)
        row = target
        if (row == 0) button = 0
        light(true)
        settle()
    }

    /** Brings the current shelf under the top edge. */
    private fun settle() {
        val y = if (row == 0) 0 else rows[row - 1].y - SHELF_AT
        column.animate().translationY(-uf(y)).setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS).start()
        top.animate().alpha(if (row == 0) 1f else BEHIND).setDuration(Spring.FADE_MS).start()
        dots.animate().alpha(if (row == 0) 1f else 0f).setDuration(Spring.FADE_MS).start()
        where.gone(row > 0)
    }

    private fun press() {
        if (row > 0) {
            rows[row - 1].cards.currentCard?.press()
            when (val item = rows[row - 1].cards.current) {
                is NextUp -> browser.play(item.video)
                is Title -> browser.open(item)
            }
            return
        }
        buttons[button].press()
        val shown = heroes[hero]
        when (buttons[button]) {
            play -> browser.play(shown.video)
            seen -> browser.mark(listOf(shown.video), seen = true)
            else -> browser.open(shown.title)
        }
    }

    private fun playSelected() {
        val item = if (row == 0) heroes[hero] else rows[row - 1].cards.current
        when (item) {
            is NextUp -> browser.play(item.video)
            is Title -> browser.play(playFirst(item, browser.history).video)
        }
    }

    private fun holdCard() {
        val cards = rows.getOrNull(row - 1)?.cards ?: return
        val card = cards.currentCard ?: return
        when (val item = cards.current) {
            is NextUp -> browser.menuFor(card, item.video, item.title, wholeTitle = false)
            is Title -> browser.menuFor(card, playFirst(item, browser.history).video, item, wholeTitle = true)
        }
    }

    private companion object {
        val WIDE = Shape(width = 320, height = 180, gapX = 40, visible = 5)
        val POSTER = Shape(width = 260, height = 390, gapX = 40, visible = 6)
        const val SIDE = 80
        const val HEADING = 52
        const val RISE = 12
        const val SHELVES_TOP = 880
        const val SHELF_GAP = 74
        const val SHELF_AT = 118
        const val PAGE_HEIGHT = 3200
        const val BEHIND = 0.42f
        const val HEROES = 5
        const val ROW_LENGTH = 20
    }
}

/** A title's poster, or a frame with its name when there is none. */
internal fun PosterCard.show(item: Title) {
    title(item.name)
    poster(isPoster = false)
    Artwork.show(art, item, { Pictures.poster(item, it) }) { bitmap ->
        art.bitmap = bitmap
        // A real poster stands upright, a frame lies on its side.
        poster(isPoster = bitmap != null && bitmap.height > bitmap.width)
    }
}
