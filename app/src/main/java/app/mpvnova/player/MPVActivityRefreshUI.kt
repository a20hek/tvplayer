package app.mpvnova.player

import android.view.View
import androidx.annotation.StringRes
import java.io.File

/** Lets the user pick one local file of this [kind], starting beside the playing file. */
internal fun MPVActivity.pickLocalFile(
    @StringRes titleRes: Int,
    kind: PickedFileKind,
    onResult: (File?) -> Unit,
) {
    val restore = keepPlaybackForDialog()
    supportFragmentManager.setFragmentResultListener(FilePickerDialogFragment.REQUEST_KEY, this) { key, result ->
        supportFragmentManager.clearFragmentResultListener(key)
        restore()
        onResult(FilePickerDialogFragment.pickedFile(result, kind))
    }
    FilePickerDialogFragment.show(
        fragmentManager = supportFragmentManager,
        title = getString(titleRes),
        kind = kind,
        defaultPath = currentMpvPath()?.let { File(it).parent },
    )
}

internal fun MPVActivity.refreshUi() {
    // Force-refresh the whole UI — used on activity resume.
    updatePlaybackStatus(psc.pause)
    updatePlaybackTimeline(psc.position, forceTextUpdate = true)
    updatePlaybackDuration(psc.duration)
    updateMetadataDisplay()
    updateDecoderButton()
    updateSpeedButton()
    player.loadTracks()
    updateChapterMarkers()
    updatePlayerControlVisibility()
}

internal fun MPVActivity.updateMetadataDisplay() {
    currentVideoTitle = resolveVideoTitle()
    updatePlayerTitleOverlay()
}

/** The chapter button only shows for files that have chapters. */
internal fun MPVActivity.updatePlayerControlVisibility() {
    binding.nextChapterBtn.setVisibilityIfChanged(
        if (playbackSession.cachedChapters.isNotEmpty()) View.VISIBLE else View.GONE,
    )
    val controls = dpadButtons()
    if (btnSelected >= controls.size) {
        btnSelected = controls.lastIndex
        updateSelectedDpadButton(controls)
    }
}
