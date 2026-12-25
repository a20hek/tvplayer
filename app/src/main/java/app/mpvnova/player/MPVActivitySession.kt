package app.mpvnova.player

import androidx.preference.PreferenceManager.getDefaultSharedPreferences

internal fun MPVActivity.readSettings() {
    val prefs = getDefaultSharedPreferences(applicationContext)
    val values = prefs.all
    val getString: (String, Int) -> String = { key, defaultRes ->
        prefs.getString(key, null) ?: resources.getString(defaultRes)
    }

    readPlaybackSettings(prefs, values, getString)
    readSubtitleSettings(prefs)
}

private const val SETTINGS_WRITE_DEBOUNCE_MS = 250L

internal fun MPVActivity.writeSettings() {
    settingsWriteDirty = true
    eventUiHandler.removeCallbacks(writeSettingsRunnable)
    eventUiHandler.postDelayed(writeSettingsRunnable, SETTINGS_WRITE_DEBOUNCE_MS)
}

internal fun MPVActivity.writeSettingsNow(force: Boolean = false) {
    eventUiHandler.removeCallbacks(writeSettingsRunnable)
    if (!force && !settingsWriteDirty) return
    settingsWriteDirty = false
    val prefs = getDefaultSharedPreferences(applicationContext)

    with (prefs.edit()) {
        putBoolean("use_time_remaining", useTimeRemaining)

        putInt("sub_scale_level", subtitleState.subScaleLevel)
        putInt("sub_pos_pct", SUB_POSITION_STEPS[subtitleState.subPosLevel])
        putInt("secondary_sub_pos_pct", SUB_POSITION_STEPS[subtitleState.secondaryPosLevel])
        apply()
    }
}

internal fun MPVActivity.flushPendingSettingsWrites(forceSettings: Boolean = false) {
    writeSettingsNow(force = forceSettings)
}

internal fun MPVActivity.onPeriodicSaveTick() {
    val currentSec = psc.positionSec
    if (!psc.pause || currentSec != playbackSession.lastPeriodicSavedPositionSec) {
        // Both writes no-op when there's nothing to save.
        savePosition(sync = false)
        recordPlaybackProgress(psc.position, psc.duration)
        playbackSession.lastPeriodicSavedPositionSec = currentSec
    }
}

/** Puts the file that just loaded at the top of Recents. */
internal fun MPVActivity.recordPlaybackStarted() = synchronized(playbackSession.fileReplacementLock) {
    val path = playbackSession.lastStartedMpvPath ?: return@synchronized
    val resumes = playbackSession.shouldSavePosition && !playbackSession.explicitStartFromBeginning
    playbackSession.explicitStartFromBeginning = false
    val positionMs = currentPositionMs().takeIf { resumes && it >= RecentHistoryStore.MIN_RESUME_POSITION_MS } ?: 0L
    val item = RecentHistoryItem(path, positionMs, currentDurationMs(), System.currentTimeMillis())
    RecentHistoryStore.upsertAsync(applicationContext, item, preserveExistingPositionIfZero = resumes)
    if (positionMs > 0L) WatchedStatusStore.recordProgressAsync(applicationContext, item, completed = false)
}

/** Stores where the current file is, in Recents and in the watched marks. */
internal fun MPVActivity.recordPlaybackProgress(
    positionMs: Long,
    durationMs: Long,
    completed: Boolean = false,
) = synchronized(playbackSession.fileReplacementLock) {
    val path = playbackSession.lastStartedMpvPath
    val alreadyStored = playbackSession.progressClosed && !completed
    if (path == null || !playbackSession.initialFileLoadApplied || alreadyStored) return@synchronized
    val keptPositionMs = when {
        completed || !playbackSession.shouldSavePosition -> 0L
        positionMs < RecentHistoryStore.MIN_RESUME_POSITION_MS -> 0L
        durationMs > 0L -> positionMs.coerceAtMost(durationMs)
        else -> positionMs
    }
    val item = RecentHistoryItem(path, keptPositionMs, durationMs, System.currentTimeMillis())
    if (completed) {
        mpvCommand(arrayOf("delete-watch-later-config", path))
        RecentHistoryStore.removeAsync(applicationContext, path)
    } else {
        RecentHistoryStore.upsertAsync(applicationContext, item)
    }
    WatchedStatusStore.recordProgressAsync(applicationContext, item, completed)
}

