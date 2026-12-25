package app.mpvnova.player

import android.view.ViewGroup.MarginLayoutParams
import androidx.activity.addCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal fun MPVActivity.bindClickListeners() = with(binding) {
    cycleAudioBtn.setOnClickListener { pickAudio() }
    cycleSubsBtn.setOnClickListener { pickSub() }
    playBtn.setOnClickListener { togglePauseFromUser() }
    cycleDecoderBtn.setOnClickListener { pickDecoder() }
    cycleSpeedBtn.setOnClickListener { cycleSpeed() }
    nextChapterBtn.setOnClickListener { seekChapterRelative(1) }
    topMenuBtn.setOnClickListener { openPlayerDrawer() }
    playbackDurationTxt.setOnClickListener { toggleTimeRemainingDisplay() }
}

internal fun MPVActivity.bindLongClickListeners() = with(binding) {
    cycleAudioBtn.setOnLongClickListener { cycleAudio(); true }
    cycleSpeedBtn.setOnLongClickListener { pickSpeed(); true }
    cycleSubsBtn.setOnLongClickListener { cycleSub(); true }
    cycleDecoderBtn.setOnLongClickListener { cycleDecoderMode(); true }
    nextChapterBtn.setOnLongClickListener { showChapterPickerDialog(); true }
}

internal fun MPVActivity.bindSeekbarListeners() = with(binding.playbackSeekbar) {
    setOnSeekBarChangeListener(seekBarChangeListener)
    keyProgressIncrement = seekbarProgressFromMillis(SEEK_BAR_DPAD_STEP_MS)
}

internal fun MPVActivity.bindTouchAndInsetsListeners() {
    ViewCompat.setOnApplyWindowInsetsListener(binding.outside) { view, windowInsets ->
        val insets = windowInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val lp = view.layoutParams as MarginLayoutParams
        // Skip the requestLayout cascade when nothing changed — this fires
        // on every system-bar dispatch.
        val horizMarginsChanged = lp.leftMargin != insets.left || lp.rightMargin != insets.right
        val vertMarginsChanged = lp.topMargin != insets.top || lp.bottomMargin != insets.bottom
        if (horizMarginsChanged || vertMarginsChanged) {
            lp.leftMargin = insets.left
            lp.topMargin = insets.top
            lp.rightMargin = insets.right
            lp.bottomMargin = insets.bottom
            view.layoutParams = lp
            view.post { updatePlayerToastPlacement(animateMove = false) }
        }
        WindowInsetsCompat.CONSUMED
    }
}

internal fun MPVActivity.bindActivityCallbacks() {
    onBackPressedDispatcher.addCallback(this) { onBackPressedImpl() }
}

internal fun MPVActivity.toggleTimeRemainingDisplay() {
    useTimeRemaining = !useTimeRemaining
    updatePlaybackText(psc.positionSec, force = true)
    updatePlaybackDuration(psc.duration)
}
