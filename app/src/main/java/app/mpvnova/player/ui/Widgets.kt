package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

private const val PRESS_SCALE = 0.97f
private const val PRESS_MS = 110L

/** Anything the remote can highlight. */
internal interface Lit {
    var lit: Boolean
}

/** Highlights the view. Android's own focus follows, so TalkBack reads it out. */
internal fun View.light(on: Boolean) {
    (this as? Lit)?.lit = on
    if (!on) return
    isFocusable = true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
    requestFocus()
}

/** The small dip that answers a press. */
internal fun View.press(resting: Float) {
    animate().scaleX(PRESS_SCALE).scaleY(PRESS_SCALE).setDuration(PRESS_MS).withEndAction {
        animate().scaleX(resting).scaleY(resting).setInterpolator(Spring.POP).setDuration(Spring.POP_MS).start()
    }.start()
}

internal fun View.grow(scale: Float, lift: Float) {
    animate().scaleX(scale).scaleY(scale).translationZ(lift)
        .setInterpolator(Spring.POP).setDuration(Spring.POP_MS).start()
}

internal fun roundRect(color: Int, radius: Float): Drawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
}

/** A list that may be longer than the screen, and isn't squeezed to fit. */
internal class Column(context: Context) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        clipChildren = false
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
}

/** White when lit, otherwise [resting]. Also the shape of the shadow. */
private class Fill(private val resting: Drawable?, radius: Float) {
    val bright = roundRect(Color.WHITE, radius)
    fun of(lit: Boolean): Drawable? = if (lit) bright else resting
}

/** A glass capsule with a label, or a circle with only an icon. */
@SuppressLint("ViewConstructor")
internal class GlassButton(
    context: Context,
    backdrop: Backdrop,
    icon: Icon?,
    title: String = "",
    description: String = title,
    kind: GlassKind = GlassKind.DARK,
    private val height: Number = if (title.isEmpty()) ROUND else PILL,
) : LinearLayout(context), Lit {
    private val picture = icon?.let { IconDrawable(it, u(if (title.isEmpty()) height.toFloat() / 2 else PILL_ICON)) }
    private val image = picture?.let { ImageView(context).apply { setImageDrawable(it) } }
    private val text: TextView? = title.ifEmpty { null }
        ?.let { context.label(PILL_TEXT, Weight.SEMIBOLD).apply { text = it } }
    private val fill = Fill(Glass(this, backdrop, kind, uf(PILL)), uf(PILL))

    /** Kept a little brighter while its panel is open. */
    var chosen = false
        set(value) {
            field = value
            foreground = if (value && !lit) roundRect(Ink.white(0.22), uf(PILL)) else null
        }

    override var lit = false
        set(value) {
            if (field == value) return
            field = value
            background = fill.of(value)
            val ink = if (value) Ink.BLACK else Color.WHITE
            picture?.tint(ink)
            text?.setTextColor(ink)
            chosen = chosen
            grow(if (value) FOCUS else 1f, if (value) uf(LIFT) else 0f)
        }

    init {
        gravity = Gravity.CENTER
        background = fill.of(false)
        contentDescription = description
        val space = if (title.isEmpty()) 0 else u(PILL_SPACE)
        setPadding(space, 0, space, 0)
        image?.let(::addView)
        text?.let {
            addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                if (image != null) marginStart = u(PILL_GAP)
            })
        }
    }

    fun title(value: String) { text?.text = value; contentDescription = value }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val tall = MeasureSpec.makeMeasureSpec(u(height), MeasureSpec.EXACTLY)
        super.onMeasure(if (text == null) tall else widthSpec, tall)
    }

    fun press() = press(if (lit) FOCUS else 1f)

    companion object {
        const val ROUND = 66
        const val PILL = 68
        private const val PILL_TEXT = 28
        private const val PILL_ICON = 26
        private const val PILL_SPACE = 34
        private const val PILL_GAP = 14
        private const val FOCUS = 1.09f
        private const val LIFT = 18
    }
}

