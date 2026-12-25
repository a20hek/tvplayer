package app.mpvnova.player.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** How far the video is, with the time below the playhead. It grows while the playhead is being moved. */
@SuppressLint("ViewConstructor")
internal class Timeline(context: Context) : View(context) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ink.white(0.24) }
    private val light =
        LinearGradient(0f, 0f, 1f, 0f, Ink.white(0.60), Ink.white(0.94), Shader.TileMode.CLAMP)
    private val stretch = Matrix()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = light }
    private val head = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(uf(8), 0f, 0f, Ink.black(0.4))
    }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Weight.SEMIBOLD.typeface(context)
        textSize = uf(25)
        fontFeatureSettings = "tnum"
        setShadowLayer(uf(8), 0f, uf(1), Ink.black(0.45))
    }
    private val shape = RectF()
    private val outline = Path()
    private var fraction = 0f
    private var now = ""
    private var rest = ""
    private var grown = 0f

    /** Where the playhead is, in canvas points from the left edge of the screen. */
    val playhead: Float get() = SIDE + fraction * WIDTH

    var held = false
        set(value) {
            if (field == value) return
            field = value
            ValueAnimator.ofFloat(grown, if (value) 1f else 0f).setDuration(Spring.POP_MS).apply {
                interpolator = Spring.POP
                addUpdateListener { grown = it.animatedValue as Float; invalidate() }
            }.start()
        }

    fun show(positionMs: Long, durationMs: Long) {
        val reached = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val passed = clock(positionMs)
        val left = if (durationMs > 0) "−" + clock(durationMs - positionMs) else ""
        if (reached == fraction && passed == now && left == rest) return
        fraction = reached
        now = passed
        rest = left
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val x = uf(playhead)
        val tall = uf(THIN + (THICK - THIN) * grown)
        val middle = uf(TRACK_MIDDLE)
        shape.set(uf(SIDE), middle - tall / 2, uf(SIDE + WIDTH), middle + tall / 2)
        outline.rewind()
        outline.addRoundRect(shape, tall / 2, tall / 2, Path.Direction.CW)
        canvas.drawPath(outline, track)
        canvas.save()
        canvas.clipPath(outline)
        // The light grows towards the playhead, so one unit of it is stretched over what was played.
        stretch.setScale(maxOf(x - shape.left, 1f), 1f)
        stretch.postTranslate(shape.left, 0f)
        light.setLocalMatrix(stretch)
        canvas.drawRect(shape.left, shape.top, x, shape.bottom, fill)
        canvas.restore()
        val reach = uf(HEAD + (HEAD_HELD - HEAD) * grown) / 2
        val half = uf(HEAD_WIDTH) / 2
        canvas.drawRoundRect(x - half, middle - reach, x + half, middle + reach, half, half, head)
        write(canvas, x)
    }

    private fun write(canvas: Canvas, x: Float) {
        val base = uf(TEXT_BASE)
        val half = words.measureText(now) / 2
        val middle = x.coerceIn(shape.left + half, shape.right - half)
        canvas.drawText(now, middle - half, base, words)
        val start = shape.right - words.measureText(rest)
        // The two times never touch.
        if (middle + half + uf(TEXT_GAP) < start) canvas.drawText(rest, start, base, words)
    }

    companion object {
        /** Its place on the screen: the whole width, this high, this far from the bottom. */
        const val HEIGHT = 130
        const val BOTTOM = 100
        const val SIDE = 80f
        const val WIDTH = 1760f
        private const val TRACK_MIDDLE = 57f
        private const val THIN = 14f
        private const val THICK = 22f
        private const val HEAD = 26f
        private const val HEAD_HELD = 46f
        private const val HEAD_WIDTH = 3f
        private const val TEXT_BASE = 111f
        private const val TEXT_GAP = 40f
    }
}
