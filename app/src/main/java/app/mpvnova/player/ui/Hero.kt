package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.Title
import kotlin.math.max
import kotlin.math.roundToInt

/** Darkens a picture on the left and at the bottom, where the words are, and lets it run into the page. */
private class HeroShade(private val deep: Boolean) : Drawable() {
    private val side = Paint()
    private val top = Paint()
    private val bottom = Paint()

    override fun onBoundsChange(bounds: Rect) {
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        fun paint(paint: Paint, vertical: Boolean, stops: FloatArray, colors: IntArray) {
            paint.shader = LinearGradient(
                0f, 0f, if (vertical) 0f else width, if (vertical) height else 0f, colors, stops, Shader.TileMode.CLAMP,
            )
        }
        val clear = Color.TRANSPARENT
        paint(side, false, floatArrayOf(0f, 0.27f, 0.55f), intArrayOf(Ink.black(0.60), Ink.black(0.32), clear))
        paint(top, true, floatArrayOf(0f, 0.17f), intArrayOf(Ink.black(if (deep) 0.2 else 0.34), clear))
        val middle = Color.argb(if (deep) 153 else 107, 12, 12, 14)
        val first = if (deep) 0.46f else 0.54f
        paint(bottom, true, floatArrayOf(first, 0.75f, 0.98f), intArrayOf(Ink.PAGE and 0xFFFFFF, middle, Ink.PAGE))
    }

    override fun draw(canvas: Canvas) {
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        canvas.drawRect(0f, 0f, width * 0.55f, height, side)
        canvas.drawRect(0f, 0f, width, height * 0.17f, top)
        canvas.drawRect(0f, height * 0.46f, width, height, bottom)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A picture as large as the screen. A new one fades in over the old. */
@SuppressLint("ViewConstructor")
internal class KeyArt(context: Context, deep: Boolean) : FrameLayout(context) {
    private val pictures = List(2) { ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP } }
    private val shade = HeroShade(deep)
    private var front = 0

    /** For the glass that lies on the picture. */
    val backdrop = Backdrop()

    init {
        pictures.forEach { addView(it, LayoutParams(FILL, FILL)) }
        addView(View(context).apply { background = shade }, LayoutParams(FILL, FILL))
    }

    fun show(bitmap: Bitmap?) {
        val old = pictures[front]
        front = 1 - front
        val new = pictures[front]
        new.setImageBitmap(bitmap)
        new.alpha = 0f
        new.animate().alpha(1f).setDuration(TURN_MS).start()
        old.animate().alpha(0f).setDuration(TURN_MS).start()
        backdrop.show(small(bitmap))
    }

    private fun small(bitmap: Bitmap?): Bitmap {
        val picture = Bitmap.createBitmap(Backdrop.WIDTH, Backdrop.HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(Ink.PAGE)
        if (bitmap != null) {
            val scale = max(Backdrop.WIDTH / bitmap.width.toFloat(), Backdrop.HEIGHT / bitmap.height.toFloat())
            val width = (bitmap.width * scale).roundToInt()
            val height = (bitmap.height * scale).roundToInt()
            val left = (Backdrop.WIDTH - width) / 2
            val top = (Backdrop.HEIGHT - height) / 2
            val place = Rect(left, top, left + width, top + height)
            canvas.drawBitmap(bitmap, null, place, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        canvas.scale(Backdrop.WIDTH / CANVAS_WIDTH, Backdrop.HEIGHT / CANVAS_HEIGHT)
        HeroShade(deep = false).apply { setBounds(0, 0, CANVAS_WIDTH.toInt(), CANVAS_HEIGHT.toInt()) }.draw(canvas)
        return picture
    }

    private companion object { const val TURN_MS = 600L }
}

/** The words on the picture: logo or name, what it is, what it is about, and how far in. */
@SuppressLint("ViewConstructor")
internal class Lead(context: Context, private val large: Boolean) : LinearLayout(context) {
    private val logo = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_START
        adjustViewBounds = true
        maxWidth = u(if (large) 520 else 430)
        maxHeight = u(if (large) 176 else 150)
    }
    private val name = context.label(76, Weight.BOLD, leading = 1.04, tracking = -0.035, lines = 2)
        .apply { shadow(26, 0.5) }
    private val kind = context.label(25, Weight.SEMIBOLD)
    private val about = context.label(if (large) 25 else 24.5, color = Ink.white(0.68), leading = 1.34, lines = 3)
    private val last = context.label(if (large) 23 else 24.5, Weight.SEMIBOLD)

    /** Small signs after the last line, such as "4K" and "5.1". */
    private val signs = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }

    init {
        orientation = VERTICAL
        gravity = Gravity.BOTTOM
        val wrap = LayoutParams.WRAP_CONTENT
        addView(logo, LayoutParams(wrap, wrap))
        addView(name, LayoutParams(FILL, wrap))
        addView(kind, LayoutParams(FILL, wrap).apply { topMargin = u(24) })
        addView(about, LayoutParams(u(if (large) 680 else 560), wrap).apply { topMargin = u(14) })
        signs.addView(last)
        addView(signs, LayoutParams(FILL, wrap).apply { topMargin = u(if (large) 20 else 14) })
    }

    fun show(title: Title, standing: String?) {
        contentDescription = title.name
        name.text = title.name
        logo.setImageBitmap(null)
        logo.visibility = GONE
        name.visibility = VISIBLE
        last.say(standing)
        kind.text = kindLine(title, null)
        about.say(null)
        Artwork.details(kind, title) { details ->
            kind.text = kindLine(title, details)
            about.say(details?.about)
        }
        Artwork.show(logo, title, { Pictures.logo(it) }) { bitmap ->
            logo.setImageBitmap(bitmap)
            logo.visibility = if (bitmap == null) GONE else VISIBLE
            name.visibility = if (bitmap == null) VISIBLE else GONE
        }
    }

    fun standing(text: String?) = last.say(text)

    fun signs(words: List<String>) {
        while (signs.childCount > 1) signs.removeViewAt(1)
        words.forEach { word ->
            val sign = context.label(17, Weight.BOLD, Ink.white(0.86), tracking = 0.0).apply {
                text = word
                background = android.graphics.drawable.GradientDrawable().apply {
                    setStroke(u(2), Ink.white(0.60))
                    cornerRadius = uf(6)
                }
                setPadding(u(6), u(2), u(6), u(2))
            }
            signs.addView(sign, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = if (last.visibility == VISIBLE || signs.childCount > 1) u(13) else 0
            })
        }
    }

    /** Slides in from the side the next picture comes from. */
    fun slideIn() {
        alpha = 0f
        translationX = uf(46)
        animate().alpha(1f).translationX(0f).setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS).start()
    }
}