/** A line of the sidebar, of the library's list, or of a glass menu. */
@SuppressLint("ViewConstructor")
internal class ListItem(
    context: Context,
    icon: Icon?,
    title: String,
    private val style: Style = Style.SIDEBAR,
) : LinearLayout(context), Lit {
    enum class Style(val height: Int, val text: Int, val icon: Int, val space: Int, val gap: Int, val corner: Int) {
        SIDEBAR(74, 27, 30, 24, 20, 37),
        LIBRARY(72, 27, 30, 24, 20, 36),
        MENU(68, 27, 26, 24, 16, 26),
    }

    private val picture = icon?.let { IconDrawable(it, u(style.icon)) }
    private val name = context.label(style.text, color = Ink.white(0.92)).apply { text = title }
    private val extras = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val bright = roundRect(Color.WHITE, uf(style.corner))
    private val marked = roundRect(Ink.white(0.14), uf(style.corner))
    private val signs = mutableListOf<IconDrawable>()
    private var value: TextView? = null

    /** The page being shown, when the highlight is somewhere else. */
    var current = false
        set(value) { field = value; paint() }

    override var lit = false
        set(value) {
            if (field == value) return
            field = value
            paint()
            grow(if (value) FOCUS else 1f, if (value) uf(LIFT) else 0f)
        }

    init {
        gravity = Gravity.CENTER_VERTICAL
        contentDescription = title
        setPadding(u(style.space), 0, u(style.space), 0)
        if (picture != null || style == Style.MENU) {
            addView(ImageView(context).apply { setImageDrawable(picture) }, LayoutParams(u(style.icon), u(style.icon)))
        }
        addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = u(style.gap) })
        addView(extras)
        paint()
    }

    /** The value on the right, between a minus and a plus when Left and Right change it. */
    fun value(text: String, adjustable: Boolean) {
        val shown = value ?: context.label(style.text).steadyDigits().also {
            if (adjustable) sign(Icon.MINUS)
            extras.addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                if (adjustable) { marginStart = u(VALUE_GAP); marginEnd = u(VALUE_GAP) }
            })
            if (adjustable) sign(Icon.PLUS)
            value = it
        }
        shown.text = text
        paint()
    }

    fun sign(icon: Icon) {
        val drawable = IconDrawable(icon, u(SIGN)).also(signs::add)
        extras.addView(ImageView(context).apply { setImageDrawable(drawable) }, LayoutParams(u(SIGN), u(SIGN)))
        paint()
    }

    private fun paint() {
        background = if (lit) bright else if (current) marked else null
        val ink = if (lit) Ink.BLACK else Ink.white(0.92)
        name.setTextColor(ink)
        picture?.tint(ink)
        val soft = if (lit) Ink.black(0.72) else Ink.white(0.62)
        value?.setTextColor(soft)
        signs.forEach { it.tint(soft) }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(u(style.height), MeasureSpec.EXACTLY))

    fun press() = press(if (lit) FOCUS else 1f)

    private companion object {
        const val FOCUS = 1.03f
        const val LIFT = 10
        const val SIGN = 22
        const val VALUE_GAP = 12
    }
}

/** A line of Settings or of the subtitle search: Apple's rounded rows on the right half. */
@SuppressLint("ViewConstructor")
internal class RowItem(context: Context, title: String, detail: String = "") : LinearLayout(context), Lit {
    private val name = context.label(30, tracking = -0.018).apply { text = title }
    private val note = context.label(21, leading = 1.35).apply { say(detail) }
    private val value = context.label(30, tracking = -0.018)
    private val mark = ImageView(context)
    private var icon: IconDrawable? = null
    private val bright = roundRect(Color.WHITE, uf(CORNER))
    private val dim = roundRect(Ink.white(0.085), uf(CORNER))

    override var lit = false
        set(value) {
            if (field == value) return
            field = value
            paint()
            grow(if (value) FOCUS else 1f, if (value) uf(LIFT) else 0f)
        }

    init {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = u(HEIGHT)
        contentDescription = title
        setPadding(u(30), u(14), u(30), u(14))
        val words = LinearLayout(context).apply { orientation = VERTICAL; addView(name); addView(note) }
        addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = u(20) })
        addView(mark, LayoutParams(u(MARK), u(MARK)).apply { marginStart = u(12) })
        mark(null)
        paint()
    }

    fun value(text: String) { value.text = text }

    fun mark(sign: Icon?) {
        mark.clearAnimation()
        icon = sign?.let { IconDrawable(it, u(MARK)) }
        mark.setImageDrawable(icon)
        mark.visibility = if (sign == null) View.GONE else View.VISIBLE
        paint()
    }

    fun busy() {
        icon = null
        mark.setImageDrawable(Spinner(uf(4)))
        mark.visibility = View.VISIBLE
        mark.startAnimation(Spinner.turning())
    }

    private fun paint() {
        background = if (lit) bright else dim
        name.setTextColor(if (lit) Ink.BLACK else Color.WHITE)
        note.setTextColor(if (lit) Ink.black(0.52) else Ink.white(0.50))
        value.setTextColor(if (lit) Ink.black(0.52) else Ink.white(0.48))
        icon?.tint(if (lit) Ink.black(0.72) else Ink.white(0.62))
    }

    fun press() = press(if (lit) FOCUS else 1f)

    private companion object {
        const val HEIGHT = 84
        const val CORNER = 20f
        const val FOCUS = 1.03f
        const val LIFT = 16
        const val MARK = 26
    }
}

/** How far a video has been watched. */
@SuppressLint("ViewConstructor")
internal class ProgressPill(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = RectF()
    var fraction = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        shape.set(0f, 0f, width.toFloat(), height.toFloat())
        paint.color = Ink.white(0.36)
        canvas.drawRoundRect(shape, radius, radius, paint)
        shape.right = min(width.toFloat(), maxOf(height.toFloat(), width * fraction))
        paint.color = Color.WHITE
        if (fraction > 0) canvas.drawRoundRect(shape, radius, radius, paint)
    }
}

internal class RoundOutline(private val radius: Float) : ViewOutlineProvider() {
    override fun getOutline(view: View, outline: Outline) =
        outline.setRoundRect(0, 0, view.width, view.height, min(radius, view.height / 2f))
}
