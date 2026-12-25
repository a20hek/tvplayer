package app.mpvnova.player

import android.view.View

internal class PlayerSubtitleState(
    onUpdateControlsPosition: () -> Unit,
) {
    // Indexes into SUB_SCALE_STEPS and SUB_POSITION_STEPS.
    var subScaleLevel = DEFAULT_SUB_SCALE_INDEX
    var subPosLevel = DEFAULT_SUB_POSITION_INDEX
    var secondaryPosLevel = DEFAULT_SECONDARY_SUB_POSITION_INDEX

    // How far subtitles are lifted to stay clear of the visible controls.
    var subtitleControlsOffsetPercent = 0
    val subtitleControlsPositionRunnable = Runnable { onUpdateControlsPosition() }

    fun cancelControlsPositionUpdate(controlsView: View) {
        controlsView.removeCallbacks(subtitleControlsPositionRunnable)
    }
}
