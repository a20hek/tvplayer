package app.mpvnova.player.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView

/**
 * Lets glass show the video that runs behind it. Android can't blur a video, so this takes a small picture of it
 * a few times a second, and only while there is glass to be seen.
 */
internal class VideoGlass(
    private val video: SurfaceView,
    private val backdrop: Backdrop,
    /** Darkens the picture the way the shade between the video and the glass does. */
    private val darken: (Canvas) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val again = Runnable(::take)
    private var watching = false
    private var underway = false

    /** Whether the picture changes all the time. */
    var moving = true

    fun watch(on: Boolean) {
        if (watching == on) return
        watching = on
        main.removeCallbacks(again)
        if (on) take()
    }

    /** Takes one picture soon, for when the video has jumped. */
    fun refresh() {
        main.removeCallbacks(again)
        main.postDelayed(again, SOON_MS)
    }

    private fun take() {
        if (!underway) {
            underway = true
            still(Backdrop.WIDTH, Backdrop.HEIGHT) { picture ->
                underway = false
                if (picture != null) {
                    darken(Canvas(picture))
                    backdrop.show(picture)
                }
            }
        }
        if (watching) main.postDelayed(again, if (moving) MOVING_MS else STILL_MS)
    }

    /** Gives [got] the picture on the screen now, or null when Android can't tell. */
    fun still(width: Int, height: Int, got: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !video.holder.surface.isValid) return got(null)
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(video, picture, { got(if (it == PixelCopy.SUCCESS) picture else null) }, main)
    }

    private companion object {
        const val SOON_MS = 60L
        const val MOVING_MS = 280L
        const val STILL_MS = 900L
    }
}
