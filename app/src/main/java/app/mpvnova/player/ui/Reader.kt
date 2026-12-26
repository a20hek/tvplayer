package app.mpvnova.player.ui

import android.widget.FrameLayout
import kotlin.concurrent.thread

/** Shows text files from the app's assets, one after the other. Up and Down scroll. */
internal class Reader(private val stage: Stage, files: List<String>) : Layer {
    private val context = stage.context
    private val screen = FrameLayout(context).apply { setBackgroundColor(Ink.PANE) }
    private val column = Column(context)

    init {
        screen.place(column, left = 360, top = 90, width = 1200)
        stage.addView(screen, FrameLayout.LayoutParams(FILL, FILL))
        stage.open(this)
        thread(name = "reader", isDaemon = true) {
            val pieces = files.flatMap { name ->
                context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
                    .split("\n\n").chunked(PARAGRAPHS).map { it.joinToString("\n\n") }
            }
            screen.post {
                pieces.forEach { piece ->
                    val text = context.label(
                        22, color = Ink.white(0.72), leading = 1.45, tracking = 0.0, lines = Int.MAX_VALUE,
                    )
                    text.ellipsize = null
                    text.text = piece
                    column.addView(text, text.across(bottom = 30))
                }
            }
        }
    }

    override fun focus(on: Boolean) = Unit

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.DOWN -> scroll(1)
            Key.UP -> scroll(-1)
            Key.BACK, Key.LEFT -> {
                stage.close(this)
                stage.removeView(screen)
            }
            else -> Unit
        }
    }

    private fun scroll(by: Int) {
        val end = (column.height - screen.height * 0.8f).coerceAtLeast(0f)
        column.translationY = (column.translationY - by * context.uf(STEP)).coerceIn(-end, 0f)
    }

    private companion object {
        /** So many share a text view, which keeps each one small enough to draw. */
        const val PARAGRAPHS = 8
        const val STEP = 220
    }
}
