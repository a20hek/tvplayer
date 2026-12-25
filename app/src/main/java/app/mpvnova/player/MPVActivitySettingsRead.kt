package app.mpvnova.player

import android.content.SharedPreferences
import kotlin.math.abs

internal fun MPVActivity.readPlaybackSettings(
    prefs: SharedPreferences,
    values: Map<String, *>,
    getString: (String, Int) -> String
) {
    noUIPauseMode = getString("no_ui_pause", R.string.pref_no_ui_pause_default)
    val nextSavePosition = prefs.getBoolean("save_position", true)
    val savePositionChanged = nextSavePosition != playbackSession.shouldSavePosition
    playbackSession.shouldSavePosition = nextSavePosition
    if (savePositionChanged && MpvRuntimeOwnership.isOwnedBy(player)) {
        applyPreLoadResumePlaybackPolicy()
    }
    seekStepMs = readSeekStepSeconds(prefs) * MILLIS_PER_SECOND_LONG
    readDelayDefaults(prefs)
    val nextFastSeek = prefs.getBoolean("fast_seek_enabled", false)
    if (MpvRuntimeOwnership.isOwnedBy(player) && nextFastSeek != fastSeekEnabled) {
        applyFastSeek(nextFastSeek)
    } else {
        fastSeekEnabled = nextFastSeek
    }
    readPlayerUiSettings(prefs)
    useTimeRemaining = prefs.getBoolean("use_time_remaining", false)
    playbackSession.playlistExitWarning = prefs.getBoolean("playlist_exit_warning", true)
    readDecoderSettings(prefs)
    autoPauseControlsOverlayEnabled = prefs.getBoolean("autopause_controls_overlay", false)
    autoPauseHi10pEnabled = prefs.autoPauseHi10pEnabled()
}

private fun MPVActivity.readDecoderSettings(prefs: SharedPreferences) {
    val wasAutoFallback = decoderFallback.autoDecoderFallback
    decoderFallback.autoDecoderFallback = prefs.getBoolean("decoder_auto_fallback", true)
    if (!wasAutoFallback && decoderFallback.autoDecoderFallback) {
        decoderFallback.sessionDecoderMode = null
    }
    decoderFallback.hi10pFallbackEnabled = prefs.hi10pFallbackEnabled()
    decoderFallback.mpeg2SoftwareFallbackEnabled = prefs.mpeg2SoftwareFallbackEnabled()
    decoderFallback.mpeg4SoftwareFallbackEnabled = prefs.mpeg4SoftwareFallbackEnabled()
    decoderFallback.interlacedSoftwareFallbackEnabled = prefs.interlacedSoftwareFallbackEnabled()
    decoderFallback.preferredDecoderMode = prefs.getString("preferred_decoder_mode", "") ?: ""
    if (MpvRuntimeOwnership.isOwnedBy(player)) {
        syncSoftwareFallbackCodecSettings()
    }
}

private fun MPVActivity.readDelayDefaults(prefs: SharedPreferences) {
    audioSession.savedAudioDelayMs = prefs.getLong(PREF_AUDIO_DELAY_MS, 0L)
    audioSession.savedSubDelayMs = prefs.getLong(PREF_SUB_DELAY_MS, 0L)
    audioSession.savedSecondarySubDelayMs = prefs.getLong(PREF_SECONDARY_SUB_DELAY_MS, 0L)
    audioSession.bluetoothAudioDelayMs = prefs.getLong(PREF_BLUETOOTH_AUDIO_DELAY_MS, 0L)
}

private fun readSeekStepSeconds(prefs: SharedPreferences): Long {
    return (
        prefs.getString("seek_step_seconds", SEEK_STEP_DEFAULT_SEC.toString())?.toLongOrNull()
            ?: SEEK_STEP_DEFAULT_SEC.toLong()
        ).coerceIn(SEEK_STEP_MIN_SEC.toLong(), SEEK_STEP_MAX_SEC.toLong())
}

internal fun MPVActivity.readSubtitleSettings(prefs: SharedPreferences) {
    subtitleState.subScaleLevel = prefs.getInt("sub_scale_level", DEFAULT_SUB_SCALE_INDEX)
        .coerceIn(0, SUB_SCALE_STEPS.lastIndex)
    subtitleState.subPosLevel = nearestSubPositionIndex(
        prefs.getInt("sub_pos_pct", DEFAULT_SUB_POSITION_PERCENT)
    )
    subtitleState.secondaryPosLevel = nearestSubPositionIndex(
        prefs.getInt("secondary_sub_pos_pct", DEFAULT_SECONDARY_SUB_POSITION_PERCENT)
    )
}

private fun nearestSubPositionIndex(percent: Int): Int =
    SUB_POSITION_STEPS.indices.minBy { index -> abs(SUB_POSITION_STEPS[index] - percent) }
