package app.mpvnova.player

import android.view.Gravity

internal data class TrackData(val trackId: Int, val trackType: String)
internal data class PlayerDialogLayout(
    val widthFraction: Float = 0.84f,
    val maxWidthDp: Float = 1180f,
    val gravity: Int = Gravity.CENTER,
    val verticalOffsetDp: Float = 0f,
    val heightFraction: Float? = null,
    val maxHeightDp: Float? = null,
)

internal enum class TrackPanelReturnFocus {
    TRACK,
    DELAY,
}

internal data class PlayerChromeSnapshot(
    val controlsVisibility: Int,
    val topControlsVisibility: Int,
    val titleVisibility: Int,
    val timeInfoVisibility: Int,
    val selectedControlId: Int?,
)
internal data class TrackMeta(val mpvId: Int, val title: String, val lang: String, val forced: Boolean = false)

internal val MPVActivity.activityContext: MPVActivity get() = this

internal abstract class ControlsFadeRunnable : Runnable {
    abstract var hasStarted: Boolean
}
