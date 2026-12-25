package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import app.mpvnova.player.library.Video
import app.mpvnova.player.playback.Player
import kotlin.math.min

private const val MS_PER_SECOND = 1000L

/** A container that fades without being drawn aside first, which costs a television too much. */
internal class Group(context: Context) : FrameLayout(context) {
    init { clipChildren = false }
    override fun hasOverlappingRendering() = false
}

/** Darkens the picture towards the bottom: pairs of how far down and how dark. */
@SuppressLint("ViewConstructor")
internal class Shade(context: Context, private vararg val stops: Pair<Float, Double>) : View(context) {
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) = paintOn(canvas, height.toFloat())

    /** Covers a [canvas] of this [height]. */
    fun paintOn(canvas: Canvas, height: Float) {
        paint.shader = LinearGradient(
            0f, 0f, 0f, height, stops.map { Ink.black(it.second) }.toIntArray(),
            stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP,
        )
        canvas.drawPaint(paint)
    }

    override fun hasOverlappingRendering() = false
}

/** "+10" where the thumb went. Quick presses add up. */
internal class Skips(private val hud: FrameLayout, private val backdrop: Backdrop) {
    private val left = bubble()
    private val right = bubble()
    private var direction = 0
    private var total = 0L
    private var last = 0L

    private fun bubble() = hud.context.label(42, Weight.BOLD, tracking = -0.03).apply {
        gravity = Gravity.CENTER
        background = Glass(this, backdrop, GlassKind.CLEAR, uf(SIZE))
        alpha = 0f
        visibility = View.INVISIBLE
    }

    fun build() {
        hud.place(left, left = LEFT_EDGE, width = SIZE, height = SIZE)
        hud.place(right, right = LEFT_EDGE, width = SIZE, height = SIZE)
    }

    fun show(towards: Int, stepMs: Long) {
        val now = SystemClock.uptimeMillis()
        total = if (towards == direction && now - last < SAME_MOVE_MS) total + stepMs else stepMs
        direction = towards
        last = now
        val view = if (towards < 0) left else right
        view.text = (if (towards < 0) "−" else "+") + total / MS_PER_SECOND
        view.visibility = View.VISIBLE
        if (view.alpha == 0f) {
            view.scaleX = SMALL
            view.scaleY = SMALL
        }
        view.animate().cancel()
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setInterpolator(Spring.POP)
            .setDuration(Spring.POP_MS).withEndAction { leave(view) }.start()
    }

    private fun leave(view: View) {
        view.animate().alpha(0f).scaleX(SMALL).scaleY(SMALL).setStartDelay(LINGER_MS).setDuration(Spring.FADE_MS)
            .withEndAction { view.visibility = View.INVISIBLE }.start()
    }

    private companion object {
        const val SIZE = 150
        const val LEFT_EDGE = 251
        const val SMALL = 0.7f
        const val SAME_MOVE_MS = 900L
        const val LINGER_MS = 160L
    }
}

/** Moving the playhead without playing yet. */
internal class Scrub(private val player: Player) {
    /** Where the playhead is held, or null while it follows the video. */
    var atMs: Long? = null
        private set
    val active: Boolean get() = atMs != null
    private var wasPlaying = false

    /** One press is a small step. Held down, it goes faster and faster. */
    fun move(direction: Int, repeats: Int): Long {
        val from = atMs ?: player.positionMs.also {
            wasPlaying = !player.paused
            player.setPaused(true)
        }
        val longWay = maxOf(player.durationMs / CROSSING_SECONDS, SLOWEST_TOP_MS)
        val speed = SLOW_MS + (longWay - SLOW_MS) * min(1f, repeats / FULL_SPEED_AFTER)
        val step = if (repeats == 0) TAP_MS else (speed / REPEATS_PER_SECOND).toLong()
        return (from + direction * step).coerceIn(0, player.durationMs).also { atMs = it }
    }

    /** Back to where the video is, playing on if it did before. */
    fun cancel() {
        if (!active) return
        atMs = null
        if (wasPlaying) player.setPaused(false)
    }

    fun leave() { atMs = null }

    private companion object {
        const val TAP_MS = 5_000L
        const val SLOW_MS = 40_000f

        /** At full speed the whole video goes by in this time. */
        const val CROSSING_SECONDS = 7
        const val SLOWEST_TOP_MS = 60_000L
        const val FULL_SPEED_AFTER = 60f
        const val REPEATS_PER_SECOND = 20
    }
}

/** The picture above the playhead while it is being moved. */
internal class Peek(private val hud: FrameLayout) {
    private val art = ArtView(hud.context, hud.uf(22)).apply {
        elevation = uf(26)
        outlineProvider = RoundOutline(uf(22))
        alpha = 0f
        visibility = View.INVISIBLE
    }
    private var wanted = false
    private val frames = Peeker { found ->
        // Without a picture the time below the playhead has to do.
        if (found != null) art.bitmap = found
        art.fade(wanted && art.bitmap != null)
    }

    init { hud.place(art, left = 0, bottom = 222, width = WIDTH, height = HEIGHT) }

    fun of(video: Video) {
        art.bitmap = null
        frames.of(video)
    }

    fun look(atMs: Long, playhead: Float) {
        art.translationX = hud.uf(playhead.coerceIn(EDGE, CANVAS_WIDTH - EDGE) - WIDTH / 2)
        frames.look(atMs)
    }

    fun show(on: Boolean) {
        if (wanted == on) return
        wanted = on
        art.fade(on && art.bitmap != null)
        if (!on) frames.rest()
    }

    fun close() = frames.close()

    private companion object {
        const val WIDTH = 432
        const val HEIGHT = 243
        const val EDGE = 296f
    }
}
