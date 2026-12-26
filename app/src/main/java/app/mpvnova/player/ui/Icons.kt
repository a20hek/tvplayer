package app.mpvnova.player.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

private const val FILLED = 0f
private const val LINE = 2f
private const val ICON_BOX = 24f

private class Part(data: String, val stroke: Float) {
    val path: Path = PathParser.createPathFromPathData(data)
}

private fun line(data: String, stroke: Float = LINE) = Part(data, stroke)
private fun solid(data: String) = Part(data, FILLED)
private fun ring(x: Double, y: Double, r: Double, stroke: Float = LINE) =
    Part("M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z", stroke)
private fun box(x: Double, y: Double, w: Double, h: Double, r: Double, stroke: Float = LINE) = Part(
    "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}" +
        "h${2 * r - w}a$r $r 0 0 1 ${-r} ${-r}v${2 * r - h}a$r $r 0 0 1 $r ${-r}z",
    stroke,
)

@Suppress("MaxLineLength") // Path data.
internal enum class Icon(private vararg val parts: Part) {
    HOME(solid("M12 3.2L3 11h2.4v8.6c0 0.5 0.4 0.9 0.9 0.9h3.9v-6h3.6v6h3.9c0.5 0 0.9 -0.4 0.9 -0.9V11H21z")),
    LIBRARY(line("M7 4h10M5.4 7.2h13.2"), box(3.6, 10.2, 16.8, 10.4, 2.6, FILLED)),
    FOLDER(solid("M3 7.4A2.4 2.4 0 0 1 5.4 5h3.7l2.2 2.3h7.3A2.4 2.4 0 0 1 21 9.7v7.1a2.4 2.4 0 0 1 -2.4 2.4H5.4A2.4 2.4 0 0 1 3 16.8z")),
    GEAR(
        ring(12.0, 12.0, 3.1), ring(12.0, 12.0, 6.6),
        line("M12 2.8v2.7M12 18.5v2.7M2.8 12h2.7M18.5 12h2.7M5.5 5.5l1.9 1.9M16.6 16.6l1.9 1.9M18.5 5.5l-1.9 1.9M7.4 16.6l-1.9 1.9"),
    ),
    PLAY(solid("M6.5 4.3c0 -1 1.1 -1.6 2 -1.1l12 7.7c0.8 0.5 0.8 1.7 0 2.2l-12 7.7c-0.9 0.5 -2 -0.1 -2 -1.1z")),
    CHECK(line("M5 12.8l4.7 4.7L19.3 7", 2.6f)),
    INFO(ring(12.0, 12.0, 9.0), line("M12 11v5.3M9.9 16.3h4.2M10.6 11H12"), ring(12.0, 7.6, 1.1, FILLED)),
    RIGHT(line("M9 5l7 7l-7 7", 2.8f)),
    LEFT(line("M15 5l-7 7l7 7", 2.8f)),
    SUBTITLES(
        line("M6.4 4.4h11.2A3.4 3.4 0 0 1 21 7.8v6a3.4 3.4 0 0 1 -3.4 3.4h-5.2l-4.2 3.4v-3.4H6.4A3.4 3.4 0 0 1 3 13.8v-6a3.4 3.4 0 0 1 3.4 -3.4z"),
        line("M7 9.4h4.2M13.8 9.4H17M7 12.8h2.6M12.2 12.8H17"),
    ),
    AUDIO(ring(12.0, 12.0, 9.0), line("M7.3 11v2M9.7 9.4v5.2M12 7.6v8.8M14.3 9.4v5.2M16.7 11v2", 1.5f)),
    SPEED(line("M5.2 18.2a9 9 0 1 1 13.6 0"), line("M12 13.6l3.7 -4.7", 2.6f), ring(12.0, 13.8, 1.6, FILLED)),
    CLOCK(ring(12.0, 12.0, 9.0), line("M12 7v5.3l3.3 2")),
    FILM(box(3.0, 5.0, 18.0, 14.0, 2.6), line("M7.3 5v14M16.7 5v14M3 9.7h4.3M3 14.3h4.3M16.7 9.7H21M16.7 14.3H21")),
    TV(box(3.0, 4.6, 18.0, 12.2, 2.6), line("M8.6 20h6.8")),
    DRIVE(box(7.0, 8.6, 10.0, 12.0, 2.4, FILLED), line("M9 8.2V3.8h6v4.4")),
    MINUS(line("M6 12h12", 2.8f)),
    PLUS(line("M6 12h12M12 6v12", 2.8f)),
    SEARCH(ring(10.7, 10.7, 6.6), line("M15.7 15.7l4.7 4.7", 2.6f)),
    AGAIN(line("M5 12a7.2 7.2 0 1 0 2.3 -5.3"), line("M7.8 2.8L7 7.2l4.4 0.7")),
    IMAGE(box(3.0, 4.6, 18.0, 14.8, 2.8), line("M4 17l5 -5.2l4 4l2.6 -2.4L20 17.4"), ring(15.8, 9.2, 1.4)),
    SIZE(line("M3.4 18L8 6.6L12.6 18M5 14.4h6M14.4 18l3 -7.4l3 7.4M15.4 15.7h4")),
    SPEAKER(solid("M4 9.4h3.4L12 5.2v13.6l-4.6 -4.2H4z"), line("M15.4 9a4.3 4.3 0 0 1 0 6M18 6.4a8 8 0 0 1 0 11.2")),
    KEY(ring(8.0, 15.2, 4.2), line("M11 12.2L19.6 3.6M16 7.2l2.8 2.8")),
    HIDDEN(line("M3 12s3.4 -6 9 -6s9 6 9 6s-3.4 6 -9 6s-9 -6 -9 -6z"), line("M4.5 20L19.5 4")),
    CHIP(box(6.0, 6.0, 12.0, 12.0, 2.6), line("M9.5 6V3M14.5 6V3M9.5 21v-3M14.5 21v-3M6 9.5H3M6 14.5H3M21 9.5h-3M21 14.5h-3")),
    ;

    fun draw(canvas: Canvas, paint: Paint) = parts.forEach { part ->
        paint.style = if (part.stroke == FILLED) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = part.stroke
        canvas.drawPath(part.path, paint)
    }
}

/** A drawing that always looks the same, whatever alpha or filter it is given. */
internal abstract class Painted : Drawable() {
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal class IconDrawable(private val icon: Icon, private val size: Int, color: Int = Color.WHITE) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / ICON_BOX, bounds.height() / ICON_BOX)
        icon.draw(canvas, paint)
        canvas.restore()
    }

    fun tint(color: Int) {
        if (paint.color == color) return
        paint.color = color
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
