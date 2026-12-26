package app.mpvnova.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout

/** The whole television picture: screens and menus lie on each other, and the top one has the remote. */
internal class Stage(context: Context) : FrameLayout(context) {
    /** What the glass of menus and the sidebar shows: a picture taken when they open. */
    val backdrop = Backdrop()
    private val layers = ArrayDeque<Layer>()
    private val remote = Remote({ top?.canHold == true }, ::send)
    private var toast: Toast? = null

    val top: Layer? get() = layers.lastOrNull()

    init { clipChildren = false }

    /** For the activity to call first: the remote does everything, so views never act on keys themselves. */
    fun read(event: KeyEvent): Boolean = remote.read(event)

    fun send(key: Key, repeats: Int = 0) { top?.key(key, repeats) }

    fun open(layer: Layer) {
        top?.focus(false)
        layers += layer
        layer.focus(true)
    }

    fun close(layer: Layer) {
        val wasTop = top === layer
        if (!layers.remove(layer) || !wasTop) return
        layer.focus(false)
        top?.focus(true)
    }

    /** Takes the picture that glass opened next will blur. Over a video, the player knows better how. */
    var photograph: () -> Unit = { backdrop.show(smallPicture()) }

    fun toast(icon: Icon, text: String) {
        toast?.leave()
        toast = Toast(this, icon, text)
    }
}

/** What this view looks like now, small, for glass lying on it. */
internal fun View.smallPicture(): Bitmap? {
    if (width == 0 || height == 0) return null
    val picture = Bitmap.createBitmap(Backdrop.WIDTH, Backdrop.HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.scale(Backdrop.WIDTH / width.toFloat(), Backdrop.HEIGHT / height.toFloat())
    draw(canvas)
    return picture
}

/** A full page. Pages fade into each other. */
internal abstract class Page(protected val stage: Stage) : FrameLayout(stage.context), Layer {
    protected var lit = false
        private set

    init {
        clipChildren = false
        visibility = View.INVISIBLE
        alpha = 0f
        stage.addView(this, LayoutParams(FILL, FILL))
    }

    open fun enter() = fade(true, PAGE_MS)
    fun exit() = fade(false, PAGE_MS)

    override fun focus(on: Boolean) {
        lit = on
        light(on)
    }

    /** Highlights what the remote is on, or takes the highlight away. */
    protected abstract fun light(on: Boolean)

    /** The pages keep to the screen even where their children are larger. */
    override fun dispatchDraw(canvas: Canvas) {
        canvas.clipRect(0, 0, width, height)
        super.dispatchDraw(canvas)
    }

    private companion object { const val PAGE_MS = 340L }
}
