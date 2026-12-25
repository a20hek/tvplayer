package app.mpvnova.player.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.mpvnova.player.library.Finish
import kotlin.math.max

private const val OPAQUE = 255

/** A picture that fills its rounded frame, with the light that falls on the highlighted one. */
@SuppressLint("ViewConstructor")
internal class ArtView(context: Context, private val radius: Float) : View(context), Lit {
    private val picture = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val frame = RectF()
    private val matrix = Matrix()
    private var shown = 0f
    private var light = 0f

    /** How much of the bottom is darkened, so text on it stays readable. */
    var footHeight = 0
        set(value) { field = value; shadeFoot() }

    var bitmap: Bitmap? = null
        set(value) {
            if (field === value) return
            val first = field == null
            field = value
            picture.shader = value?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            fit()
            if (value != null && first && isAttachedToWindow) reveal() else shown = 1f
            invalidate()
        }

    override var lit = false
        set(value) {
            if (field == value) return
            field = value
            ValueAnimator.ofFloat(light, if (value) 1f else 0f).setDuration(LIGHT_MS).apply {
                addUpdateListener { light = it.animatedValue as Float; invalidate() }
            }.start()
        }

    private fun reveal() {
        ValueAnimator.ofFloat(0f, 1f).setDuration(Spring.FADE_MS).apply {
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
        }.start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        frame.set(0f, 0f, w.toFloat(), h.toFloat())
        shadeFoot()
        sheen.shader = RadialGradient(
            w / 2f, -0.14f * h, 0.9f * max(w, h),
            intArrayOf(Ink.white(0.42), Ink.white(0.10), Color.TRANSPARENT), floatArrayOf(0f, 0.46f, 0.66f),
            Shader.TileMode.CLAMP,
        )
        fit()
    }

    private fun shadeFoot() {
        foot.shader = if (footHeight == 0) null else LinearGradient(
            0f, frame.height() - footHeight, 0f, frame.height(), Color.TRANSPARENT, Ink.black(0.66),
            Shader.TileMode.CLAMP,
        )
    }

    private fun fit() {
        val source = bitmap ?: return
        if (frame.isEmpty) return
        val scale = max(frame.width() / source.width, frame.height() / source.height)
        matrix.setScale(scale, scale)
        matrix.postTranslate((frame.width() - source.width * scale) / 2, (frame.height() - source.height * scale) / 2)
        picture.shader?.setLocalMatrix(matrix)
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = PLACEHOLDER
        canvas.drawRoundRect(frame, radius, radius, paint)
        if (bitmap != null) {
            picture.alpha = (shown * OPAQUE).toInt()
            canvas.drawRoundRect(frame, radius, radius, picture)
        }
        if (footHeight > 0) canvas.drawRoundRect(frame, radius, radius, foot)
        if (light > 0) {
            sheen.alpha = (light * OPAQUE).toInt()
            canvas.drawRoundRect(frame, radius, radius, sheen)
        }
        edge.strokeWidth = uf(if (light > 0) 2.4 else 1.5)
        edge.color = Ink.white(0.10 + 0.26 * light)
        val half = edge.strokeWidth / 2
        canvas.drawRoundRect(half, half, frame.right - half, frame.bottom - half, radius - half, radius - half, edge)
    }

    private companion object {
        val PLACEHOLDER = Color.rgb(38, 38, 42)
        const val LIGHT_MS = 300L
    }
}

/** A picture that rises towards you when the remote is on it. */
@SuppressLint("ViewConstructor")
internal open class Card(context: Context, private val width: Number, private val height: Number, corner: Number) :
    FrameLayout(context), Lit {
    val art = ArtView(context, uf(corner))

    /** What the card stands for, for whoever handles OK. */
    var subject: Any? = null

    override var lit = false
        set(value) {
            if (field == value) return
            field = value
            art.lit = value
            grow(if (value) FOCUS else 1f, if (value) uf(LIFT) else 0f)
            onLit(value)
        }

    init {
        clipChildren = false
        outlineProvider = RoundOutline(uf(corner))
        elevation = uf(REST)
        addView(art, LayoutParams(FILL, FILL))
    }

    protected open fun onLit(on: Boolean) = Unit

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = super.onMeasure(
        MeasureSpec.makeMeasureSpec(u(width), MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(u(height), MeasureSpec.EXACTLY),
    )

    fun press() = press(if (lit) FOCUS else 1f)

    companion object {
        const val FOCUS = 1.095f
        private const val LIFT = 26
        private const val REST = 4
    }
}

/** The play sign, how far in, and how long: the line at the foot of a card. */
@SuppressLint("ViewConstructor")
internal class PlayLine(context: Context, size: Number) : LinearLayout(context) {
    private val bar = ProgressPill(context)
    private val words = context.label(size, Weight.SEMIBOLD, Ink.white(0.88), tracking = -0.005)

    init {
        gravity = Gravity.CENTER_VERTICAL
        val sign = u(size.toFloat() * 0.85f)
        addView(ImageView(context).apply { setImageDrawable(IconDrawable(Icon.PLAY, sign)) }, LayoutParams(sign, sign))
        addView(bar, LayoutParams(u(38), u(6)).apply { marginStart = u(10) })
        addView(words, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = u(10) })
    }

    fun show(text: String, fraction: Float) {
        words.text = text
        bar.fraction = fraction
        bar.visibility = if (fraction > 0) View.VISIBLE else View.GONE
    }
}

