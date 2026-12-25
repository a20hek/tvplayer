package app.mpvnova.player

import app.mpvnova.player.databinding.PlayerBinding
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.media.session.MediaSession
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat

typealias StateRestoreCallback = () -> Unit

@Suppress("TooManyFunctions") // Android lifecycle and input callbacks belong to the Activity.
class MPVActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(UiScale.wrap(newBase))
    }

    internal val eventUiHandler = Handler(Looper.getMainLooper())
    internal val fadeHandler = Handler(Looper.getMainLooper())
    internal val clockHandler = Handler(Looper.getMainLooper())
    internal val playbackSession = PlaybackSessionState(::onPeriodicSaveTick)
    internal val overlayChrome = PlayerOverlayChromeState(::hidePlayerToast)
    internal val dialogCache = PlayerDialogCache()
    internal val subtitleState = PlayerSubtitleState(::updateSubtitleControlsPosition)
    internal val audioPassthroughBypass = AudioPassthroughBypassState()
    internal val audioSession = AudioFocusDelayState(::onAudioFocusChange)
    internal val openSubtitles = OpenSubtitlesSessionState()
    internal var systemIs24HourFormat: Boolean? = null
    @Volatile internal var isTimelineOverlayVisible = false

    internal var activityIsStopped = false

    @Volatile
    internal var activityIsForeground = true
    @Volatile
    internal var activityIsDestroying = false
    internal var userIsOperatingSeekbar = false
    internal var pendingSeekbarSeekMs: Long? = null
    internal var pendingDpadSeekPreviewMs: Long? = null
    internal var lastDisplayedPlaybackSecond = Int.MIN_VALUE
    internal var lastSeekbarProgress = Int.MIN_VALUE
    internal var lastSeekbarUiUpdateMs = 0L
    internal var lastDpadSeekApplyMs = 0L
    internal var lastAppliedSeekMs = Long.MIN_VALUE
    internal var firstPlaybackRestartMs = 0L
    internal var lastClockInfoTick = Long.MIN_VALUE
    internal var lastDisplayedSpeed = Float.NaN
    @DrawableRes
    internal var lastPlayButtonIconRes = 0
    internal var cachedPlayDrawable: Drawable? = null
    internal var cachedPauseDrawable: Drawable? = null
    internal var settingsWriteDirty = false
    internal val writeSettingsRunnable = Runnable { writeSettingsNow() }

    // Coalesce ~60/sec time-pos bursts into one UI hop.
    @Volatile internal var timePosUiPending = false
    internal val timePosUiRunnable = Runnable {
        timePosUiPending = false
        if (!activityIsForeground) return@Runnable
        if (binding.controls.visibility != View.VISIBLE) return@Runnable
        if (!userIsOperatingSeekbar && pendingSeekbarSeekMs == null && pendingDpadSeekPreviewMs == null)
            updatePlaybackTimeline(psc.position)
    }
    @Volatile internal var bufferUiPending = false
    internal val bufferUiRunnable = Runnable {
        bufferUiPending = false
        if (activityIsForeground &&
            (binding.controls.visibility == View.VISIBLE || binding.seekOverlay.visibility == View.VISIBLE))
            updatePlaybackBuffer()
    }

    // TV/leanback mode — system-bar calls are no-ops but hitch the decoder.
    internal var isTvUiMode = false

    // Coalesce metadata bursts at file-load into one UI refresh.
    @Volatile internal var metadataUiPending = false
    internal val metadataUiRunnable = Runnable {
        metadataUiPending = false
        if (!activityIsForeground) return@Runnable
        updateMetadataDisplay()
    }

    // Coalesce MediaSession writes (each one ships a Parcel via IPC).
    @Volatile internal var mediaSessionUpdatePending = false
    internal val mediaSessionUpdateRunnable = Runnable {
        mediaSessionUpdatePending = false
        updateMediaSessionNow()
    }

    // Hi10p decoder fallback state and resync coordination.
    internal val decoderFallback = DecoderFallbackState(
        onResync = ::handleHi10pFallbackResync,
        onResumeTimeout = ::handleHi10pFallbackResumeTimeout,
    )

    internal val psc = Utils.PlaybackStateCache()
    internal var mediaSession: MediaSession? = null

    internal lateinit var binding: PlayerBinding
    internal val isBindingInitialized: Boolean get() = ::binding.isInitialized
    internal val lifecycleObserver = MpvActivityLifecycleObserver(this)
    internal val mpvEventObserver = MpvActivityEventObserver(this)
    internal val mpvLogObserver = MpvActivityLogObserver(this)

    internal val player get() = binding.player

    internal val seekBarChangeListener = createSeekBarChangeListener()

    internal val commitSeekbarSeekRunnable = Runnable {
        commitPendingSeekbarSeek()
    }

    internal val fadeRunnable: ControlsFadeRunnable = createControlsFadeRunnable()

    internal var seekOverlayFading = false

    internal val seekOverlayHideRunnable = Runnable {
        seekOverlayFading = true
        binding.seekOverlay.animate()
            .alpha(0f)
            .setDuration(CONTROLS_FADE_DURATION)
            .withLayer()
            .withEndAction {
                seekOverlayFading = false
                binding.seekOverlay.visibility = View.GONE
                syncTimelineOverlayVisible()
                updatePlayerToastPlacement()
            }
    }

    internal val clockRunnable = object : Runnable {
        override fun run() {
            updateClockInfo()
            val now = System.currentTimeMillis()
            val delay = CLOCK_TICK_INTERVAL_MS - (now % CLOCK_TICK_INTERVAL_MS)
            clockHandler.postDelayed(this, delay.coerceAtLeast(MIN_CLOCK_TICK_DELAY_MS))
        }
    }

    internal var noUIPauseMode = ""

    // D-pad seek: single-press step and "fast (keyframe) seek".
    internal var seekStepMs = SEEK_DEFAULT_DPAD_STEP_MS
    internal var fastSeekEnabled = false
    internal var fastSeekRestoreValue: String? = null

    internal var showClockOverlay = true
    internal var showClockOnPause = false
    internal var showTitleOnPause = false
    internal var force24HourClock = false
    internal var controlsDisplayTimeoutMs = DEFAULT_CONTROLS_DISPLAY_TIMEOUT
    internal var keepControlsVisibleWhilePaused = false
    internal var backHidesControlsFirst = false
    internal var exitWithDoubleBack = true
    internal var lastBackPressMs = 0L
    internal var dpadUpJumpsToTopControls = false
    internal var hideControlsWhileSeeking = false
    internal var minimalSeekbarWhileSeeking = false
    internal var useTimeRemaining = false
    internal val overlayTitleCache = OverlayTitleCache()
    internal var currentFileName: String? = null
    internal var currentVideoTitle: String? = null
    internal var currentTrackSeriesKey: String? = null
    internal var currentAspectSeriesKey: String? = null
    internal var currentSubDelaySeriesKey: String? = null
    internal val tmdbTitleController by lazy { TmdbTitleController(this) { updatePlayerTitleOverlay() } }

    // Autopause: pause while controls overlay is visible. Hi10P variant
    // defaults on for Shield (Hi10p SW can't share CPU with the UI).
    // controlsOverlayAutoPaused = we paused (vs user) → safe to auto-resume.
    internal var autoPauseControlsOverlayEnabled = false
    internal var autoPauseHi10pEnabled = false
    internal var controlsOverlayAutoPaused = false

    // Activity lifetime

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        suppressPlayerActivityTransition()
        lifecycle.addObserver(lifecycleObserver)

        setupRootView()
        player.audioPassthroughBypass = audioPassthroughBypass
        initListeners()
        readSettings()
        setupImmersiveWindow()

        // Both saves no-op when there's nothing to persist — safe to arm immediately.
        playbackSession.startPeriodicSave()

        val file = playableFileFrom(intent)
        if (file == null) {
            showToast(getString(R.string.error_no_file))
            closePlayer()
            return
        }
        prepareStartPosition(intent)
        startPlayerForFile(file)
    }

    override fun onDestroy() {
        activityIsDestroying = true
        activityIsForeground = false
        player.removeObserver(mpvEventObserver)
        removeMpvLogObserver(mpvLogObserver)
        tmdbTitleController.close()
        closeOpenSubtitlesSearch(restorePlayback = false)
        player.releaseAllMpvKeys()
        flushPendingSettingsWrites()
        cancelAllScheduledWork()
        releaseMediaSession()
        player.destroy()
        audioSession.unregisterBecomingNoisyReceiver(this)
        audioSession.releaseAudioFocus()
        // destroy joins the native event thread; it can no longer enqueue UI work.
        cancelAllScheduledWork()
        releaseOpenSubtitlesPlaybackFiles()
        super.onDestroy()
    }

    override fun finish() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { finish() }
            return
        }
        playbackSession.playbackEnded = true
        if (::binding.isInitialized) {
            binding.timeInfoPanel.setVisibilityIfChanged(View.GONE)
            binding.playerTitleOverlay.setVisibilityIfChanged(View.GONE)
        }
        super.finish()
        suppressPlayerActivityTransition()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNewIntent(intent)
    }

    override fun onPause() {
        cancelPendingDpadLongClick()
        player.releaseAllMpvKeys()
        commitPendingSeekbarSeek()
        // Flush synchronously — handler queue gets purged below.
        updateMediaSessionNow()

        activityIsForeground = false
        cancelTrackListUiRefresh()
        decoderFallback.onPause(eventUiHandler)
        eventUiHandler.removeCallbacksAndMessages(null)
        timePosUiPending = false
        bufferUiPending = false
        metadataUiPending = false
        mediaSessionUpdatePending = false
        if (isFinishing) {
            closePlaybackProgress()
            // Shut mpv down so further property changes are ignored.
            mpvCommand(arrayOf("stop"))
        } else {
            if (playbackSession.initialFileLoadApplied && !playbackSession.playbackEnded) {
                savePosition(sync = false)
                recordPlaybackProgress(psc.position, psc.duration)
            }
            player.paused = true
        }
        flushPendingSettingsWrites(forceSettings = true)
        super.onPause()
    }

    override fun onResume() {
        // Never left foreground → skip reinit.
        if (activityIsForeground) {
            super.onResume()
            return
        }

        hideControls()
        readSettings()

        activityIsForeground = true
        systemIs24HourFormat = null

        refreshUi()

        super.onResume()
    }

    // UI

    /** dpad navigation */
    internal var btnSelected = -1
    internal val dpadControlsScratch = ArrayList<View>(DPAD_CONTROLS_SCRATCH_CAPACITY)
    internal var pendingDpadLongClickView: View? = null
    internal var pendingDpadLongClickRunnable: Runnable? = null
    internal var dpadLongClickPerformed = false

    /** true if we're actually outputting any audio (includes the mute state, but not pausing) */
    internal var isPlayingAudio = false

    internal var clockFormatter: SimpleDateFormat? = null
    internal var clockFormatterIs24: Boolean? = null
    internal var clockLabels: ClockLabels? = null

    override fun dispatchKeyEvent(ev: KeyEvent): Boolean {
        // A key-down may have reached mpv before a dialog, overlay, or controls transition
        // changed who handles input. Always deliver its matching release first.
        val handled = if (player.releaseMpvKey(ev)) {
            true
        } else if (ev.isRepeatedPlayerConfirmKey()) {
            // A held OK key can outlive the control or dialog that claimed its first press.
            // Never let those repeats fall through to the global play/pause shortcut.
            true
        } else {
            when {
                // A held vertical key must not hide and reopen controls through repeated navigation.
                ev.isRepeatedPlayerVerticalKey() -> true
                // Built-in handlers first; forward the rest to libmpv.
                else -> interceptDpad(ev) ||
                    (ev.action == KeyEvent.ACTION_DOWN && interceptKeyDown(ev)) ||
                    player.onKey(ev) ||
                    super.dispatchKeyEvent(ev)
            }
        }
        return handled
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) {
            cancelPendingDpadLongClick()
            player.releaseAllMpvKeys()
            commitPendingSeekbarSeek()
        }
        super.onWindowFocusChanged(hasFocus)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handleConfigurationChanged()
    }
}
