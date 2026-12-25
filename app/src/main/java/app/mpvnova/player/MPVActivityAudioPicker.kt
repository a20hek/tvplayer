package app.mpvnova.player

internal fun MPVActivity.configureAudioPickerCallbacks(
    impl: MediaPickerDialog,
    tracks: List<MPVView.Track>,
    dismiss: () -> Unit,
) {
    impl.onItemClick = { idx ->
        val trackId = tracks[idx].mpvId
        selectTrackForFile("audio", trackId)
        saveUserTrackPick("audio", trackId)
        dismiss()
        trackSwitchNotification { TrackData(trackId, "audio") }
    }
}

internal fun MPVActivity.audioPickerOptions(
    items: List<MediaPickerDialog.Item>,
    autoFocusInitialSelection: Boolean = true,
): MediaPickerDialog.Options = MediaPickerDialog.Options(
    title = getString(R.string.dialog_title_audio),
    items = items,
    isAudio = true,
    showDelay = true,
    delayText = formatAudioDelayMs(currentAudioDelayMs()),
    autoFocusInitialSelection = autoFocusInitialSelection,
)
