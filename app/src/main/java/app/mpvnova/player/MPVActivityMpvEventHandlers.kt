package app.mpvnova.player

import android.os.SystemClock

internal fun MPVActivity.handleMpvEvent(eventId: Int, endFileReason: Long? = null) {
    when (eventId) {
        MpvEvent.MPV_EVENT_END_FILE -> handleMpvEndFile(endFileReason)
        MpvEvent.MPV_EVENT_SHUTDOWN -> {
            resetChapterCache()
            markPlaybackEnded()
            closePlayer()
        }
        MpvEvent.MPV_EVENT_START_FILE -> handleMpvStartFile()
        MpvEvent.MPV_EVENT_FILE_LOADED -> handleMpvFileLoaded()
        MpvEvent.MPV_EVENT_AUDIO_RECONFIG -> handleMpvAudioReconfig()
        MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> handleMpvPlaybackRestart()
    }
}

private fun MPVActivity.handleMpvAudioReconfig() {
    clearPassthroughPendingIfSettled()
    reconcileAudioPassthroughForCurrentTrack()
}

private fun MPVActivity.handleMpvPlaybackRestart() {
    if (firstPlaybackRestartMs == 0L) {
        firstPlaybackRestartMs = SystemClock.uptimeMillis()
        eventUiHandler.post {
            if (!activityIsDestroying && !isDestroyed) window.setBackgroundDrawable(null)
        }
        schedulePlayerPanelPrewarm()
    }
    // First frame from the rebuilt decoder — flush A/V/subs via tiny seek, then unpause.
    decoderFallback.onPlaybackRestart(eventUiHandler)
    // Decoder/AO format is now known (or there is no selected audio track):
    // keep a bitstream at normal speed and pitch, or restore them for PCM.
    clearPassthroughPendingIfSettled()
    reconcileAudioPassthroughForCurrentTrack()
}

private fun MPVActivity.handleMpvEndFile(endFileReason: Long?) {
    player.trackSnapshot = emptyList()
    resetChapterCache()
    // A new intent that replaced the file stops the outgoing one with an END_FILE.
    // Its progress was saved before switching to the incoming file.
    val replacedOutgoingFile = synchronized(playbackSession.fileReplacementLock) {
        val replaced = playbackSession.suppressEndFileFinishForReplace
        if (!replaced) {
            playbackSession.clearOnloadQueues()
            val positionMs = currentPositionMs()
            val durationMs = currentDurationMs()
            val completed = when (endFileReason) {
                END_REASON_ERROR -> false
                END_REASON_EOF -> true
                else -> isPlaybackComplete(positionMs, durationMs)
            }
            recordPlaybackProgress(positionMs, durationMs, completed)
            playbackSession.progressClosed = true
            playbackSession.lastStartedMpvPath = null
        }
        psc.eof()
        replaced
    }
    updateMediaSession()
    if (!replacedOutgoingFile) {
        restoreWatchLaterResumeAfterLoad()
        markPlaybackEnded()
    }
}

private fun MPVActivity.handleMpvStartFile() {
    player.trackSnapshot = emptyList()
    val path = currentMpvPath()
    val restoreDecoderAfterFailure = decoderFallback.onStartFile(path, eventUiHandler, player)
    resetChapterCache()
    psc.update("demuxer-cache-time")
    psc.update("eof-reached", false)
    eventUiHandler.post {
        updatePlaybackBuffer()
        closeOpenSubtitlesSearch(restorePlayback = false)
        releaseOpenSubtitlesPlaybackFiles()
    }
    playbackSession.preloadedTracksApplied = false
    playbackSession.prePlaybackSetupApplied = false
    playbackSession.initialFileLoadApplied = false
    playbackSession.lastStartedMpvPath = path
    playbackSession.playbackEnded = false
    playbackSession.progressClosed = false
    playbackSession.lastPeriodicSavedPositionSec = Int.MIN_VALUE
    currentTrackSeriesKey = null
    currentAspectSeriesKey = null
    currentSubDelaySeriesKey = null
    controlsOverlayAutoPaused = false
    resetPlaybackSeekState()
    currentFileName = MediaTitleResolver.fileNameFromPath(path)
    currentVideoTitle = resolveVideoTitle()
    eventUiHandler.post {
        updateMetadataDisplay()
        refreshTimeInfoPanelVisibility()
    }
    reconcileDecoderStateForStartFile(path, restoreDecoderAfterFailure)
    // Reset speed and pitch before the new track selects ad_spdif;
    // PCM tracks restore the captured values after format detection.
    prepareAudioPassthroughForFileLoad()
    addAutomaticSubtitleOptions(path)
    runOnloadCommands()
    playbackSession.playbackHasStarted = true
}

