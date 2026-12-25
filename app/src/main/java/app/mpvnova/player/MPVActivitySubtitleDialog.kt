package app.mpvnova.player

import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import kotlin.math.roundToLong

internal fun MPVActivity.configureSubPickerCallbacks(
    impl: MediaPickerDialog,
    dismissDialog: () -> Unit
) {
    impl.onItemClick = { index -> handleSubPickerItemClick(impl, index, dismissDialog) }
    impl.onSubScaleAdjust = { delta -> adjustSubScale(delta) }
    impl.onSubPosAdjust = { delta -> adjustSubPos(delta) }
    impl.onSecondaryPosAdjust = { delta -> adjustSecondaryPos(delta) }
    impl.onSecondarySubAdjust = { delta -> handleSecondarySubAdjust(impl, delta) }
    impl.onSecondarySubSwap = {
        swapPrimaryAndSecondarySub()
        impl.updateItems(buildSubItems())
    }
    impl.onSubFilterStatesRefresh = { currentSubFilterStates() }
}

private fun MPVActivity.handleSubPickerItemClick(
    impl: MediaPickerDialog,
    index: Int,
    dismissDialog: () -> Unit
) {
    val trackId = impl.items[index].tag as Int
    selectTrackForFile("sub", trackId)
    saveUserTrackPick("sub", trackId)
    dismissDialog()
    trackSwitchNotification { TrackData(trackId, "sub") }
}

private fun MPVActivity.handleSecondarySubAdjust(
    impl: MediaPickerDialog,
    delta: Int
): MediaPickerDialog.ValueState {
    val state = adjustSecondarySub(delta)
    impl.updateItems(buildSubItems())
    return state
}

internal fun MPVActivity.createSubPickerDialog(
    impl: MediaPickerDialog,
    restore: StateRestoreCallback,
    autoFocusInitialSelection: Boolean = true,
): AlertDialog {
    val delayValue = currentSubtitleDelayText()
    return with(AlertDialog.Builder(this)) {
        val inflater = LayoutInflater.from(context)
        setView(impl.buildView(inflater, subPickerOptions(delayValue, autoFocusInitialSelection)))
        setOnDismissListener {
            restore()
            if (!overlayChrome.trackPanelChildTransition) reopenDrawerIfPending()
        }
        create()
    }
}

private fun MPVActivity.subPickerOptions(
    delayValue: String,
    autoFocusInitialSelection: Boolean,
): MediaPickerDialog.Options {
    return MediaPickerDialog.Options(
        title = getString(R.string.dialog_title_subs),
        items = buildSubItems(),
        showDelay = true,
        delayText = delayValue,
        showSubFilters = true,
        initialSubScaleState = currentSubScaleState(),
        initialSubPosState = currentSubPosState(),
        initialSecondaryPosState = currentSecondaryPosState(),
        initialSecondarySubState = currentSecondarySubState(),
        showOnlineSubtitleSearch = SubtitleProviderSettings.isAnyProviderAvailable(this),
        showOnlineSubtitleDownloads = openSubtitles.hasDownloads,
        autoFocusInitialSelection = autoFocusInitialSelection,
    )
}

internal fun MPVActivity.currentSubtitleDelayText(): String {
    val delayMs = (psc.subDelay * MPV_MILLIS_PER_SECOND_DOUBLE).roundToLong()
    return formatAudioDelayMs(delayMs)
}

internal fun MPVActivity.refreshSubPickerAfterTrackChange(tracksChanged: Boolean = false) {
    if (tracksChanged) finishOpenSubtitlesRemovals()
    val picker = dialogCache.subtitlePickerDialog?.takeIf { it.isAttached } ?: return
    picker.downloadedSubtitlesVisible = openSubtitles.hasDownloads
    picker.updateItems(buildSubItems())
    val downloaded = openSubtitles.pendingFocus ?: return
    if (mpvGetPropertyString("current-tracks/sub/external-filename") == downloaded.absolutePath &&
        picker.items.any { it.tag == psc.sid && it.selected }) {
        openSubtitles.pendingFocus = null
        picker.focusInitialSelection()
    }
}
