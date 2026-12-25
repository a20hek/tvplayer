package app.mpvnova.player

import androidx.preference.PreferenceManager.getDefaultSharedPreferences

internal fun MPVActivity.handleDrawerPreferenceChange(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference.group) {
        PlayerDrawerPreferenceGroup.AUTOPAUSE -> handleDrawerAutopausePreference(preference, newValue)
        PlayerDrawerPreferenceGroup.INTERFACE -> handleDrawerInterfacePreference(preference, newValue)
        PlayerDrawerPreferenceGroup.VIDEO -> handleDrawerVideoPreference(preference, newValue)
        PlayerDrawerPreferenceGroup.PLAYBACK -> handleDrawerPlaybackPreference(preference, newValue)
    }
}

private fun MPVActivity.handleDrawerAutopausePreference(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference) {
        PlayerDrawerPreference.AUTOPAUSE_CONTROLS -> {
            autoPauseControlsOverlayEnabled = newValue
            if (!newValue) controlsOverlayAutoPaused = false
        }
        PlayerDrawerPreference.AUTOPAUSE_HI10P -> {
            autoPauseHi10pEnabled = newValue
            if (!newValue) controlsOverlayAutoPaused = false
        }
        else -> Unit
    }
}

private fun MPVActivity.handleDrawerInterfacePreference(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference) {
        PlayerDrawerPreference.KEEP_CONTROLS_VISIBLE -> keepControlsVisibleWhilePaused = newValue
        PlayerDrawerPreference.DPAD_UP_JUMPS_TOP -> dpadUpJumpsToTopControls = newValue
        PlayerDrawerPreference.SHOW_TITLE_ON_PAUSE,
        PlayerDrawerPreference.SHOW_CLOCK,
        PlayerDrawerPreference.SHOW_CLOCK_ON_PAUSE,
        PlayerDrawerPreference.CLOCK_24_HOUR ->
            handleDrawerTitleAndClockPreference(preference, newValue)
        PlayerDrawerPreference.BACK_HIDES_CONTROLS,
        PlayerDrawerPreference.EXIT_DOUBLE_BACK ->
            handleDrawerBackPreference(preference, newValue)
        PlayerDrawerPreference.HIDE_CONTROLS_WHILE_SEEKING -> hideControlsWhileSeeking = newValue
        PlayerDrawerPreference.MINIMAL_SEEKBAR_WHILE_SEEKING -> {
            minimalSeekbarWhileSeeking = newValue
            if (!newValue) hideMinimalSeekOverlay()
        }
        else -> Unit
    }
}

private fun MPVActivity.handleDrawerTitleAndClockPreference(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference) {
        PlayerDrawerPreference.SHOW_TITLE_ON_PAUSE -> {
            showTitleOnPause = newValue
            updatePlayerTitleOverlay()
        }
        PlayerDrawerPreference.SHOW_CLOCK -> {
            showClockOverlay = newValue
            refreshUi()
        }
        PlayerDrawerPreference.SHOW_CLOCK_ON_PAUSE -> {
            showClockOnPause = newValue
            refreshTimeInfoPanelVisibility()
        }
        PlayerDrawerPreference.CLOCK_24_HOUR -> {
            force24HourClock = newValue
            clockFormatter = null
            clockFormatterIs24 = null
            updateClockInfo(force = true)
        }
        else -> Unit
    }
}

private fun MPVActivity.handleDrawerBackPreference(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference) {
        PlayerDrawerPreference.BACK_HIDES_CONTROLS -> backHidesControlsFirst = newValue
        PlayerDrawerPreference.EXIT_DOUBLE_BACK -> exitWithDoubleBack = newValue
        else -> Unit
    }
    lastBackPressMs = 0L
}

private fun MPVActivity.handleDrawerVideoPreference(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference) {
        PlayerDrawerPreference.DECODER_AUTO_FALLBACK -> handleDrawerAutoFallbackChange(newValue)
        PlayerDrawerPreference.HI10P_FALLBACK -> handleDrawerHi10pFallbackChange(newValue)
        PlayerDrawerPreference.LOW_QUALITY_DECODING -> player.applyFastDecodePreference(newValue)
        else -> Unit
    }
    if (preference == PlayerDrawerPreference.DECODER_AUTO_FALLBACK) {
        refreshDrawerRowsIfVisible(DrawerTab.VIDEO)
    }
}

private fun MPVActivity.handleDrawerAutoFallbackChange(enabled: Boolean) {
    decoderFallback.autoDecoderFallback = enabled
    if (enabled) {
        decoderFallback.sessionDecoderMode = null
        syncSoftwareFallbackCodecSettings()
        player.applyNativeDecoderFallbackPolicy(player.currentDecoderMode)
        maybeApplyHi10pFallback()
        maybeApplyInterlacedFallback()
        updateDecoderButton()
        return
    }
    player.decoderState.implicitHi10pDefaultSoftwareActive = false
    decoderFallback.preferredDecoderMode = normalizedPreferredDecoderMode(decoderFallback.preferredDecoderMode)
    getDefaultSharedPreferences(applicationContext)
        .edit()
        .putString("preferred_decoder_mode", decoderFallback.preferredDecoderMode)
        .apply()
    decoderFallback.sessionDecoderMode = decoderFallback.preferredDecoderMode
    decoderFallback.gpuNextFallbackState.reset()
    player.applyDecoderMode(decoderFallback.preferredDecoderMode)
    syncSoftwareFallbackCodecSettings()
    updateDecoderButton()
}

private fun MPVActivity.handleDrawerHi10pFallbackChange(enabled: Boolean) {
    decoderFallback.hi10pFallbackEnabled = enabled
    if (!enabled) {
        player.decoderState.implicitHi10pDefaultSoftwareActive = false
    }
    player.applyNativeDecoderFallbackPolicy(decoderFallback.sessionDecoderMode ?: player.currentDecoderMode)
    if (enabled && decoderFallback.sessionDecoderMode == null) {
        maybeApplyHi10pFallback()
    } else if (!enabled) {
        updateDecoderButton()
    }
}

private fun MPVActivity.handleDrawerPlaybackPreference(
    preference: PlayerDrawerPreference,
    newValue: Boolean,
) {
    when (preference) {
        PlayerDrawerPreference.SAVE_POSITION -> {
            playbackSession.shouldSavePosition = newValue
            applyPreLoadResumePlaybackPolicy()
        }
        PlayerDrawerPreference.FAST_SEEK -> applyFastSeek(newValue)
        PlayerDrawerPreference.PLAYLIST_EXIT_WARNING -> playbackSession.playlistExitWarning = newValue
        else -> Unit
    }
}
