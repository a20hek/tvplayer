package app.mpvnova.player.ui

import android.graphics.Color
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mpvnova.player.library.Drive
import java.util.Date

/** The sheet of glass on the left with the three places there are. */
internal class Sidebar(
    private val stage: Stage,
    private val pages: List<Page>,
    private val go: (Page) -> Unit,
    private val leave: () -> Unit,
) : Layer {
    private val context = stage.context
    private val sheet = FrameLayout(context)
    private val dim = View(context).apply { setBackgroundColor(Color.BLACK) }
    private val drive = context.label(24, color = Ink.white(0.72))
    private val time = context.label(24, color = Ink.white(0.52)).steadyDigits()
    private val lines = PLACES.map { (icon, name) -> ListItem(context, icon, name) }
    private var selected = 0

    init {
        dim.alpha = 0f
        stage.addView(dim, FrameLayout.LayoutParams(FILL, FILL))
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageDrawable(IconDrawable(Icon.DRIVE, u(30), Ink.white(0.72))) })
            addView(drive, across(start = 14).apply { width = 0; weight = 1f })
            addView(time)
        }
        sheet.place(header, left = 28, right = 28, top = 26, height = 40)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            lines.forEach { addView(it, LinearLayout.LayoutParams(FILL, u(74)).apply { bottomMargin = u(6) }) }
        }
        sheet.clipChildren = false
        sheet.place(list, left = 14, right = 14, top = 118)
        sheet.background = Glass(sheet, stage.backdrop, GlassKind.THICK, stage.uf(44))
        sheet.elevation = stage.uf(50)
        sheet.visibility = View.INVISIBLE
        sheet.alpha = 0f
        stage.place(sheet, left = 37, top = 37, width = 352, height = 1006)
    }

    fun drive(shown: Drive?) { drive.text = shown?.name ?: "No Drive" }

    fun open(page: Page) {
        stage.photograph()
        selected = pages.indexOf(page).coerceAtLeast(0)
        lines.forEachIndexed { index, line -> line.current = index == selected }
        time.text = DateFormat.getTimeFormat(context).format(Date())
        listOf(dim, sheet).forEach(View::bringToFront)
        dim.animate().alpha(DIM).setDuration(DIM_MS).start()
        sheet.visibility = View.VISIBLE
        sheet.translationX = -stage.uf(AWAY)
        sheet.animate().alpha(1f).translationX(0f).setInterpolator(Spring.POP).setDuration(Spring.POP_MS)
            .withEndAction(null).start()
        stage.open(this)
    }

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.UP -> select(selected - 1)
            Key.DOWN -> select(selected + 1)
            Key.OK, Key.PLAY -> {
                lines[selected].press()
                close()
                go(pages[selected])
            }
            Key.RIGHT -> close()
            // Back is how one leaves, so a second one closes the app.
            Key.BACK -> leave()
            else -> Unit
        }
    }

    override fun focus(on: Boolean) = lines[selected].light(on)

    private fun select(index: Int) {
        if (index !in lines.indices) return
        lines[selected].light(false)
        selected = index
        lines[selected].light(true)
    }

    private fun close() {
        stage.close(this)
        dim.animate().alpha(0f).setDuration(DIM_MS).start()
        sheet.animate().alpha(0f).translationX(-stage.uf(AWAY))
            .setInterpolator(Spring.GLIDE).setDuration(Spring.FADE_MS)
            .withEndAction { sheet.visibility = View.INVISIBLE }.start()
        // Frees the glass once nobody sees it.
        stage.postDelayed({ if (sheet.visibility != View.VISIBLE) stage.backdrop.show(null) }, FREE_MS)
    }

    private companion object {
        val PLACES = listOf(Icon.HOME to "Home", Icon.LIBRARY to "Library", Icon.GEAR to "Settings")
        const val AWAY = 90
        const val DIM = 0.28f
        const val DIM_MS = 300L
        const val FREE_MS = 600L
    }
}
