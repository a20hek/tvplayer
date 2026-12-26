package app.mpvnova.player.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.animation.Interpolator
import android.widget.TextView
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.TextViewCompat
import app.mpvnova.player.R
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal object Ink {
    val PAGE = Color.rgb(18, 18, 20)
    val PANE = Color.rgb(26, 26, 28)
    val BLACK = Color.rgb(11, 11, 12)

    fun white(alpha: Double): Int = Color.argb((alpha * 255).roundToInt(), 255, 255, 255)
    fun black(alpha: Double): Int = Color.argb((alpha * 255).roundToInt(), 0, 0, 0)
}

internal enum class Weight(@FontRes private val font: Int) {
    MEDIUM(R.font.inter_medium), SEMIBOLD(R.font.inter_semibold), BOLD(R.font.inter_bold);

    fun typeface(context: Context): Typeface =
        checkNotNull(ResourcesCompat.getFont(context, font))
}

/** One piece of text in canvas points. [leading] is the line height as a multiple of [size]. */
internal fun Context.label(
    size: Number,
    weight: Weight = Weight.MEDIUM,
    color: Int = Color.WHITE,
    leading: Double = 1.25,
    tracking: Double = -0.012,
    lines: Int = 1,
): TextView = TextView(this).apply {
    typeface = weight.typeface(context)
    setTextSize(TypedValue.COMPLEX_UNIT_PX, uf(size))
    setTextColor(color)
    letterSpacing = tracking.toFloat()
    includeFontPadding = false
    maxLines = lines
    ellipsize = TextUtils.TruncateAt.END
    TextViewCompat.setLineHeight(this, u(size.toDouble() * leading))
}

/** Digits of one width, so a running clock doesn't jitter. */
internal fun TextView.steadyDigits(): TextView = apply { fontFeatureSettings = "tnum" }

internal fun TextView.shadow(radius: Number, alpha: Double): TextView =
    apply { setShadowLayer(uf(radius), 0f, uf(2), Ink.black(alpha)) }

/** Shows [value], or takes no room when there is nothing to say. */
internal fun TextView.say(value: CharSequence?) {
    if (text.toString() != value?.toString().orEmpty()) text = value
    visibility = if (value.isNullOrEmpty()) View.GONE else View.VISIBLE
}

/** A second of a damped spring squeezed into the animation's duration, as SwiftUI's springs feel. */
internal class Spring(private val damping: Double, private val speed: Double) : Interpolator {
    override fun getInterpolation(input: Float): Float {
        val t = input.toDouble()
        val y = when {
            input >= 1f -> 1.0
            damping >= 1 -> 1 - exp(-speed * t) * (1 + speed * t)
            else -> {
                val d = speed * sqrt(1 - damping * damping)
                1 - exp(-damping * speed * t) * (cos(d * t) + damping * speed / d * sin(d * t))
            }
        }
        return y.toFloat()
    }

    companion object {
        val POP = Spring(0.78, 11.0)
        val GLIDE = Spring(1.0, 10.0)
        const val POP_MS = 460L
        const val GLIDE_MS = 560L
        const val FADE_MS = 260L
    }
}

internal fun View.fade(visible: Boolean, duration: Long = Spring.FADE_MS) {
    val target = if (visible) 1f else 0f
    if (visible) visibility = View.VISIBLE
    animate().alpha(target).setDuration(duration)
        .withEndAction(if (visible) null else Runnable { visibility = View.INVISIBLE }).start()
}

/** Scrolls a page or a list by moving all of it. */
internal fun View.glideTo(y: Float, animated: Boolean = true) {
    animate().translationY(y).setInterpolator(Spring.GLIDE).setDuration(if (animated) Spring.GLIDE_MS else 0).start()
}
