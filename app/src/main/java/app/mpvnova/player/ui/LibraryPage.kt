package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.Drive
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video
import app.mpvnova.player.library.playFirst
import java.util.Locale

/** Everything on the drives: by kind, and by folder. */
@SuppressLint("ViewConstructor")
internal class LibraryPage(private val browser: Browser) : Page(browser.stage) {
    /** One line of the list and what it shows. Folders show their files, the rest shows posters. */
    private class Place(val icon: Icon, val name: String, val titles: List<Title>?, val files: List<Video>?)

    private val backdrop = Backdrop()
    private val list = Column(context)
    private val posters = CardField(context, POSTERS, { PosterCard(context, 201, 302, 17) }) { card, title: Title ->
        (card as PosterCard).show(title)
    }
    private val files = CardField(context, FILES, { WideCard(context, 440, 247) }, ::bindFile)
    private var places = emptyList<Place>()
    private var lines = emptyList<ListItem>()
    private var selected = 0
    private var inGrid = false
    private var lit = false

    init {
        setBackgroundColor(Ink.PANE)
        // The grid scrolls behind the edges of the screen, the list on its own.
        place(posters, left = 439, top = TOP, right = 0, bottom = 0)
        place(files, left = 439, top = TOP, right = 0, bottom = 0)
        place(list, left = 45, top = TOP, width = 322)
        place(Whereabouts(context, backdrop, Icon.LIBRARY, "Library"), left = 37, top = 46)
    }

    fun refresh() {
        val name = places.getOrNull(selected)?.name
        light(false)
        places = placesOf(browser.shelf.drives)
        list.removeAllViews()
        lines = places.mapIndexed { index, place ->
            val drive = driveAbove(index)
            if (drive != null) list.addView(
                context.label(21, Weight.SEMIBOLD, Ink.white(0.42)).apply {
                    text = drive
                    setPadding(u(16), u(26), 0, u(10))
                },
            )
            ListItem(context, place.icon, place.name, ListItem.Style.LIBRARY).also {
                list.addView(it, across(bottom = 3).apply { height = u(ListItem.Style.LIBRARY.height) })
            }
        }
        selected = places.indexOfFirst { it.name == name }.coerceAtLeast(0)
        val keep = grid?.selected ?: 0
        fill(keep)
        if (count == 0) inGrid = false
        if (lit) light(true)
    }

    private fun placesOf(drives: List<Drive>): List<Place> {
        val titles = browser.shelf.titles
        val kinds = listOf(
            Place(Icon.CLOCK, "Recently Added", titles.sortedByDescending { it.addedMs }.take(RECENT), null),
            Place(Icon.TV, "TV Shows", titles.filter { it.isShow }, null),
            Place(Icon.FILM, "Movies", titles.filter { !it.isShow }, null),
        )
        return kinds.filter { !it.titles.isNullOrEmpty() } + drives.flatMap(::foldersOf)
    }