/** Where you are, and that the sidebar is a step to the left. */
@SuppressLint("ViewConstructor")
internal class Whereabouts(context: Context, backdrop: Backdrop, icon: Icon, name: String) : LinearLayout(context) {
    init {
        gravity = Gravity.CENTER_VERTICAL
        val arrow = ImageView(context).apply { setImageDrawable(IconDrawable(Icon.LEFT, u(26))) }
        addView(arrow, LayoutParams(u(26), u(26)))
        val badge = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Glass(this, backdrop, GlassKind.DARK, uf(32))
            setPadding(u(7), 0, u(28), 0)
            val round = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER
                background = roundRect(Ink.white(0.20), uf(25))
                setImageDrawable(IconDrawable(icon, u(28)))
            }
            addView(round, LayoutParams(u(50), u(50)))
            addView(context.label(29, Weight.SEMIBOLD, tracking = -0.018).apply { text = name }, LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = u(14) })
        }
        addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, u(64)).apply { marginStart = u(10) })
    }

    fun gone(gone: Boolean) {
        animate().alpha(if (gone) 0f else 1f).translationY(if (gone) -uf(20) else 0f)
            .setDuration(Spring.FADE_MS).start()
    }
}

/** One dot for each picture, the current one long. */
@SuppressLint("ViewConstructor")
internal class Dots(context: Context) : LinearLayout(context) {
    init {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(u(15), 0, u(15), 0)
        background = roundRect(Ink.black(0.34), uf(14))
    }

    fun show(count: Int, current: Int) {
        visibility = if (count > 1) VISIBLE else GONE
        while (childCount > count) removeViewAt(childCount - 1)
        while (childCount < count) addView(View(context))
        for (i in 0 until count) {
            val dot = getChildAt(i)
            dot.background = roundRect(if (i == current) Color.WHITE else Ink.white(0.42), uf(5))
            dot.layoutParams = LayoutParams(u(if (i == current) 26 else 9), u(9)).apply {
                if (i > 0) marginStart = u(13)
            }
        }
    }
}
