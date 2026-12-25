package app.mpvnova.player.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.animation.Animation
import android.view.animation.LinearInterpolator
import android.view.animation.RotateAnimation

internal class Spinner(stroke: Float, private val color: Int = Ink.BLACK) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
    }
    private val circle = RectF()

    override fun draw(canvas: Canvas) {
        circle.set(bounds)
        circle.inset(paint.strokeWidth, paint.strokeWidth)
        paint.color = color
        paint.alpha = FAINT
        canvas.drawOval(circle, paint)
        paint.alpha = FULL
        canvas.drawArc(circle, -QUARTER, QUARTER, false, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val FAINT = 41
        private const val FULL = 255
        private const val QUARTER = 90f
        private const val TURN = 360f
        private const val TURN_MS = 800L

        fun turning(): Animation = RotateAnimation(
            0f, TURN, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f,
        ).apply {
            duration = TURN_MS
            repeatCount = Animation.INFINITE
            interpolator = LinearInterpolator()
        }
    }
}