    private fun foldersOf(drive: Drive): List<Place> {
        var root = drive.path + "/"
        val videos = browser.shelf.videos.filter { it.path.startsWith(root) }
        fun folders() = videos.groupBy { it.path.removePrefix(root).substringBefore('/', missingDelimiterValue = "") }
        // A folder that holds everything says nothing, so its own folders are shown instead.
        while (folders().size == 1 && folders().keys.first().isNotEmpty()) root += folders().keys.first() + "/"
        return folders().toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (folder, inside) ->
            val name = folder.ifEmpty { root.trimEnd('/').substringAfterLast('/') }
            Place(Icon.FOLDER, name, null, inside.sortedWith(BY_NAME))
        }
    }

    /** The drive's name above its first folder. */
    private fun driveAbove(index: Int): String? {
        val first = places[index].files?.firstOrNull() ?: return null
        fun driveOf(video: Video) = browser.shelf.drives.firstOrNull { video.path.startsWith(it.path + "/") }
        val before = places.getOrNull(index - 1)?.files?.firstOrNull()?.let(::driveOf)
        return driveOf(first)?.takeIf { it != before }?.name
    }

    private val grid: CardField<*>? get() = places.getOrNull(selected)?.let { if (it.files == null) posters else files }
    private val count: Int get() = grid?.items?.size ?: 0

    private fun fill(select: Int = 0) {
        val place = places.getOrNull(selected)
        lines.forEachIndexed { index, line -> line.current = index == selected }
        posters.show(place?.titles.orEmpty(), select)
        files.show(place?.files.orEmpty(), select)
        posters.visibility = if (place?.titles != null) View.VISIBLE else View.INVISIBLE
        files.visibility = if (place?.files != null) View.VISIBLE else View.INVISIBLE
    }

    private fun bindFile(card: Card, video: Video) {
        val progress = browser.history(video.path)
        val underway = progress?.takeIf { it.isUnderway }
        // The title of an episode whose name, which is often in the file's, has to stay a surprise.
        val secret = browser.shelf.titleOf(video.path)?.takeUnless { browser.mayReveal(video, it) }
        card as WideCard
        card.caption(secret?.let { "${it.name} · ${video.number()}" } ?: video.file.nameWithoutExtension)
        card.line(underway?.left() ?: "Play", underway?.fraction ?: 0f)
        Artwork.show(card.art, secret, { details ->
            if (secret == null) Pictures.file(video, progress)
            else Pictures.episode(secret, video, details, revealed = false)
        }) { card.art.bitmap = it }
    }

    override fun focus(on: Boolean) {
        lit = on
        light(on)
    }

    private fun light(on: Boolean) {
        if (inGrid) grid?.light(on) else lines.getOrNull(selected)?.light(on)
    }

    override val canHold: Boolean get() = inGrid

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.BACK -> if (inGrid) enterGrid(false) else browser.openSidebar()
            Key.HOLD -> hold()
            else -> if (inGrid) keyInGrid(key, repeats) else keyInList(key, repeats)
        }
    }

    private fun keyInList(key: Key, repeats: Int) {
        when (key) {
            Key.UP -> choose(selected - 1)
            Key.DOWN -> choose(selected + 1)
            Key.RIGHT, Key.OK, Key.PLAY -> if (count > 0) enterGrid(true)
            Key.LEFT -> if (repeats == 0) browser.openSidebar()
            else -> Unit
        }
    }

    private fun keyInGrid(key: Key, repeats: Int) {
        val cards = grid ?: return
        when (key) {
            Key.OK -> open(cards)
            Key.PLAY -> (cards.current as? Title)?.let { browser.play(playFirst(it, browser.history).video) }
                ?: open(cards)
            else -> if (!cards.move(key) && key == Key.LEFT && repeats == 0) enterGrid(false)
        }
    }

    private fun open(cards: CardField<*>) {
        cards.currentCard?.press()
        when (val item = cards.current) {
            is Title -> browser.open(item)
            is Video -> browser.play(item)
        }
    }

    private fun hold() {
        val card = grid?.currentCard ?: return
        when (val item = grid?.current) {
            is Title -> browser.menuFor(card, playFirst(item, browser.history).video, item, wholeTitle = true)
            is Video -> browser.menuFor(card, item, browser.shelf.titleOf(item.path), wholeTitle = false)
        }
    }

    private fun choose(index: Int) {
        if (index !in lines.indices) return
        light(false)
        selected = index
        fill()
        light(true)
        // A long list moves so the line stays on the screen.
        val line = lines[selected]
        val room = u(CANVAS_HEIGHT - TOP - LIST_END)
        val target = -(line.top + line.height - room).coerceAtLeast(0).toFloat()
        list.animate().translationY(target).setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS).start()
    }

    private fun enterGrid(enter: Boolean) {
        light(false)
        inGrid = enter
        light(true)
    }

    private companion object {
        val POSTERS = Shape(width = 201, height = 302, gapX = 39, gapY = 52, columns = 6, visible = 2)
        val FILES = Shape(width = 440, height = 247, gapX = 40, gapY = 93, columns = 3, visible = 2)
        const val TOP = 160
        const val LIST_END = 60
        const val RECENT = 60

        /** "Episode 2" before "Episode 10". */
        val BY_NAME: Comparator<Video> = compareBy { video ->
            Regex("""\d+""").replace(video.path.lowercase(Locale.ROOT)) { it.value.padStart(NUMBER_WIDTH, '0') }
        }
        const val NUMBER_WIDTH = 6
    }
}
