package app.mpvnova.player

import android.app.Dialog
import android.view.View
import androidx.appcompat.app.AlertDialog

internal fun MPVActivity.capturePlayerChrome() = PlayerChromeSnapshot(
    controlsVisibility = binding.controls.visibility,
    topControlsVisibility = binding.topControls.visibility,
    titleVisibility = binding.playerTitleOverlay.visibility,
    timeInfoVisibility = binding.timeInfoPanel.visibility,
    selectedControlId = selectedDpadView(dpadButtons())?.id,
)

internal fun MPVActivity.hidePlayerChromeForDialog(animate: Boolean = false) {
    fadeHandler.removeCallbacks(fadeRunnable)
    listOf(
        binding.topControls,
        binding.controls,
        binding.playerTitleOverlay,
        binding.timeInfoPanel,
    ).forEach { view ->
        view.animate().setListener(null).cancel()
        if (animate && view.visibility == View.VISIBLE) {
            view.animate()
                .alpha(0f)
                .setDuration(PLAYER_CHROME_FADE_DURATION_MS)
                .withLayer()
                .withEndAction {
                    view.visibility = View.GONE
                    view.alpha = 1f
                    if (view === binding.controls) {
                        syncTimelineOverlayVisible()
                        updateSubtitleControlsPosition()
                    }
                }
                .start()
        } else {
            view.visibility = View.GONE
            view.alpha = 1f
            if (view === binding.controls) syncTimelineOverlayVisible()
        }
    }
    updateSubtitleControlsPosition()
}

internal fun MPVActivity.syncStackedPlayerDialogVisibility() {
    overlayChrome.pruneDismissedDialogs()
    StackedDialogManager.sync(this)
}

internal fun MPVActivity.registerStackedChildDialog(dialog: Dialog) {
    if (activityIsDestroying || isFinishing || isDestroyed || !dialog.isShowing) return
    overlayChrome.pruneDismissedDialogs()
    if (!overlayChrome.hasOpenDialog) return
    if (dialog !in overlayChrome.playerDialogStack) {
        overlayChrome.playerDialogStack += dialog
    }
    overlayChrome.topPlayerDialog = dialog
    StackedDialogManager.register(
        context = this,
        dialog = dialog,
        onClosed = { onPlayerDialogDetached(dialog) },
        onTopRestored = { repositionOverlayToast() },
    )
    rehostActivePlayerToast()
}

internal fun MPVActivity.onPlayerDialogDetached(dialog: Dialog) {
    overlayChrome.playerDialogStack.remove(dialog)
    if (overlayChrome.topPlayerDialog === dialog) {
        overlayChrome.topPlayerDialog = null
    }
    overlayChrome.pruneDismissedDialogs()
    if (overlayChrome.hasOpenDialog ||
        overlayChrome.drawerReopenPending ||
        overlayChrome.trackPanelChildTransition
    ) {
        if (overlayChrome.hasOpenDialog) {
            syncStackedPlayerDialogVisibility()
            rehostActivePlayerToast()
        }
        return
    }

    restorePlayerChromeSnapshotIfIdle()
    rehostActivePlayerToast()
}

internal fun MPVActivity.restorePlayerChromeSnapshotIfIdle() {
    val snapshot = overlayChrome.playerChromeSnapshot ?: return
    overlayChrome.playerChromeSnapshot = null
    listOf(
        binding.controls,
        binding.topControls,
        binding.playerTitleOverlay,
        binding.timeInfoPanel,
    ).forEach { view ->
        view.animate().setListener(null).cancel()
        if (view.alpha != 1f) view.alpha = 1f
    }
    binding.controls.visibility = snapshot.controlsVisibility
    syncTimelineOverlayVisible()
    binding.topControls.visibility = snapshot.topControlsVisibility
    binding.playerTitleOverlay.visibility = snapshot.titleVisibility
    binding.timeInfoPanel.visibility = snapshot.timeInfoVisibility
    updatePlayerControlVisibility()
    parkPlayerFrameworkFocus()
    updateSubtitleControlsPosition()
    refreshTimeInfoPanelVisibility()
    updatePlayerTitleOverlay()
    // Track updates can clear the selection while the controls are hidden by a panel.
    btnSelected = dpadButtons().indexOfFirst { it.id == snapshot.selectedControlId }
    updateSelectedDpadButton()
    refreshVisibleControlsTimeout()
}

internal fun MPVActivity.reopenDrawerIfNoParentDialog(dialog: AlertDialog) {
    if (overlayChrome.playerDialogStack.any { it !== dialog && it.isShowing }) return
    reopenDrawerIfPending()
}
private const val PLAYER_CHROME_FADE_DURATION_MS = 90L
