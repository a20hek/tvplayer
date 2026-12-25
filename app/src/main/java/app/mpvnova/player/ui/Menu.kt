package app.mpvnova.player.ui

import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** One line of a [Menu]. Without [act] and [adjust] it is a heading, and without a title a dividing line. */
internal class Entry(
    val title: String,
    val icon: Icon? = null,
    val chosen: Boolean = false,
    val more: Boolean = false,
    /** What Left and Right change, and by which step: -1 or 1. */
    val adjust: ((Int) -> Unit)? = null,
    val value: (() -> String)? = null,
    val act: (() -> Unit)? = null,
) {
    val selectable: Boolean get() = act != null || adjust != null
}

/** Where a menu hangs, in canvas points. [Corner.right] and [Corner.bottom] count from the right and the bottom. */
internal class Corner(val left: Int? = null, val top: Int? = null, val right: Int? = null, val bottom: Int? = null)

/** A sheet of glass with choices. */
internal class Menu(
    private val stage: Stage,
    private val entries: List<Entry>,
    private val corner: Corner,
    private val closed: () -> Unit = {},
) : Layer {
    private val column = Column(stage.context)
    private val sheet = FrameLayout(stage.context)
    private val lines = entries.map(::lineFor)
    private var selected = entries.indexOfFirst { it.chosen }.takeIf { it >= 0 }
        ?: entries.indexOfFirst { it.selectable }

    /** How far a menu that is too long can scroll. */
    private val reach = (entries.sumOf(::heightOf) + 2 * PADDING - MAX_HEIGHT).coerceAtLeast(0)

    init {
        stage.photograph()
        lines.forEach(column::addView)
        val clip = FrameLayout(stage.context).apply {
            clipToPadding = false
            addView(column, FrameLayout.LayoutParams(FILL, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        column.setPadding(stage.u(PADDING), stage.u(PADDING), stage.u(PADDING), stage.u(PADDING))
        sheet.addView(clip, FrameLayout.LayoutParams(FILL, FrameLayout.LayoutParams.WRAP_CONTENT))
        sheet.background = Glass(sheet, stage.backdrop, GlassKind.THICK, stage.uf(ROUND))
        sheet.clipToOutline = true
        sheet.elevation = stage.uf(LIFT)
        stage.place(
            sheet, corner.left, corner.top, corner.right, corner.bottom,
            width = WIDTH, height = entries.sumOf(::heightOf) + 2 * PADDING - reach,
        )
        appear()
        stage.open(this)
        scroll(animated = false)
    }

    override fun key(key: Key, repeats: Int) {
        val entry = entries[selected]
        when (key) {
            Key.UP -> step(-1)
            Key.DOWN -> step(1)
            Key.LEFT, Key.RIGHT -> entry.adjust?.let {
                it(if (key == Key.LEFT) -1 else 1)
                refresh()
            }
            Key.OK, Key.PLAY -> entry.act?.let {
                (lines[selected] as? ListItem)?.press()
                leave()
                it()
            }
            Key.BACK -> leave()
            else -> Unit
        }
    }

    override fun focus(on: Boolean) = lines[selected].light(on)

    private fun step(by: Int) {
        var next = selected + by
        while (next in entries.indices && !entries[next].selectable) next += by
        if (next !in entries.indices) return
        lines[selected].light(false)
        selected = next
        lines[selected].light(true)
        scroll(animated = true)
    }

    /** Keeps the highlighted line, and a neighbour, inside a long menu. */
    private fun scroll(animated: Boolean) {
        if (reach == 0) return
        val above = entries.take(selected).sumOf(::heightOf)
        val target = -stage.uf((above - MAX_HEIGHT / 2).coerceIn(0, reach))
        if (animated) {
            column.animate().translationY(target).setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS).start()
        } else {
            column.translationY = target
        }
    }

    private fun refresh() = entries.forEachIndexed { index, entry ->
        entry.value?.let { (lines[index] as ListItem).value(it(), entry.adjust != null) }
    }

    private fun lineFor(entry: Entry): View {
        val context = stage.context
        val view = when {
            entry.selectable -> itemFor(entry)
            entry.title.isEmpty() -> View(context).apply { setBackgroundColor(Ink.white(0.10)) }
            else -> context.label(HEADING, Weight.SEMIBOLD, Ink.white(0.55)).apply { text = entry.title }
        }
        val rule = !entry.selectable && entry.title.isEmpty()
        view.layoutParams = LinearLayout.LayoutParams(FILL, stage.u(if (rule) 2 else heightOf(entry))).apply {
            val side = if (rule) RULE_SIDE else 0
            val gap = if (rule) RULE_GAP else 0
            setMargins(stage.u(side), stage.u(gap), stage.u(side), stage.u(gap))
        }
        if (!entry.selectable && !rule) view.setPadding(stage.u(24), stage.u(12), stage.u(24), 0)
        return view
    }

    private fun itemFor(entry: Entry): ListItem {
        val icon = entry.icon ?: if (entry.chosen) Icon.CHECK else null
        return ListItem(stage.context, icon, entry.title, ListItem.Style.MENU).apply {
            entry.value?.let { value(it(), entry.adjust != null) }
            if (entry.more) sign(Icon.RIGHT)
        }
    }

    private fun heightOf(entry: Entry): Int = when {
        entry.selectable -> ListItem.Style.MENU.height
        entry.title.isEmpty() -> 2 + 2 * RULE_GAP
        else -> HEADING_HEIGHT
    }

    private fun appear() {
        sheet.alpha = 0f
        sheet.scaleX = SMALL
        sheet.scaleY = SMALL
        sheet.post {
            sheet.pivotX = if (corner.left != null) 0f else sheet.width * 0.86f
            sheet.pivotY = if (corner.top != null) 0f else sheet.height.toFloat()
        }
        sheet.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(Spring.POP).setDuration(Spring.POP_MS).start()
    }

    private fun leave() {
        stage.close(this)
        closed()
        sheet.animate().alpha(0f).scaleX(LEAVING).scaleY(LEAVING).setDuration(LEAVE_MS)
            .withEndAction { stage.removeView(sheet) }.start()
    }

    private companion object {
        const val WIDTH = 470
        const val MAX_HEIGHT = 640
        const val PADDING = 14
        const val ROUND = 40
        const val LIFT = 50
        const val HEADING = 22
        const val HEADING_HEIGHT = 48
        const val RULE_SIDE = 22
        const val RULE_GAP = 8
        const val SMALL = 0.7f
        const val LEAVING = 0.92f
        const val LEAVE_MS = 150L
    }
}
