package app.mpvnova.player.ui

import android.content.Context
import app.mpvnova.player.Preferences
import app.mpvnova.player.Progress
import app.mpvnova.player.StoragePermission
import app.mpvnova.player.WatchHistory
import app.mpvnova.player.library.Library
import app.mpvnova.player.library.Shelf
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video
import app.mpvnova.player.library.mayReveal

internal const val PREF_HIDE_SPOILERS = "hide_spoilers"

/** The pages outside the player, and the way from one to the next. */
internal class Browser(
    val stage: Stage,
    val access: StoragePermission,
    private val start: (video: Video, fromStart: Boolean) -> Unit,
    private val leave: () -> Unit,
) {
    private val context: Context = stage.context
    private val home = HomePage(this)
    private val library = LibraryPage(this)
    private val settings = SettingsPage(this)
    private val title = TitlePage(this)
    private val sidebar = Sidebar(stage, listOf(home, library, settings), ::go, leave)
    private var page: Page = home
    private var behindTitle: Page = home

    val shelf: Shelf get() = Library.shelf
    val history: (String) -> Progress? = WatchHistory::get

    init {
        stage.open(home)
        home.enter()
        refresh()
    }

    /** Shows what is on the drives and in the history now. */
    fun refresh() {
        home.refresh()
        library.refresh()
        title.refresh()
        sidebar.drive(shelf.drives.firstOrNull { it.removable } ?: shelf.drives.firstOrNull())
    }

    fun back() = stage.send(Key.BACK)

    fun go(to: Page) {
        if (to === page) return
        page.exit()
        stage.close(page)
        page = to
        to.enter()
        stage.open(to)
    }

    fun openSidebar() = sidebar.open(page)

    fun open(shown: Title) {
        if (page !== title) behindTitle = page
        title.show(shown)
        go(title)
    }

    fun closeTitle() = go(behindTitle)

    fun play(video: Video, fromStart: Boolean = false) = start(video, fromStart)

    /** Reads [title]'s videos as seen or not seen, and says so. */
    fun mark(videos: List<Video>, seen: Boolean) {
        WatchHistory.mark(context, videos.map { it.path }, seen)
        stage.toast(Icon.CHECK, if (seen) "Marked as Watched" else "Marked as Unwatched")
        refresh()
    }

    fun mayReveal(video: Video, of: Title): Boolean =
        mayReveal(video, of, Preferences.of(context).getBoolean(PREF_HIDE_SPOILERS, true), history)

    /** What holding OK on a card offers. */
    fun menuFor(card: Card, video: Video, of: Title?, wholeTitle: Boolean) {
        val marked = if (wholeTitle && of != null) of.videos else listOf(video)
        val seen = marked.all { history(it.path)?.isFinished == true }
        Menu(
            stage,
            listOfNotNull(
                Entry("Play From Beginning", Icon.AGAIN) { play(video, fromStart = true) },
                Entry(if (seen) "Mark as Unwatched" else "Mark as Watched", Icon.CHECK) { mark(marked, !seen) },
                of?.takeIf { page !== title }?.let { Entry("More Info", Icon.INFO) { open(it) } },
            ),
            beside(card),
        )
    }

    /** Next to a card's top right corner, but always inside the screen. */
    private fun beside(card: Card): Corner {
        val place = IntArray(2).also(card::getLocationInWindow)
        val unit = stage.width / CANVAS_WIDTH
        val left = ((place[0] + card.width) / unit).toInt() - MENU_OVERLAP
        return Corner(
            left = left.coerceIn(MENU_MARGIN, MENU_MAX_LEFT),
            top = ((place[1] / unit).toInt() + MENU_DROP).coerceIn(MENU_MIN_TOP, MENU_MAX_TOP),
        )
    }

    private companion object {
        const val MENU_OVERLAP = 60
        const val MENU_DROP = 40
        const val MENU_MARGIN = 80
        const val MENU_MAX_LEFT = 1370
        const val MENU_MIN_TOP = 120
        const val MENU_MAX_TOP = 690
    }
}
