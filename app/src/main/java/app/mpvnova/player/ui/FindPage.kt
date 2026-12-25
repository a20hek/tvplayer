package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mpvnova.player.COMMON_SUBTITLE_LANGUAGES
import app.mpvnova.player.MultiProviderSubtitleService
import app.mpvnova.player.OpenSubtitlesQuery
import app.mpvnova.player.OpenSubtitlesResult
import app.mpvnova.player.OpenSubtitlesSettings
import app.mpvnova.player.SubtitleCache
import app.mpvnova.player.SubtitleProviderSettings
import app.mpvnova.player.openSubtitlesMovieHash
import app.mpvnova.player.playback.Player
import app.mpvnova.player.playback.likeness
import app.mpvnova.player.playback.wordsOf
import app.mpvnova.player.subtitleFailureText
import java.io.IOException
import java.util.concurrent.Executors

/** Looks for subtitles on the internet for what is playing. Opening it is the only thing that starts a search. */
@SuppressLint("ViewConstructor")
internal class FindPage(
    stage: Stage,
    private val player: Player,
    still: (width: Int, height: Int, got: (Bitmap) -> Unit) -> Unit,
) : Page(stage) {
    private class Row(val view: RowItem, val act: () -> Unit)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "find").apply { isDaemon = true } }
    private val service = MultiProviderSubtitleService(context)
    private val haze = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val shot = ArtView(context, uf(32))
    private val column = Column(context)
    private val language = RowItem(context, "Language")
    private val status = context.label(27, color = Ink.white(0.60), leading = 1.4, lines = 4)
    private val rows = mutableListOf<Row>()
    private val resumes = !player.paused
    private val query: OpenSubtitlesQuery
    private var name: String
    private var selected = 0
    private var lit = false
    private var busy = false

    /** Answers to an older question are thrown away. */
    private var ticket = 0

    init {
        player.setPaused(true)
        val video = player.video
        val title = player.title
        name = if (title.isShow) title.name else title.year?.let { "${title.name} ($it)" } ?: title.name
        query = OpenSubtitlesQuery(name, season = video.episode?.let { video.season ?: 1 }, episode = video.episode)
        setBackgroundColor(Color.BLACK)
        addView(haze, LayoutParams(FILL, FILL))
        addView(View(context).apply { setBackgroundColor(Ink.black(0.62)) }, LayoutParams(FILL, FILL))
        place(context.label(58, Weight.BOLD, tracking = -0.034).apply { text = "Find Subtitles" }, top = 62)
            .let { (it.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
        shot.elevation = uf(40)
        shot.outlineProvider = RoundOutline(uf(32))
        place(shot, left = 124, top = 236, width = 800, height = 450)
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val what = listOfNotNull(title.name, video.number()).joinToString(" · ")
            addCentred(context.label(34, Weight.BOLD, tracking = -0.025), what)
            addCentred(context.label(24, color = Ink.white(0.58), lines = 2), video.file.name)
        }
        place(words, left = 124, top = 732, width = 800)
        place(column, left = 1060, top = 190, width = 780)
        still(SHOT_WIDTH, SHOT_HEIGHT) { picture ->
            shot.bitmap = picture
            haze.setImageBitmap(Bitmap.createScaledBitmap(picture, 160, 90, true).blurred(8, 1.3f))
        }
        enter()
        stage.open(this)
        search()
    }

    private fun LinearLayout.addCentred(label: android.widget.TextView, words: String) {
        label.gravity = Gravity.CENTER
        label.text = words
        addView(label, across(bottom = 8))
    }

    /* ---------- the list ---------- */

    private fun fill(message: String, found: List<OpenSubtitlesResult> = emptyList(), more: Row? = null) {
        light(false)
        column.removeAllViews()
        rows.clear()
        selected = 0
        language.value(nameOf(OpenSubtitlesSettings.language(context)))
        language.mark(Icon.RIGHT)
        add(Row(language, ::chooseLanguage))
        if (message.isNotEmpty()) {
            status.text = message
            column.addView(status, across(top = 30, bottom = 20, start = 30, end = 30))
        }
        found.forEachIndexed { index, result ->
            if (index == 0) heading("BEST MATCH") else if (index == 1) heading("ALSO FOUND")
            val view = RowItem(context, result.release.ifBlank { result.fileName }, detailOf(result))
            add(Row(view) { download(result, view) })
        }
        more?.let(::add)
        if (found.isNotEmpty()) selected = 1
        light(lit)
        scroll(animated = false)
    }

    private fun add(row: Row) {
        rows += row
        column.addView(row.view, across(bottom = 10))
    }

    private fun heading(text: String) {
        val label = context.label(23, Weight.BOLD, Ink.white(0.42), tracking = 0.02).apply { this.text = text }
        column.addView(label, across(top = 24, bottom = 12, start = 30))
    }

    private fun detailOf(result: OpenSubtitlesResult) = listOfNotNull(
        "Matches This File".takeIf { result.hashMatched }, "Hearing Impaired".takeIf { result.hearingImpaired },
        result.provider.displayName,
    ).joinToString(" · ")

    private fun nameOf(code: String) = COMMON_SUBTITLE_LANGUAGES.firstOrNull { it.code == code }?.name ?: code

    private fun chooseLanguage() {
        val now = OpenSubtitlesSettings.language(context)
        val entries = COMMON_SUBTITLE_LANGUAGES.map { choice ->
            Entry(choice.name, chosen = choice.code == now) {
                OpenSubtitlesSettings.setLanguage(context, choice.code)
                search()
            }
        }
        Menu(stage, entries, Corner(right = 80, top = 290))
    }

    /* ---------- the internet ---------- */

    private fun search() {
        val asked = ++ticket
        service.cancel()
        if (!SubtitleProviderSettings.isAnyProviderAvailable(context)) {
            return fill("Subtitle services need a free key of your own. Add one in Settings, under Find Online.")
        }
        fill("Looking for “$name”…")
        val code = OpenSubtitlesSettings.language(context)
        worker.execute {
            var problem: String? = null
            val found = try {
                val hash = openSubtitlesMovieHash(player.video.file) { asked != ticket }
                val question = query.copy(title = name, language = code, movieHash = hash)
                service.search(SubtitleProviderSettings.PROVIDER_ALL, question, 1).results
            } catch (error: IOException) {
                problem = subtitleFailureText(error)
                emptyList()
            }
            main.post { if (asked == ticket) show(found, problem) }
        }
    }

    private fun show(found: List<OpenSubtitlesResult>, problem: String?) {
        val file = wordsOf(player.video.file.nameWithoutExtension)
        // The release that is named most like the file is the most likely to be in time with it.
        val best = found.sortedWith(
            compareByDescending<OpenSubtitlesResult> { it.hashMatched }
                .thenByDescending { likeness(file, it.release.ifBlank { it.fileName }) }
                .thenByDescending { it.downloadCount },
        ).take(MOST_ROWS)
        val again = RowItem(context, "Search by Another Name").apply { mark(Icon.SEARCH) }
        fill(problem ?: if (best.isEmpty()) "Nothing was found for “$name”." else "", best, Row(again, ::askName))
    }

    private fun askName() {
        val question = Question("Search By Name", "Type the name as the subtitle services would know it.", Icon.SEARCH)
        TextEntry(stage, question) { text, answer ->
            answer(null)
            name = text
            search()
        }
    }

    private fun download(result: OpenSubtitlesResult, row: RowItem) {
        if (busy) return
        busy = true
        row.busy()
        val asked = ticket
        worker.execute {
            var problem = ""
            val file = try {
                service.download(result, context.cacheDir, query.copy(title = name)).file
            } catch (error: IOException) {
                problem = subtitleFailureText(error)
                null
            }
            main.post {
                when {
                    asked != ticket -> file?.let(SubtitleCache::discard)
                    file == null -> refuse(row, problem)
                    else -> player.addSubtitle(file, result.language) { worked ->
                        if (worked) finish(row) else refuse(row, "The player can’t read this file.")
                    }
                }
            }
        }
    }

    private fun refuse(row: RowItem, problem: String) {
        busy = false
        row.mark(null)
        stage.toast(Icon.INFO, problem)
    }

    private fun finish(row: RowItem) {
        row.mark(Icon.CHECK)
        main.postDelayed({
            if (parent != null) close()
            stage.toast(Icon.SUBTITLES, "Subtitles Added")
        }, SEEN_MS)
    }

    /* ---------- the remote ---------- */

    override fun focus(on: Boolean) {
        lit = on
        light(on)
    }

    private fun light(on: Boolean) { rows.getOrNull(selected)?.view?.light(on) }

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.UP, Key.DOWN -> {
                light(false)
                selected = (selected + if (key == Key.UP) -1 else 1).coerceIn(rows.indices)
                light(true)
                scroll(animated = true)
            }
            Key.OK, Key.PLAY -> if (!busy) rows[selected].let {
                it.view.press()
                it.act()
            }
            Key.BACK -> close()
            else -> Unit
        }
    }

    /** Keeps the highlighted row in the middle of the screen, once there are more than fit. */
    private fun scroll(animated: Boolean) = column.post {
        val row = rows.getOrNull(selected)?.view ?: return@post
        val room = maxOf(0, column.height - u(ROOM))
        val target = (row.top + row.height / 2 - u(ROOM) / 2).coerceIn(0, room)
        column.animate().translationY(-target.toFloat()).setInterpolator(Spring.GLIDE)
            .setDuration(if (animated) Spring.GLIDE_MS else 0).start()
    }

    private fun close() {
        ticket++
        service.cancel()
        worker.shutdown()
        exit()
        stage.close(this)
        postDelayed({ stage.removeView(this) }, GONE_MS)
        if (resumes) player.setPaused(false)
    }

    private companion object {
        const val SHOT_WIDTH = 800
        const val SHOT_HEIGHT = 450
        const val ROOM = 830
        const val MOST_ROWS = 20
        const val SEEN_MS = 480L
        const val GONE_MS = 500L
    }
}
