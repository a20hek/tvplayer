package app.mpvnova.player

import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import android.util.Log
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File

/** Lifecycle-stage helpers for [MPVActivity] — keeps the override bodies short. */

internal fun MPVActivity.setupRootView() {
    binding = app.mpvnova.player.databinding.PlayerBinding.inflate(layoutInflater)
    setContentView(binding.root)
    isTvUiMode = (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION
    hideControls()
}

@Suppress("DEPRECATION")
internal fun MPVActivity.suppressPlayerActivityTransition() {
    window.setWindowAnimations(0)
    overridePendingTransition(0, 0)
}

internal fun MPVActivity.setupImmersiveWindow() {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val insetsController = WindowCompat.getInsetsController(window, window.decorView)
    insetsController.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
}

internal fun MPVActivity.startPlayerForFile(file: File) {
    // libass reads this file when mpv starts.
    Utils.prepareSubtitleFonts(this)
    val initialized = player.initialize(filesDir.path, cacheDir.path) {
        player.addObserver(mpvEventObserver)
        addMpvLogObserver(mpvLogObserver)
    }
    if (!initialized) {
        showToast(getString(R.string.error_player_already_active))
        closePlayer()
        return
    }
    applySavedSubtitleDefaults()
    applySavedDelayDefaults()
    prepareLocalAutoNext(file)
    prepareDecoderForFileLoad(file.path)
    applyPreLoadResumePlaybackPolicy()
    player.playFile(file.path)
    mediaSession = initMediaSession()
    setupAudioSessionId()
    audioSession.registerBluetoothAudioDelayWatcher(eventUiHandler) {
        applyBluetoothAudioDelayForRoute()
    }
    volumeControlStream = STREAM_TYPE
}

private fun MPVActivity.setupAudioSessionId() {
    val manager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    audioSession.audioManager = manager
    val audioSessionId = manager.generateAudioSessionId()
    if (audioSessionId != AudioManager.ERROR)
        player.setAudioSessionId(audioSessionId)
    else
        Log.w(MPV_ACTIVITY_TAG, "AudioManager.generateAudioSessionId() returned error")
}

/** onDestroy: drop scheduled callbacks + clear coalescing flags. */
internal fun MPVActivity.cancelAllScheduledWork() {
    cancelTrackListUiRefresh()
    cancelPendingDpadLongClick()
    decoderFallback.onDestroy(eventUiHandler)
    overlayChrome.onDestroy(fadeHandler)
    dialogCache.invalidateAll()
    subtitleState.cancelControlsPositionUpdate(binding.controls)
    playbackSession.onDestroy()
    eventUiHandler.removeCallbacksAndMessages(null)
    fadeHandler.removeCallbacksAndMessages(null)
    // Self-reposting — if controls are visible at destroy it would otherwise
    // tick (and pin the activity) for the rest of the process lifetime.
    clockHandler.removeCallbacks(clockRunnable)
    timePosUiPending = false
    bufferUiPending = false
    metadataUiPending = false
    mediaSessionUpdatePending = false
}

internal fun MPVActivity.releaseMediaSession() {
    mediaSession?.let {
        it.isActive = false
        it.release()
    }
    mediaSession = null
}

internal fun MPVActivity.handleConfigurationChanged() {
    scheduleSubtitleControlsPositionUpdate()
    binding.outside.post { updatePlayerToastPlacement(animateMove = false) }
}
