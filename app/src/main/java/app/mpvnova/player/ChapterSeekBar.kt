package app.mpvnova.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatSeekBar
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

/**
 * A SeekBar that marks chapter boundaries on the progress track.
 *
 * By default (the normal playback seekbar) chapters are drawn as small tick marks on the platform
 * track. Call [setChapterGapMode] to instead draw the bar as a row of distinct rounded segments
 * split by real gaps at each chapter boundary — used by the minimal seek overlay. In that mode the
 * unfilled part uses the theme surface and progress uses the accent colour, unless custom track
 * colours are selected.
 *
 * Call [setChapters] whenever the chapter list or media duration changes. Chapter times at t=0 are
 * skipped (no marker at the very start of the track).
 */
class ChapterSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = android.R.attr.seekBarStyle
) : AppCompatSeekBar(context, attrs, defStyle) {

    // Chapter positions as fractions of duration, in [0, 1], excluding 0.0
    private var chapterFractions: FloatArray = FloatArray(0)
    private var dpadSelected = false
    // When true, the bar is drawn as segmented chapter pills (minimal seek overlay) instead of the
    // platform track + tick marks.
    private var chapterGapMode = false

    private val markerPaint = Paint().apply {
        color = MARKER_COLOR
        style = Paint.Style.FILL
    }
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.themedColor(R.attr.mpvAccentHot)
        style = Paint.Style.STROKE
    }
    // Segmented (gap-mode) bar: unfilled = the translucent panel surface colour, nudged a little
    // more opaque than the panels so the slim bar stays readable over video. Filled = accent.
    private val segmentTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val base = context.themedColor(R.attr.mpvSurfaceSoft)
        val alpha = (Color.alpha(base) * SEGMENT_TRACK_ALPHA_BOOST).roundToInt().coerceAtMost(MAX_ALPHA)
        color = ColorUtils.setAlphaComponent(base, alpha)
        style = Paint.Style.FILL
    }
    private val segmentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.themedColor(R.attr.mpvAccent)
        style = Paint.Style.FILL
    }
    private val segmentBufferPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(context.themedColor(R.attr.mpvAccent), BUFFERED_ALPHA)
        style = Paint.Style.FILL
    }

    private val density: Float = resources.displayMetrics.density
    private val trackHeightPx = TRACK_HEIGHT_DP * density
    private val selectionStrokePx = SELECTION_STROKE_DP * density
    private val selectionInsetPx = SELECTION_INSET_DP * density
    private val selectionCornerRadiusPx = SELECTION_CORNER_RADIUS_DP * density
    private val markerWidthPx = MARKER_WIDTH_DP * density
    private val markerHeightPx = MARKER_HEIGHT_DP * density
    private val gapWidthPx = GAP_WIDTH_DP * density

    init {
        selectionPaint.strokeWidth = selectionStrokePx
    }

    /**
     * Update the chapter markers drawn on the track.
     *
     * @param chapterTimes  list of chapter start times in seconds
     * @param duration      total media duration in seconds (> 0)
     */
    fun setChapters(chapterTimes: List<Double>, duration: Double) {
        if (!duration.isFinite() || duration <= 0.0 || chapterTimes.isEmpty()) {
            updateChapterFractions(EMPTY_CHAPTER_FRACTIONS)
            return
        }

        val fractions = FloatArray(chapterTimes.size)
        var count = 0
        for (time in chapterTimes) {
            if (time > EDGE_CHAPTER_SKIP_SECONDS && time < duration - EDGE_CHAPTER_SKIP_SECONDS) {
                fractions[count] = (time / duration).toFloat()
                count++
            }
        }
        updateChapterFractions(if (count == 0) EMPTY_CHAPTER_FRACTIONS else fractions.copyOf(count))
    }

    /** Remove all chapter markers (e.g. when a new file is loaded). */
    fun clearChapters() {
        updateChapterFractions(EMPTY_CHAPTER_FRACTIONS)
    }

    fun setDpadSelected(selected: Boolean) {
        if (dpadSelected == selected) return
        dpadSelected = selected
        invalidate()
    }

    /** Draw the bar as segmented chapter pills split by real gaps (minimal seek overlay). */
    fun setChapterGapMode(enabled: Boolean) {
        if (chapterGapMode == enabled) return
        chapterGapMode = enabled
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (chapterGapMode) {
            drawSegmentedBar(canvas)
            return
        }
        drawSelectionOutline(canvas)
        super.onDraw(canvas)
        drawChapterMarkers(canvas)
    }

    /** Draw the focus outline below the platform track and thumb. */
    private fun drawSelectionOutline(canvas: Canvas) {
        if (!dpadSelected) return

        val trackBounds = progressDrawable?.bounds
        val trackCenterY = if (trackBounds != null && !trackBounds.isEmpty) {
            paddingTop + trackBounds.exactCenterY()
        } else {
            height / 2f
        }
        val centerY = trackCenterY + SELECTION_OPTICAL_CENTER_OFFSET_PX
        val strokeInset = selectionStrokePx / 2f
        val outlineLeft = (paddingLeft - selectionInsetPx).coerceAtLeast(strokeInset)
        val outlineRight = (width - paddingRight + selectionInsetPx).coerceAtMost(width - strokeInset)
        val maxHalfHeight = minOf(
            centerY - strokeInset,
            height - strokeInset - centerY,
        ).coerceAtLeast(0f)
        val outlineHalfHeight = (trackHeightPx / 2f + selectionInsetPx).coerceAtMost(maxHalfHeight)
        if (outlineRight <= outlineLeft || outlineHalfHeight <= 0f) return

        canvas.drawRoundRect(
            outlineLeft,
            centerY - outlineHalfHeight,
            outlineRight,
            centerY + outlineHalfHeight,
            selectionCornerRadiusPx,
            selectionCornerRadiusPx,
            selectionPaint
        )
    }

    /** Draw chapter tick marks above the platform track. */
    private fun drawChapterMarkers(canvas: Canvas) {
        if (chapterFractions.isEmpty()) return

        // Track spans from paddingLeft to (width - paddingRight).
        // AppCompatSeekBar pads the view by thumbOffset so the thumb isn't clipped.
        val trackLeft  = paddingLeft.toFloat()
        val trackRight = (width - paddingRight).toFloat()
        val trackSpan  = trackRight - trackLeft
        if (trackSpan <= 0f) return

        val centerY = height / 2f
        val halfWidth = markerWidthPx / 2f
        val halfHeight = markerHeightPx / 2f
        for (fraction in chapterFractions) {
            val x = trackLeft + fraction * trackSpan
            canvas.drawRect(x - halfWidth, centerY - halfHeight, x + halfWidth, centerY + halfHeight, markerPaint)
        }
    }

    /**
     * Draw the bar as a row of rounded chapter segments: each chapter is its own pill, separated by
     * a real gap.
     * With no chapters this is just one full-width segment.
     */
    private fun drawSegmentedBar(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val span = right - left
        if (span <= 0f) return

        val centerY = height / 2f
        val halfH = trackHeightPx / 2f
        val radius = halfH
        val fraction = if (max > 0) (progress.toFloat() / max).coerceIn(0f, 1f) else 0f
        val progressX = left + fraction * span
        val bufferFraction = if (max > 0) (secondaryProgress.toFloat() / max).coerceIn(0f, 1f) else 0f
        val bufferX = left + bufferFraction * span
        val gapHalf = gapWidthPx / 2f
        val lastIndex = chapterFractions.size

        for (i in 0..lastIndex) {
            val startFrac = if (i == 0) 0f else chapterFractions[i - 1]
            val endFrac = if (i == lastIndex) 1f else chapterFractions[i]
            var segL = left + startFrac * span
            var segR = left + endFrac * span
            if (i > 0) segL += gapHalf
            if (i < lastIndex) segR -= gapHalf
            if (segR <= segL) continue

            canvas.drawRoundRect(
                segL, centerY - halfH, segR, centerY + halfH, radius, radius, segmentTrackPaint
            )
            if (bufferX > segL) {
                canvas.drawRoundRect(
                    segL, centerY - halfH, minOf(bufferX, segR), centerY + halfH,
                    radius, radius, segmentBufferPaint,
                )
            }
            if (progressX > segL) {
                val fillR = minOf(progressX, segR)
                canvas.drawRoundRect(
                    segL, centerY - halfH, fillR, centerY + halfH, radius, radius, segmentFillPaint
                )
            }
        }
    }

    private fun updateChapterFractions(fractions: FloatArray) {
        val normalized = if (fractions.size <= 1) {
            fractions
        } else {
            val sorted = fractions.sortedArray()
            var uniqueCount = 1
            for (i in 1 until sorted.size) {
                if (sorted[i] != sorted[uniqueCount - 1]) {
                    sorted[uniqueCount++] = sorted[i]
                }
            }
            if (uniqueCount == sorted.size) sorted else sorted.copyOf(uniqueCount)
        }
        if (chapterFractions.contentEquals(normalized)) return
        chapterFractions = normalized
        invalidate()
    }

    companion object {
        private val EMPTY_CHAPTER_FRACTIONS = FloatArray(0)
        private const val MARKER_COLOR = 0xCCFFFFFF.toInt()
        private const val EDGE_CHAPTER_SKIP_SECONDS = 0.5
        private const val TRACK_HEIGHT_DP = 8f
        private const val SELECTION_STROKE_DP = 2f
        private const val SELECTION_INSET_DP = 3f
        private const val SELECTION_OPTICAL_CENTER_OFFSET_PX = -0.5f
        private const val SELECTION_CORNER_RADIUS_DP = 10f
        private const val MARKER_WIDTH_DP = 3f
        private const val MARKER_HEIGHT_DP = 12f
        private const val GAP_WIDTH_DP = 6f
        private const val SEGMENT_TRACK_ALPHA_BOOST = 1.4f
        private const val MAX_ALPHA = 255
        private const val BUFFERED_ALPHA = 85
    }
}
