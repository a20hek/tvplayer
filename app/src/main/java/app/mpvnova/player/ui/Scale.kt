package app.mpvnova.player.ui

import android.content.Context
import android.content.res.Configuration
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** Every size in this package is a point on Apple TV's own 1920 x 1080 canvas. */
internal const val CANVAS_WIDTH = 1920f
internal const val CANVAS_HEIGHT = 1080f
private const val DENSITY_WIDTH_DP = 960f

/** A canvas size in real pixels. It depends on the screen's width alone, never on its density. */
internal fun Context.u(size: Number): Int = uf(size).roundToInt()

internal fun Context.uf(size: Number): Float =
    size.toFloat() * resources.displayMetrics.widthPixels / CANVAS_WIDTH

internal fun View.u(size: Number): Int = context.u(size)
internal fun View.uf(size: Number): Float = context.uf(size)

internal object Scale {
    /** Also ties what Android itself draws (the text cursor, the keyboard's field) to the width. */
    fun wrap(base: Context): Context {
        val width = base.resources.displayMetrics.widthPixels
        if (width <= 0) return base
        val config = Configuration(base.resources.configuration).apply {
            densityDpi = (width / DENSITY_WIDTH_DP * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
            fontScale = 1f
        }
        return base.createConfigurationContext(config)
    }
}

private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
internal const val FILL = ViewGroup.LayoutParams.MATCH_PARENT

/** For a view in a list: as wide as the list and as high as it needs, with room around it. */
internal fun View.across(top: Number = 0, bottom: Number = 0, start: Number = 0, end: Number = 0) =
    LinearLayout.LayoutParams(FILL, WRAP).apply { setMargins(u(start), u(top), u(end), u(bottom)) }

/** Puts [view] at a canvas position. Leave out a size to let the view decide it. */
internal fun <T : View> FrameLayout.place(
    view: T,
    left: Number? = null,
    top: Number? = null,
    right: Number? = null,
    bottom: Number? = null,
    width: Number? = null,
    height: Number? = null,
): T {
    val fillsWidth = left != null && right != null && width == null
    val fillsHeight = top != null && bottom != null && height == null
    val horizontal = when {
        left != null -> Gravity.START
        right != null -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }
    val vertical = when {
        top != null -> Gravity.TOP
        bottom != null -> Gravity.BOTTOM
        else -> Gravity.CENTER_VERTICAL
    }
    val params = FrameLayout.LayoutParams(
        width?.let(::u) ?: if (fillsWidth) FILL else WRAP,
        height?.let(::u) ?: if (fillsHeight) FILL else WRAP,
        horizontal or vertical,
    )
    params.setMargins(u(left ?: 0), u(top ?: 0), u(right ?: 0), u(bottom ?: 0))
    addView(view, params)
    return view
}

/** A plain container whose children may be larger than it, as a scrolled page is. */
internal fun Context.layer(): FrameLayout = FrameLayout(this).apply {
    clipChildren = false
    clipToPadding = false
}
