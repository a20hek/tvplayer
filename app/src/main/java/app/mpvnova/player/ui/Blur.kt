package app.mpvnova.player.ui

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val PASSES = 3
private const val CHANNEL = 0xFF

/** Three box blurs, which together look like a Gaussian. Meant for pictures a few hundred pixels wide. */
internal fun Bitmap.blurred(radius: Int, saturation: Float): Bitmap {
    var from = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    var to = IntArray(from.size)
    repeat(PASSES) {
        // Each call also turns the picture on its side, so two of them blur both ways.
        blurAndTurn(from, to, width, height, radius)
        blurAndTurn(to, from, height, width, radius)
    }
    for (i in from.indices) from[i] = saturate(from[i], saturation)
    return Bitmap.createBitmap(from, width, height, Bitmap.Config.ARGB_8888)
}

private fun blurAndTurn(from: IntArray, to: IntArray, width: Int, height: Int, radius: Int) {
    val span = 2 * radius + 1
    for (y in 0 until height) {
        val row = y * width
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val pixel = from[row + i.coerceIn(0, width - 1)]
            r += pixel shr 16 and CHANNEL
            g += pixel shr 8 and CHANNEL
            b += pixel and CHANNEL
        }
        for (x in 0 until width) {
            to[x * height + y] = (CHANNEL shl 24) or (r / span shl 16) or (g / span shl 8) or b / span
            val entering = from[row + min(x + radius + 1, width - 1)]
            val leaving = from[row + max(x - radius, 0)]
            r += (entering shr 16 and CHANNEL) - (leaving shr 16 and CHANNEL)
            g += (entering shr 8 and CHANNEL) - (leaving shr 8 and CHANNEL)
            b += (entering and CHANNEL) - (leaving and CHANNEL)
        }
    }
}

private fun saturate(pixel: Int, amount: Float): Int {
    val r = pixel shr 16 and CHANNEL
    val g = pixel shr 8 and CHANNEL
    val b = pixel and CHANNEL
    val grey = 0.213f * r + 0.715f * g + 0.072f * b
    fun push(value: Int) = (grey + (value - grey) * amount).roundToInt().coerceIn(0, CHANNEL)
    return (CHANNEL shl 24) or (push(r) shl 16) or (push(g) shl 8) or push(b)
}
