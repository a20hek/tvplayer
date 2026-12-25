package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** One line of Settings. */
internal class Setting(
    val icon: Icon,
    val title: String,
    /** Said on the left while the line is highlighted. */
    val about: String,
    val value: () -> String,
    val press: () -> Unit,
)

/** Apple's settings: what the highlighted line does on the left, the lines on the right. */
@SuppressLint("ViewConstructor")
internal class SettingsPage(private val browser: Browser) : Page(browser.stage) {
    private val groups = SettingsList(browser, ::update).groups
    private val settings = groups.flatMap { it.second }
    private val rows = settings.map { RowItem(context, it.title) }
    private val column = Column(context)
    private val picture = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.rgb(141, 141, 146), Color.rgb(88, 88, 93)),
        ).apply { cornerRadius = uf(92) }
    }
    private val about = context.label(27, color = Ink.white(0.58), leading = 1.5, lines = 4)
    private var selected = 0

    init {
        setBackgroundColor(Ink.PANE)
        about.gravity = Gravity.CENTER
        place(picture, left = 324, top = 266, width = 400, height = 400)
        place(about, left = 124, top = 720, width = 800)
        var row = 0
        groups.forEachIndexed { index, (name, lines) ->
            val heading = context.label(23, Weight.BOLD, Ink.white(0.42), tracking = 0.02).apply {
                text = name.uppercase()
                setPadding(u(30), if (index == 0) 0 else u(30), 0, u(6))
            }
            column.addView(heading)
            repeat(lines.size) { column.addView(rows[row++], across(top = 10)) }
        }
        place(column, left = 1060, top = TOP, width = 780)
        val band = View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ink.PANE, Ink.PANE, Ink.PANE and 0xFFFFFF),
            )
        }
        place(band, left = 1000, top = 0, right = 0, height = TOP)
        val title = context.label(58, Weight.BOLD, Ink.white(0.42), tracking = -0.03).apply { text = "Settings" }
        place(title, top = 62)
        (title.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    }

    override fun enter() {
        super.enter()
        update()
    }

    private fun update() {
        settings.forEachIndexed { index, setting -> rows[index].value(setting.value()) }
        explain()
    }

    private fun explain() {
        val setting = settings[selected]
        picture.setImageDrawable(IconDrawable(setting.icon, u(170)).apply { tint(Color.rgb(38, 38, 40)) })
        about.text = setting.about
    }

    override fun focus(on: Boolean) = rows[selected].light(on)

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.UP -> select(selected - 1)
            Key.DOWN -> select(selected + 1)
            Key.LEFT -> if (repeats == 0) browser.openSidebar()
            Key.BACK -> browser.openSidebar()
            Key.OK, Key.PLAY -> {
                rows[selected].press()
                settings[selected].press()
                update()
            }
            else -> Unit
        }
    }

    private fun select(index: Int) {
        if (index !in rows.indices) return
        rows[selected].light(false)
        selected = index
        rows[selected].light(true)
        explain()
        // Keeps the line, and the heading or line before it, between the title and the lower edge.
        val row = rows[selected]
        val room = u(CANVAS_HEIGHT - TOP - 90)
        val target = (row.bottom - room).coerceAtLeast(0)
        column.animate().translationY(-target.toFloat())
            .setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS).start()
    }

    private companion object { const val TOP = 190 }
}
