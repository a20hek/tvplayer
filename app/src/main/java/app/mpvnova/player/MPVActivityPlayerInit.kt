package app.mpvnova.player

import android.os.Looper

internal fun MPVActivity.initListeners() {
    bindClickListeners()
    bindLongClickListeners()
    bindSeekbarListeners()
    bindTouchAndInsetsListeners()
    bindActivityCallbacks()
}

internal fun MPVActivity.closePlayer() {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        val generation = playbackSession.fileReplacementGeneration
        runOnUiThread {
            if (playbackSession.fileReplacementGeneration == generation) closePlayer()
        }
        return
    }
    if (!isFinishing) finish()
}

internal fun currentMpvPath(): String? = mpvGetPropertyString("path")

internal fun MPVActivity.updateAudioPresence() {
    val haveAudio = mpvGetPropertyBoolean("current-tracks/audio/selected")
    if (haveAudio == null) {
        // If we *don't know* if there's an active audio track then don't update to avoid
        // spurious UI changes. The property will become available again later.
        return
    }
    isPlayingAudio = (haveAudio && mpvGetPropertyBoolean("mute") != true)
}
