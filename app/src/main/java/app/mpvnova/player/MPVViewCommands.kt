package app.mpvnova.player

private const val DEFAULT_PLAYBACK_SPEED = 1.0

internal fun MPVView.setAudioSessionId(id: Int) {
    mpvSetPropertyInt("audiotrack-session-id", id)
    mpvSetPropertyInt("aaudio-session-id", id)
}

internal fun MPVView.cycleAudio() = mpvCommand(arrayOf("cycle", "audio"))

internal fun MPVView.cycleSub() = mpvCommand(arrayOf("cycle", "sub"))

internal fun MPVView.cycleSpeed() {
    val currentSpeed = playbackSpeed ?: DEFAULT_PLAYBACK_SPEED
    val index = MPV_VIEW_PLAYBACK_SPEED_STEPS.indexOfFirst { it > currentSpeed }
    playbackSpeed = MPV_VIEW_PLAYBACK_SPEED_STEPS[if (index == -1) 0 else index]
}
