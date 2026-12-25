package app.mpvnova.player

/** Flag the drawer to reopen after the next sub-dialog dismisses. */
private fun MPVActivity.dismissDrawerExpectingReopen(dismiss: () -> Unit) {
    overlayChrome.drawerReopenPending = true
    dismiss()
}

internal fun MPVActivity.handleDrawerAction(
    action: PlayerDrawerAction,
    dismiss: () -> Unit,
) {
    when (action.group) {
        PlayerDrawerActionGroup.VIDEO -> handleVideoDrawerAction(action, dismiss)
        PlayerDrawerActionGroup.AUDIO_SUBTITLE -> handleAudioSubtitleDrawerAction(action, dismiss)
        PlayerDrawerActionGroup.PLAYBACK -> handlePlaybackDrawerAction(action, dismiss)
    }
}

private fun MPVActivity.handleVideoDrawerAction(
    action: PlayerDrawerAction,
    dismiss: () -> Unit,
) {
    when (action) {
        PlayerDrawerAction.DECODER -> {
            dismissDrawerExpectingReopen(dismiss); pickDecoder()
        }
        PlayerDrawerAction.PREFERRED_DECODER -> {
            dismissDrawerExpectingReopen(dismiss); pickPreferredDecoderMode()
        }
        PlayerDrawerAction.SOFTWARE_FALLBACKS -> {
            dismissDrawerExpectingReopen(dismiss); pickSoftwareDecodeFallbacks()
        }
        PlayerDrawerAction.ASPECT -> {
            dismissDrawerExpectingReopen(dismiss)
            openAspectMenu { /* aspect dialog owns its restore via pauseForDialog */ }
        }
        PlayerDrawerAction.DEINTERLACING -> {
            dismissDrawerExpectingReopen(dismiss); pickVideoDeinterlacing()
        }
        else -> Unit
    }
}

private fun MPVActivity.handleAudioSubtitleDrawerAction(
    action: PlayerDrawerAction,
    dismiss: () -> Unit,
) {
    when (action) {
        PlayerDrawerAction.AUDIO_TRACK -> {
            dismissDrawerExpectingReopen(dismiss); pickAudio()
        }
        PlayerDrawerAction.OPEN_AUDIO -> {
            openExternalAudioFromDrawer(dismiss)
        }
        PlayerDrawerAction.AUDIO_DELAY -> {
            dismissDrawerExpectingReopen(dismiss)
            showAudioDelayPicker(pauseForDialog())
        }
        PlayerDrawerAction.SUB_TRACK -> {
            dismissDrawerExpectingReopen(dismiss); pickSub()
        }
        PlayerDrawerAction.OPEN_SUB -> {
            openExternalSubFromDrawer(dismiss)
        }
        PlayerDrawerAction.SEARCH_SUBTITLES -> {
            dismissDrawerExpectingReopen(dismiss)
            openOpenSubtitlesSearch { if (!isFinishing && !isDestroyed) reopenDrawerIfPending() }
        }
        PlayerDrawerAction.SUB_DELAY -> {
            dismissDrawerExpectingReopen(dismiss)
            showSubDelayPicker(keepPlaybackForDialog())
        }
        PlayerDrawerAction.SUB_SEEK_PREV -> mpvCommand(arrayOf("sub-seek", "-1"))
        PlayerDrawerAction.SUB_SEEK_NEXT -> mpvCommand(arrayOf("sub-seek", "1"))
        else -> Unit
    }
}

private fun MPVActivity.handlePlaybackDrawerAction(
    action: PlayerDrawerAction,
    dismiss: () -> Unit,
) {
    when (action) {
        PlayerDrawerAction.PLAYLIST -> {
            dismissDrawerExpectingReopen(dismiss); openPlaylistMenu(pauseForDialog())
        }
        PlayerDrawerAction.PLAYBACK_SPEED -> {
            dismissDrawerExpectingReopen(dismiss); pickSpeed()
        }
        PlayerDrawerAction.CHAPTER_PICKER -> {
            dismissDrawerExpectingReopen(dismiss); showChapterPickerDialog()
        }
        PlayerDrawerAction.CHAPTER_PREV -> {
            seekChapterRelative(-1); dismiss()
        }
        PlayerDrawerAction.CHAPTER_NEXT -> {
            seekChapterRelative(1); dismiss()
        }
        PlayerDrawerAction.SEEK_STEP -> {
            dismissDrawerExpectingReopen(dismiss); pickSeekStep()
        }
        else -> Unit
    }
}

private fun MPVActivity.openExternalAudioFromDrawer(dismiss: () -> Unit) {
    dismissDrawerExpectingReopen(dismiss)
    eventUiHandler.post {
        pickLocalFile(R.string.open_external_audio, PickedFileKind.AUDIO) { file ->
            file?.let { addExternalTrack("audio-add", it) }
            reopenDrawerIfPending()
        }
    }
}

private fun MPVActivity.openExternalSubFromDrawer(dismiss: () -> Unit) {
    dismissDrawerExpectingReopen(dismiss)
    eventUiHandler.post {
        pickLocalFile(R.string.open_external_sub, PickedFileKind.SUBTITLE) { file ->
            file?.let { addExternalTrack("sub-add", it) }
            reopenDrawerIfPending()
        }
    }
}
