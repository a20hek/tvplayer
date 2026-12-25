package app.mpvnova.player

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.widget.TextView
import androidx.appcompat.app.AppCompatViewInflater
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.ceil

/** Player text sits on moving video, so it carries a soft shadow. The home screen does not need one. */
private fun TextView.applyPlayerTextShadow() {
    if (StackedDialogManager.findHostActivity(context) is MainActivity) return
    val density = resources.displayMetrics.density
    setShadowLayer(density * SHADOW_RADIUS_DP, 0f, density * SHADOW_OFFSET_Y_DP, SHADOW_COLOR)
}

private const val SHADOW_RADIUS_DP = 1.25f
private const val SHADOW_OFFSET_Y_DP = 0.75f
private const val SHADOW_COLOR = 0xB3000000.toInt()

class ShadowTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle,
) : AppCompatTextView(context, attrs, defStyleAttr) {
    init {
        applyPlayerTextShadow()
    }
}

class ShadowButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.buttonStyle,
) : AppCompatButton(context, attrs, defStyleAttr) {
    private val glyphSlackPx = GLYPH_SLACK_DP.dpToPx(context)

    init {
        applyPlayerTextShadow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        if (widthMode == MeasureSpec.EXACTLY) return
        val raw = text ?: return
        if (raw.isEmpty() || (layout?.lineCount ?: 1) > 1) return
        val displayed = transformationMethod?.getTransformation(raw, this) ?: raw
        if (displayed.isEmpty() || displayed.contains('\n')) return
        val paintWidth = ceil(paint.measureText(displayed, 0, displayed.length)).toInt()
        val horizontalChrome = compoundPaddingLeft + compoundPaddingRight
        val neededWidth = paintWidth + horizontalChrome + glyphSlackPx
        if (neededWidth <= measuredWidth) return
        val finalWidth = if (widthMode == MeasureSpec.AT_MOST) {
            neededWidth.coerceAtMost(MeasureSpec.getSize(widthMeasureSpec))
        } else {
            neededWidth
        }
        if (finalWidth > measuredWidth) {
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(finalWidth, MeasureSpec.EXACTLY),
                heightMeasureSpec,
            )
        }
    }

    private companion object {
        const val GLYPH_SLACK_DP = 8
    }
}

/**
 * Single-line shell pill chip built on [AppCompatTextView] rather than `Button` to avoid
 * theme button-style padding/textAppearance interference and Android 11 right-edge glyph clipping.
 * Reserves horizontal breathing room inside the measured width (rather than pure padding) so
 * [TextView.onDraw]'s padded clip rect never slices the rightmost character while keeping the
 * same visual 12dp side inset.
 */
class ShellChipButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AppCompatTextView(context, attrs, defStyleAttr) {
    private val innerPadPx = INNER_H_PAD_DP.dpToPx(context)
    private val breathingRoomPx = BREATHING_H_DP.dpToPx(context)

    init {
        gravity = Gravity.CENTER
        textAlignment = TEXT_ALIGNMENT_GRAVITY
        isAllCaps = false
        maxLines = 1
        ellipsize = null
        includeFontPadding = false
        letterSpacing = 0f
        minWidth = 0
        minimumWidth = 0
        setPadding(innerPadPx, 0, innerPadPx, 0)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        if (widthMode == MeasureSpec.EXACTLY) return
        val label = text?.toString().orEmpty()
        val paintWidth = if (label.isEmpty()) 0 else ceil(paint.measureText(label)).toInt()
        val baseWidth = maxOf(measuredWidth, paintWidth + paddingLeft + paddingRight)
        val desiredWidth = baseWidth + breathingRoomPx
        val finalWidth = if (widthMode == MeasureSpec.AT_MOST) {
            desiredWidth.coerceAtMost(MeasureSpec.getSize(widthMeasureSpec))
        } else {
            desiredWidth
        }
        if (finalWidth != measuredWidth) {
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(finalWidth, MeasureSpec.EXACTLY),
                heightMeasureSpec,
            )
        }
    }

    private companion object {
        const val INNER_H_PAD_DP = 4
        const val BREATHING_H_DP = 16
    }
}

class ShadowTextViewInflater : AppCompatViewInflater() {
    override fun createTextView(context: Context, attrs: AttributeSet): AppCompatTextView =
        ShadowTextView(context, attrs)

    override fun createButton(context: Context, attrs: AttributeSet): AppCompatButton =
        ShadowButton(context, attrs)
}