private fun MPVActivity.reconcileDecoderStateForStartFile(
    path: String?,
    restoreDecoderAfterFailure: Boolean,
) {
    player.onStartFileSurfaceVoReset()
    if (decoderFallback.automaticHi10pFallbackPath != null &&
        decoderFallback.automaticHi10pFallbackPath != path
    ) {
        restoreDecoderAfterAutomaticHi10pFallback()
    } else if (restoreDecoderAfterFailure) {
        player.applyDefaultDecoderForFileLoad()
    }
    applySessionDecoderModeIfNeeded()
    syncSoftwareFallbackCodecSettings()
}

private fun MPVActivity.runOnloadCommands() {
    // Defer automatically discovered local tracks until the real media loads: a
    // generated playlist can redirect and START_FILE again for the same filename.
    val commands = playbackSession.onloadCommands.filterNot {
        it.firstOrNull() == "sub-add" && it in playbackSession.automaticSubtitleCommands
    }.toTypedArray()
    // Keep launch options through playlist redirects; mpv resets file-local
    // options between the redirecting entry and its actual media target.
    for (command in commands) {
        mpvCommand(command)
    }
}

internal fun MPVActivity.handleMpvOnPreloadedHook() = synchronized(playbackSession.fileReplacementLock) {
    if (playbackSession.suppressEndFileFinishForReplace) return@synchronized
    val localSubtitles = playbackSession.automaticSubtitleCommands.filter {
        it.firstOrNull() == "sub-add"
    }
    playbackSession.automaticSubtitleCommands.clear()
    // Add confined local subtitle files before mpv selects tracks so track selection runs once.
    localSubtitles.forEach { mpvCommand(it) }
    player.trackSnapshot = emptyList()
    applyFileTrackSelections(preSelect = true)
    probeH264CharacteristicsOnPreload()
    playbackSession.preloadedTracksApplied = true
}

internal fun MPVActivity.handleMpvOnLoadedHook() = synchronized(playbackSession.fileReplacementLock) {
    if (playbackSession.suppressEndFileFinishForReplace) return@synchronized
    applySeriesAspectRatio()
    applySeriesSubDelay()
    // The loaded hook runs before mpv reinitializes the audio chain.
    prepareAudioPassthroughForFileLoad()
    // Reconcile sub-pos after watch-later loads so a previously saved controls lift cannot stick.
    applySubPosProperty()
    playbackSession.prePlaybackSetupApplied = true
}

private fun MPVActivity.handleMpvFileLoaded() {
    playbackSession.chapterCache.fileLoaded = true
    restoreWatchLaterResumeAfterLoad()
    val localSubtitles = playbackSession.automaticSubtitleCommands.filter {
        it.firstOrNull() == "sub-add"
    }
    playbackSession.clearOnloadQueues()
    if (!playbackSession.preloadedTracksApplied) {
        // Fallback when hooks did not run (e.g. legacy runtime).
        localSubtitles.forEach { mpvCommand(it) }
        applyFileTrackSelections()
    }
    if (!playbackSession.prePlaybackSetupApplied) {
        applySeriesAspectRatio()
        applySeriesSubDelay()
        // Reconcile sub-pos after watch-later loads so a previously saved controls lift cannot stick.
        applySubPosProperty()
    }
    playbackSession.initialFileLoadApplied = true
    // Warm Hi10P detection off the UI thread so controls-overlay autopause never blocks UI.
    player.isHi10pH264Video()
    recordPlaybackStarted()
    eventUiHandler.post { updateSubtitleControlsPosition() }
}
