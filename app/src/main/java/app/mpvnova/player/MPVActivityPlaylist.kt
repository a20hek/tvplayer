package app.mpvnova.player

internal fun MPVActivity.playlistPrev() {
    val hasPrevItem = psc.playlistCount > 1 && psc.playlistPos > 0
    val loopPlaylist = psc.playlistCount > 1 && mpvGetPropertyString("loop-playlist").isEnabledLoopMode()
    when {
        hasPrevItem -> mpvCommandFireAndForget("playlist-prev")
        loopPlaylist -> mpvCommandFireAndForget("playlist-prev", "force")
        else -> {
            mpvCommand(arrayOf("seek", "0", "absolute"))
            updatePlaybackTimeline(0L, forceTextUpdate = true)
            setPlaybackSeekbarProgress(0)
        }
    }
}

internal fun MPVActivity.playlistNext() {
    val hasNextItem = psc.playlistCount > 1 && psc.playlistPos in 0 until psc.playlistCount - 1
    val loopPlaylist = psc.playlistCount > 1 && mpvGetPropertyString("loop-playlist").isEnabledLoopMode()
    when {
        hasNextItem -> mpvCommandFireAndForget("playlist-next")
        loopPlaylist -> mpvCommandFireAndForget("playlist-next", "force")
    }
}

private fun String?.isEnabledLoopMode(): Boolean {
    return this != null && this != "no" && this != "0" && this != "false"
}
