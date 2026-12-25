package app.mpvnova.player.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.min

/** What lies behind the glass: small, blurred pictures of the whole screen. */
internal class Backdrop {
    var clear: Bitmap? = null
        private set
    var thick: Bitmap? = null
        private set
    private val glasses = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private var latest = 0

    fun watch(view: View) { glasses += view }

    /** Takes a picture of the whole screen, [WIDTH] pixels wide. Glass keeps the last one until this is ready. */
    fun show(screen: Bitmap?) {
        val ticket = ++latest
        if (screen == null) return publish(ticket, null, null)
        WORKER.execute {
            val thin = screen.blurred(CLEAR_BLUR, CLEAR_SATURATION)
            val wide = screen.blurred(THICK_BLUR, THICK_SATURATION)
            MAIN.post { publish(ticket, thin, wide) }
        }
    }

    private fun publish(ticket: Int, thin: Bitmap?, wide: Bitmap?) {
        if (ticket != latest) return
        clear = thin
        thick = wide
        glasses.forEach(View::invalidate)
    }

    companion object {
        const val WIDTH = 320
        const val HEIGHT = 180
        private const val CLEAR_BLUR = 1
        private const val CLEAR_SATURATION = 1.25f
        private const val THICK_BLUR = 5
        private const val THICK_SATURATION = 1.7f
        private val MAIN = Handler(Looper.getMainLooper())
        private val WORKER = Executors.newSingleThreadExecutor { Thread(it, "glass").apply { isDaemon = true } }
    }
}

/** How a sheet of glass is tinted: from top to bottom, over a backdrop and without one. */
internal enum class GlassKind(val top: Int, val bottom: Int, val alone: Int, val rim: Float, val bezel: Float) {
    CLEAR(Ink.white(0.23), Ink.white(0.15), Color.argb(150, 70, 70, 74), 1f, 18f),
    DARK(Color.argb(107, 30, 30, 32), Color.argb(107, 30, 30, 32), Color.argb(150, 40, 40, 43), 0.72f, 18f),
    THICK(Color.argb(140, 44, 43, 47), Color.argb(140, 44, 43, 47), Color.argb(236, 44, 43, 47), 0.92f, 34f),
}

/** Liquid Glass: blurs what is behind [host] and bends it towards the middle near the rim. */
internal class Glass(
    private val host: View,
    private val backdrop: Backdrop,
    private val kind: GlassKind,
    private val radius: Float,
) : Drawable() {
    private val picture = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shape = RectF()
    private val inner = RectF()
    private val ring = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val matrix = Matrix()
    private var source: Bitmap? = null
    private var shader: BitmapShader? = null

    init { backdrop.watch(host) }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        shape.set(bounds)
        val height = shape.height()
        tint.shader = LinearGradient(0f, 0f, 0f, height, kind.top, kind.bottom, Shader.TileMode.CLAMP)
        rim.strokeWidth = host.uf(RIM_WIDTH)
        rim.alpha = (kind.rim * OPAQUE).toInt()
        rim.shader = LinearGradient(
            0f, 0f, min(shape.width(), 2 * height), height,
            intArrayOf(Ink.white(0.50), Ink.white(0.14), Ink.white(0.08), Ink.white(0.40)),
            floatArrayOf(0f, 0.32f, 0.60f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        val corner = corner(shape)
        val behind = if (kind == GlassKind.THICK) backdrop.thick else backdrop.clear
        if (behind == null) {
            tint.shader?.let { tint.shader = null; tint.color = kind.alone }
            canvas.drawRoundRect(shape, corner, corner, tint)
        } else {
            if (tint.shader == null) { tint.color = Color.BLACK; onBoundsChange(bounds) }
            drawBehind(canvas, behind, corner)
            canvas.drawRoundRect(shape, corner, corner, tint)
        }
        val half = rim.strokeWidth / 2
        inner.set(shape)
        inner.inset(half, half)
        canvas.drawRoundRect(inner, corner - half, corner - half, rim)
    }

    private fun drawBehind(canvas: Canvas, behind: Bitmap, corner: Float) {
        if (source !== behind) {
            source = behind
            shader = BitmapShader(behind, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        picture.shader = shader
        bend(behind, 0f)
        canvas.drawRoundRect(shape, corner, corner, picture)
        val bezel = min(host.uf(kind.bezel), shape.height() / 3)
        // Rings from the inside out, each pulled a little further towards the middle.
        for (step in 0 until RINGS) {
            val outside = bezel * step / RINGS
            val strength = 1 - step / RINGS.toFloat()
            ring.rewind()
            inner.set(shape)
            inner.inset(outside, outside)
            ring.addRoundRect(inner, corner - outside, corner - outside, Path.Direction.CW)
            inner.inset(bezel / RINGS, bezel / RINGS)
            val inside = (corner - outside - bezel / RINGS).coerceAtLeast(0f)
            ring.addRoundRect(inner, inside, inside, Path.Direction.CW)
            bend(behind, bezel * strength * strength)
            canvas.drawPath(ring, picture)
        }
    }

    /** Lines the picture up with the screen, with the edges showing what is [pull] pixels further in. */
    private fun bend(behind: Bitmap, pull: Float) {
        val metrics = host.resources.displayMetrics
        val (left, top) = host.restingPosition()
        matrix.setScale(metrics.widthPixels / behind.width.toFloat(), metrics.heightPixels / behind.height.toFloat())
        matrix.postTranslate(-left, -top)
        if (pull > 0) {
            matrix.postScale(
                shape.width() / (shape.width() - 2 * pull), shape.height() / (shape.height() - 2 * pull),
                shape.centerX(), shape.centerY(),
            )
        }
        shader?.setLocalMatrix(matrix)
        // A shader's matrix is read when the paint is recorded, so each ring needs the paint set again.
        picture.shader = shader
    }

    private fun corner(of: RectF) = min(radius, min(of.width(), of.height()) / 2)

    override fun getOutline(outline: Outline) {
        outline.setRoundRect(bounds, corner(shape))
        // Keeps Android from drawing the shadow under the glass itself.
        outline.alpha = 1f
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val RINGS = 6
        const val RIM_WIDTH = 1.6f
        const val OPAQUE = 255
    }
}

/** Where a view ends up on screen once every running animation has finished. */
private fun View.restingPosition(): Pair<Float, Float> {
    var x = 0f
    var y = 0f
    var view: View? = this
    while (view != null) {
        x += view.left
        y += view.top
        view = view.parent as? View
    }
    return x to y
}
