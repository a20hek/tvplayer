package app.mpvnova.player

internal fun MPVActivity.rejectSpeedWhilePassthrough(): Boolean {
    if (!isAudioProcessingBypassed()) return false
    showToast(
        getString(R.string.audio_passthrough_title),
        getString(R.string.audio_passthrough_speed_locked),
    )
    return true
}

/**
 * Holds speed and pitch at normal while a bitstream is active or pending,
 * keeping the user's own values to restore afterwards.
 */
internal fun MPVActivity.enterAudioPassthroughBypass() {
    audioPassthroughBypass.enter(
        playbackSpeed = player.playbackSpeed ?: AUDIO_PASSTHROUGH_NORMAL_SPEED,
        playbackPitch = mpvGetPropertyDouble("pitch") ?: 1.0,
    )
    if (player.playbackSpeed != AUDIO_PASSTHROUGH_NORMAL_SPEED) {
        mpvSetPropertyDouble("speed", AUDIO_PASSTHROUGH_NORMAL_SPEED)
    }
    if ((mpvGetPropertyDouble("pitch") ?: 1.0) != 1.0) {
        mpvSetPropertyDouble("pitch", 1.0)
    }
}

internal fun MPVActivity.restoreAudioPassthroughBypassIfNeeded() {
    val restore = audioPassthroughBypass.leave() ?: return
    mpvSetPropertyDouble("speed", restore.playbackSpeed)
    mpvSetPropertyDouble("pitch", restore.playbackPitch)
}

internal fun MPVActivity.prepareAudioPassthroughForFileLoad(): Boolean {
    if (!audioPassthroughMayBeActive()) return false
    // Speed must be back to normal before mpv picks ad_spdif for the next track. Keep bypass latched
    // until the new track's format, audio-reconfig, or playback-restart event arrives.
    enterAudioPassthroughBypass()
    audioPassthroughBypass.markPendingForLoad()
    return true
}

internal fun MPVActivity.prepareAudioPassthroughForTrackSwitch(targetTrackId: Int? = null) {
    if (!audioPassthroughNeedsRuntimeReconcile()) return
    if (targetTrackId == -1) {
        audioPassthroughBypass.clearPendingForLoad()
        return
    }
    prepareAudioPassthroughForFileLoad()
}

internal fun MPVActivity.hasSelectedAudioTrack(): Boolean =
    mpvGetPropertyInt("current-tracks/audio/id") != null

internal fun MPVActivity.clearPassthroughPendingIfSettled() {
    if (currentAudioDecoderFormat() != null || !hasSelectedAudioTrack()) {
        audioPassthroughBypass.clearPendingForLoad()
    }
}

internal fun MPVActivity.reconcileAudioPassthroughBypass(): Boolean {
    val audioFormat = currentAudioDecoderFormat()
    val awaitingAudioFormat = audioPassthroughBypass.pendingForLoad ||
        (audioPassthroughMayBeActive() && hasSelectedAudioTrack())
    if (audioPassthroughBypass.pendingForLoad || shouldBypassAudioProcessing(awaitingAudioFormat, audioFormat)) {
        enterAudioPassthroughBypass()
        return true
    }
    restoreAudioPassthroughBypassIfNeeded()
    return false
}

internal fun MPVActivity.reconcileAudioPassthroughForCurrentTrack() {
    if (!audioPassthroughNeedsRuntimeReconcile()) return
    reconcileAudioPassthroughBypass()
}
