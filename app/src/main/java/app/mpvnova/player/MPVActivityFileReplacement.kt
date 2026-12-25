package app.mpvnova.player

import android.content.Intent
import java.io.File

internal fun MPVActivity.handleNewIntent(intent: Intent) {
    val file = playableFileFrom(intent) ?: return
    synchronized(playbackSession.fileReplacementLock) {
        // Store the outgoing file once, not again under an intent that never got to play.
        if (!playbackSession.suppressEndFileFinishForReplace) closePlaybackProgress()
        playbackSession.fileReplacementGeneration++
        playbackSession.suppressEndFileFinishForReplace = true
        playbackSession.pendingReplacementEntryId = null
        prepareStartPosition(intent)
    }
    applySavedSubtitleDefaults()
    applySavedDelayDefaults()
    prepareDecoderForFileLoad(file.path)
    loadReplacementFile(file)
}

private fun MPVActivity.loadReplacementFile(file: File) =
    synchronized(playbackSession.fileReplacementLock) {
        player.clearPendingPlayFile()
        prepareLocalAutoNext(file)
        applyPreLoadResumePlaybackPolicy()
        // Read the command result atomically, before redirects can change the playlist.
        playbackSession.pendingReplacementEntryId = mpvLoadReplacementFile(file.path)
    }

internal fun MPVActivity.shouldHandleMpvStartFile(entryId: Long?): Boolean =
    synchronized(playbackSession.fileReplacementLock) {
        if (!playbackSession.suppressEndFileFinishForReplace) return@synchronized true
        val expectedEntry = playbackSession.pendingReplacementEntryId ?: return@synchronized false
        val matches = expectedEntry < 0L || entryId == null || entryId == expectedEntry
        if (matches) {
            playbackSession.pendingReplacementEntryId = null
            playbackSession.suppressEndFileFinishForReplace = false
        }
        matches
    }

internal fun MPVActivity.handleMpvFileEvent(
    eventId: Int,
    entryId: Long?,
    endFileReason: Long? = null,
) = synchronized(playbackSession.fileReplacementLock) {
    if (eventId == MpvEvent.MPV_EVENT_START_FILE && !shouldHandleMpvStartFile(entryId))
        return@synchronized
    // An intermediate file may finish loading while a newer replacement is queued.
    // Its callbacks must not consume the incoming resume state or hide its loader.
    if (playbackSession.suppressEndFileFinishForReplace &&
        (eventId == MpvEvent.MPV_EVENT_FILE_LOADED || eventId == MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
    ) return@synchronized
    handleMpvEvent(eventId, endFileReason)
}
