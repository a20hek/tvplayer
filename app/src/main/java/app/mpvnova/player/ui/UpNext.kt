package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video

/** The card that comes up as an episode ends: what plays next, and how soon. */
@SuppressLint("ViewConstructor")
internal class UpNext(stage: Stage) : LinearLayout(stage.context) {
    private val art = ArtView(context, uf(24))
    private val name = context.label(31, Weight.BOLD, leading = 1.2, tracking = -0.025)
    private val fill = FillingButton(context)
    var shown = false
        private set

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = Glass(this, stage.backdrop, GlassKind.THICK, uf(44))
        setPadding(u(20), u(20), u(28), u(20))
        elevation = uf(50)
        addView(art, LayoutParams(u(249), u(140)))
        val words = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(context.label(22, color = Ink.white(0.72)).apply { text = "Next Episode" })
            addView(name, LayoutParams(FILL, LayoutParams.WRAP_CONTENT).apply { topMargin = u(2) })
            addView(fill, LayoutParams(u(270), u(56)).apply { topMargin = u(14) })
        }
        addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = u(26) })
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        visibility = View.INVISIBLE
        alpha = 0f
        translationX = uf(AWAY)
    }

    fun put(on: FrameLayout) { on.place(this, right = 80, bottom = 80, width = 610, height = 180) }

    /** The name is the next one to watch, so it is no spoiler. */
    fun show(title: Title, video: Video) {
        if (shown) return
        shown = true
        name.text = "Episode ${video.episode}"
        video.episodeTitle?.let { name.text = "${video.episode}. $it" }
        Artwork.show(art, title, { found ->
            found?.episode(video)?.name?.let { known -> post { name.text = "${video.episode}. $known" } }
            Pictures.episode(title, video, found, revealed = true)
        }) { art.bitmap = it }
        visibility = View.VISIBLE
        animate().alpha(1f).translationX(0f).setInterpolator(Spring.POP).setDuration(Spring.GLIDE_MS)
            .withEndAction(null).start()
    }

    fun hide() {
        if (!shown) return
        shown = false
        animate().alpha(0f).translationX(uf(AWAY)).setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS)
            .withEndAction { visibility = View.INVISIBLE; art.bitmap = null }.start()
    }

    fun fraction(value: Float) { fill.fraction = value }

    private companion object { const val AWAY = 120 }
}

/** "Play Now", filling up until it happens by itself. */
@SuppressLint("ViewConstructor")
private class FillingButton(context: android.content.Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ink.BLACK
        typeface = Weight.BOLD.typeface(context)
        textSize = uf(24)
        textAlign = Paint.Align.CENTER
    }
    private val shape = RectF()
    private val outline = Path()
    var fraction = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        shape.set(0f, 0f, w.toFloat(), h.toFloat())
        outline.rewind()
        outline.addRoundRect(shape, h / 2f, h / 2f, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.clipPath(outline)
        paint.color = Ink.white(0.42)
        canvas.drawRect(shape, paint)
        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, shape.right * fraction, shape.bottom, paint)
        canvas.drawText("Play Now", shape.centerX(), shape.centerY() - (words.ascent() + words.descent()) / 2, words)
    }
}