/** A 16:9 frame: Continue Watching, the files of a folder, episodes and chapters in the player. */
@SuppressLint("ViewConstructor")
internal class WideCard(context: Context, width: Number = 320, height: Number = 180) :
    Card(context, width, height, 20) {
    private val name = context.label(25, Weight.BOLD, tracking = -0.02).apply { shadow(9, 0.7) }
    private val logo = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_START
        adjustViewBounds = true
    }
    private val line = PlayLine(context, 20)
    private val caption = context.label(22, Weight.SEMIBOLD, Ink.white(0.70))

    init {
        art.footHeight = u(86)
        place(logo, left = 18, bottom = 46, width = 172, height = 62)
        place(name, left = 17, right = 17, bottom = 44)
        place(line, left = 16, bottom = 15)
        logo.visibility = View.GONE
        name.visibility = View.GONE
        caption.visibility = View.GONE
        // It hangs below the card, so it can't be left to find out how much room there is.
        place(caption, left = 4, right = 0, top = height.toFloat() + 14, height = 32)
    }

    fun title(text: String) { name.say(text); contentDescription = text }

    fun logo(bitmap: Bitmap?) {
        logo.setImageBitmap(bitmap)
        logo.visibility = if (bitmap == null) View.GONE else View.VISIBLE
        name.visibility = if (bitmap == null && name.text.isNotEmpty()) View.VISIBLE else View.GONE
    }

    fun line(text: String, fraction: Float) = line.show(text, fraction)

    /** Words under the card, as wide as the card. */
    fun caption(text: String) { caption.say(text); contentDescription = text }

    override fun onLit(on: Boolean) = caption.setTextColor(if (on) Color.WHITE else Ink.white(0.70))
}

/** A 2:3 poster. Without a real poster the frame carries the title. */
@SuppressLint("ViewConstructor")
internal class PosterCard(context: Context, width: Number = 260, height: Number = 390, corner: Number = 20) :
    Card(context, width, height, corner) {
    private val name: TextView = context.label(
        if (width.toInt() < SMALL) 23 else 29, Weight.BOLD, leading = 1.1, tracking = -0.022, lines = 3,
    ).apply {
        gravity = Gravity.CENTER
        shadow(10, 0.7)
    }

    init {
        place(name, left = 14, right = 14, bottom = 24)
    }

    fun title(text: String) {
        name.text = text
        contentDescription = text
    }

    /** A real poster already says its name. */
    fun poster(isPoster: Boolean) {
        name.visibility = if (isPoster) View.GONE else View.VISIBLE
        art.footHeight = if (isPoster) 0 else (u(218))
    }

    private companion object { const val SMALL = 240 }
}

/** An episode on the title page: its frame, then its number, name and what happens. */
@SuppressLint("ViewConstructor")
internal class EpisodeCard(context: Context) : Card(context, WIDTH, HEIGHT, 24) {
    private val number = context.label(18, Weight.BOLD, Ink.white(0.62), tracking = 0.03)
    private val name = context.label(27, Weight.BOLD, leading = 1.26, tracking = -0.02)
    private val about = context.label(20.5, color = Ink.white(0.74), leading = 1.34, lines = 2)
    private val line = PlayLine(context, 20)
    private val seen = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        setImageDrawable(IconDrawable(Icon.CHECK, u(24)))
        background = roundRect(Ink.black(0.44), uf(20))
        visibility = View.GONE
    }

    init {
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(number)
            addView(name)
            addView(about, across(top = 6))
        }
        place(words, left = 24, right = 24, top = PICTURE + 14)
        place(line, left = 24, bottom = 22)
        place(seen, right = 18, top = 18, width = 40, height = 40)
    }

    fun show(number: String, name: String, about: String, seen: Boolean) {
        this.number.say(number)
        this.name.say(name)
        this.about.say(about)
        this.seen.visibility = if (seen) View.VISIBLE else View.GONE
        contentDescription = "$number $name"
    }

    fun line(text: String, fraction: Float) = line.show(text, fraction)

    companion object {
        private const val WIDTH = 410
        private const val HEIGHT = 430
        private const val PICTURE = 231

        /** The frame on top, running into a dark blur of itself below. */
        val RUN_OUT = Finish("run-out", ::runOut)

        private fun runOut(picture: Bitmap): Bitmap {
            val card = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(card)
            val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
            val scale = max(WIDTH / picture.width.toFloat(), PICTURE / picture.height.toFloat())
            val place = Matrix().apply {
                setScale(scale, scale)
                postTranslate((WIDTH - picture.width * scale) / 2, (PICTURE - picture.height * scale) / 2)
            }
            canvas.save()
            canvas.clipRect(0, 0, WIDTH, PICTURE)
            canvas.drawBitmap(picture, place, smooth)
            canvas.restore()
            val small = Bitmap.createScaledBitmap(picture, 48, 27, true).blurred(3, 1.3f)
            val below = RectF(0f, PICTURE * 0.55f, WIDTH.toFloat(), HEIGHT.toFloat())
            val layer = canvas.saveLayer(below, null)
            canvas.save()
            canvas.scale(1f, -1f, 0f, below.centerY())
            canvas.drawBitmap(small, null, below, smooth)
            canvas.restore()
            canvas.drawColor(Ink.black(0.42))
            smooth.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            smooth.shader = LinearGradient(
                0f, below.top, 0f, PICTURE.toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP,
            )
            canvas.drawRect(below, smooth)
            canvas.restoreToCount(layer)
            return card
        }
    }
}