/** Stores the final position of a file that is about to be left, by closing or by opening another. */
internal fun MPVActivity.closePlaybackProgress() {
    val positionMs = currentPositionMs()
    val durationMs = currentDurationMs()
    val completed = playbackSession.initialFileLoadApplied && isPlaybackComplete(positionMs, durationMs)
    if (!completed) savePosition()
    recordPlaybackProgress(positionMs, durationMs, completed)
    playbackSession.progressClosed = true
}

internal fun isPlaybackComplete(positionMs: Long, durationMs: Long): Boolean {
    if (durationMs <= 0L || positionMs <= 0L)
        return false
    val completionWindowMs = minOf(RESUME_NEAR_END_MS, durationMs / 10L)
        .coerceAtLeast(1L)
    return positionMs >= durationMs - completionWindowMs
}

internal fun MPVActivity.currentPositionMs(): Long {
    return mpvGetPropertyDouble("time-pos/full")
        ?.times(MPV_MILLIS_PER_SECOND_DOUBLE)
        ?.toLong()
        ?: psc.position
}

internal fun MPVActivity.currentDurationMs(): Long {
    return mpvGetPropertyDouble("duration/full")
        ?.times(MPV_MILLIS_PER_SECOND_DOUBLE)
        ?.toLong()
        ?: psc.duration
}

internal fun MPVActivity.applyPreLoadResumePlaybackPolicy() =
    synchronized(playbackSession.fileReplacementLock) {
        val suppress = playbackSession.suppressWatchLaterResumeForNextLoad || !playbackSession.shouldSavePosition
        playbackSession.suppressWatchLaterResumeForNextLoad = false
        if (suppress) {
            if (playbackSession.savedResumePlaybackOption == null) {
                playbackSession.savedResumePlaybackOption =
                    mpvGetPropertyBoolean("resume-playback") ?: true
            }
            mpvSetPropertyBoolean("resume-playback", false)
        } else {
            restoreWatchLaterResumeAfterLoad()
        }
    }

internal fun MPVActivity.restoreWatchLaterResumeAfterLoad() =
    synchronized(playbackSession.fileReplacementLock) {
        if (!playbackSession.shouldSavePosition) return@synchronized
        val saved = playbackSession.savedResumePlaybackOption ?: return@synchronized
        playbackSession.savedResumePlaybackOption = null
        mpvSetPropertyBoolean("resume-playback", saved)
    }

internal fun MPVActivity.savePosition(sync: Boolean = true) {
    if (!playbackSession.shouldSavePosition) return
    val eofReached = if (sync) mpvGetPropertyBoolean("eof-reached") == true else psc.eofReached
    if (eofReached) return
    // Never persist the temporary player-bar subtitle lift into mpv's watch-later config.
    val liftedForControls = subtitleState.subtitleControlsOffsetPercent != 0
    if (liftedForControls) {
        if (!sync) return
        val basePosition = SUB_POSITION_STEPS[subtitleState.subPosLevel]
            .coerceIn(SUB_POSITION_MIN_PERCENT, SUB_POSITION_MAX_PERCENT)
        mpvSetPropertyInt("sub-pos", basePosition)
    }
    if (sync) {
        mpvCommand(arrayOf("write-watch-later-config"))
    } else {
        mpvCommandFireAndForget("write-watch-later-config")
    }
    if (liftedForControls && !isFinishing) {
        applySubPosProperty()
    }
}
