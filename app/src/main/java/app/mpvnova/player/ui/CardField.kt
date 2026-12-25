package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.SparseArray
import android.view.View
import android.widget.FrameLayout
import kotlin.math.min

/**
 * How a [CardField] is laid out: a row without an end, or a grid of [columns].
 * [visible] counts the cards, or the rows of a grid, that fit on the screen.
 */
internal class Shape(
    val width: Int, val height: Int, val gapX: Int, val gapY: Int = 0, val columns: Int = 0, val visible: Int,
)

/** Cards in a row or a grid. Only those on the screen exist, however many there are. */
@SuppressLint("ViewConstructor")
internal class CardField<T : Any>(
    context: Context,
    private val shape: Shape,
    private val make: () -> Card,
    private val bind: (Card, T) -> Unit,
) : FrameLayout(context) {
    private val shown = SparseArray<Card>()
    private val spare = ArrayDeque<Card>()
    private var first = 0
    private var lit = false
    private val isRow = shape.columns == 0
    private val perLine = if (isRow) 1 else shape.columns

    var items: List<T> = emptyList()
        private set
    var selected = 0
        private set
    val current: T? get() = items.getOrNull(selected)
    val currentCard: Card? get() = shown[selected]

    init {
        clipChildren = false
        clipToPadding = false
    }

    /** Shows [items], keeping the highlight on [select]. */
    fun show(items: List<T>, select: Int = selected) {
        this.items = items
        selected = select.coerceIn(0, maxOf(0, items.lastIndex))
        while (shown.size() > 0) release(shown.keyAt(0))
        first = 0
        arrange(animated = false)
    }

    /** Fills the cards on the screen again, for when what they show has changed. */
    fun rebind() {
        for (i in 0 until shown.size()) bind(shown.valueAt(i), items[shown.keyAt(i)])
    }

    fun light(on: Boolean) {
        lit = on
        currentCard?.light(on)
    }

    /** Moves the highlight. False when there is nothing that way. */
    fun move(key: Key): Boolean {
        val column = selected % perLine
        val target = when (key) {
            Key.LEFT -> if (isRow || column > 0) selected - 1 else -1
            Key.RIGHT -> if (isRow || column < perLine - 1) selected + 1 else -1
            Key.UP -> if (isRow) -1 else selected - perLine
            // From a full line above a shorter last one, down goes to its end.
            Key.DOWN -> if (isRow || selected / perLine == items.lastIndex / perLine) -1
                else min(selected + perLine, items.lastIndex)
            else -> -1
        }
        if (target !in items.indices) return false
        select(target)
        return true
    }

    fun select(index: Int, animated: Boolean = true) {
        currentCard?.light(false)
        selected = index.coerceIn(0, maxOf(0, items.lastIndex))
        arrange(animated)
    }

    private fun arrange(animated: Boolean) {
        val line = selected / perLine
        val last = maxOf(0, (items.size - 1) / perLine + 1 - shape.visible)
        first = first.coerceIn(line - shape.visible + 1, line).coerceIn(0, last)
        val from = (first - SPARE_LINES) * perLine
        val to = (first + shape.visible + SPARE_LINES) * perLine
        for (i in shown.size() - 1 downTo 0) if (shown.keyAt(i) !in from until to) release(shown.keyAt(i))
        for (index in maxOf(0, from)..min(to - 1, items.lastIndex)) if (shown[index] == null) place(index)
        currentCard?.light(lit)
        val target = -uf(first * if (isRow) shape.width + shape.gapX else shape.height + shape.gapY)
        val move = animate().setInterpolator(Spring.GLIDE).setDuration(if (animated) Spring.GLIDE_MS else 0)
        if (isRow) move.translationX(target).start() else move.translationY(target).start()
    }

    private fun place(index: Int) {
        val card = spare.removeLastOrNull() ?: make().also { addView(it) }
        card.visibility = View.VISIBLE
        card.translationX = uf((if (isRow) index else index % perLine) * (shape.width + shape.gapX))
        card.translationY = uf((if (isRow) 0 else index / perLine) * (shape.height + shape.gapY))
        shown.put(index, card)
        bind(card, items[index])
    }

    private fun release(index: Int) {
        val card = shown[index]
        shown.remove(index)
        card.light(false)
        card.visibility = View.INVISIBLE
        spare += card
    }

    private companion object {
        /** Lines kept ready beyond the screen, so scrolling never shows a gap. */
        const val SPARE_LINES = 1
    }
}
