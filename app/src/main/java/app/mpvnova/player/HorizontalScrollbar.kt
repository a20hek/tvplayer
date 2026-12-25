package app.mpvnova.player

import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import androidx.fragment.app.Fragment

private const val SCROLLBAR_MIN_THUMB_DP = 48f

internal fun Fragment.bindHorizontalScrollbar(
    scroller: HorizontalScrollView,
    track: FrameLayout,
    thumb: View,
) {
    val minThumbWidthPx = Utils.convertDp(requireContext(), SCROLLBAR_MIN_THUMB_DP)
    val update = { updateHorizontalScrollbar(scroller, track, thumb, minThumbWidthPx) }
    var updatePending = false
    val deferredUpdate = Runnable {
        updatePending = false
        update()
    }
    val scheduleUpdate = {
        if (!updatePending) {
            updatePending = true
            scroller.post(deferredUpdate)
        }
    }

    val scrollListener = ViewTreeObserver.OnScrollChangedListener { update() }
    val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scheduleUpdate() }
    scroller.viewTreeObserver.addOnScrollChangedListener(scrollListener)
    scroller.addOnLayoutChangeListener(layoutListener)
    scroller.getChildAt(0)?.addOnLayoutChangeListener(layoutListener)
    track.addOnLayoutChangeListener(layoutListener)
    scroller.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit

        override fun onViewDetachedFromWindow(v: View) {
            v.removeOnAttachStateChangeListener(this)
            scroller.removeCallbacks(deferredUpdate)
            updatePending = false
            if (scroller.viewTreeObserver.isAlive) {
                scroller.viewTreeObserver.removeOnScrollChangedListener(scrollListener)
            }
            scroller.removeOnLayoutChangeListener(layoutListener)
            scroller.getChildAt(0)?.removeOnLayoutChangeListener(layoutListener)
            track.removeOnLayoutChangeListener(layoutListener)
        }
    })
    scheduleUpdate()
}

private fun updateHorizontalScrollbar(
    scroller: HorizontalScrollView,
    track: FrameLayout,
    thumb: View,
    minThumbWidthPx: Int,
) {
    if (!scroller.isAttachedToWindow) return
    if (scroller.visibility != View.VISIBLE) {
        if (track.visibility != View.GONE) {
            track.visibility = View.GONE
        }
        return
    }
    val contentWidth = scroller.getChildAt(0)?.width ?: 0
    val viewportWidth = scroller.width - scroller.paddingLeft - scroller.paddingRight
    val scrollRange = contentWidth - viewportWidth
    val effectiveTrackWidth = if (track.width > 0) track.width else viewportWidth
    val hasOverflow = scrollRange > 0 && viewportWidth > 0 && effectiveTrackWidth > 0
    val targetVisibility = if (hasOverflow) View.VISIBLE else View.GONE
    if (track.visibility != targetVisibility) {
        track.visibility = targetVisibility
    }
    val trackWidth = track.width
    if (!hasOverflow || trackWidth <= 0) return

    val thumbWidth = ((viewportWidth.toFloat() / contentWidth) * trackWidth)
        .toInt()
        .coerceIn(minOf(minThumbWidthPx, trackWidth), trackWidth)
    val maxTravel = trackWidth - thumbWidth
    val scrollFraction = (scroller.scrollX.toFloat() / scrollRange).coerceIn(0f, 1f)
    val targetX = (scrollFraction * maxTravel).toInt().toFloat()
    val params = thumb.layoutParams as FrameLayout.LayoutParams
    if (params.width != thumbWidth) {
        params.width = thumbWidth
        thumb.layoutParams = params
    }
    if (thumb.translationX != targetX) {
        thumb.translationX = targetX
    }
}
