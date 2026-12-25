package app.mpvnova.player

import android.os.Handler
import android.os.Looper

internal class PlaybackSessionState(
    onPeriodicSaveTick: () -> Unit,
) {
    // File replacement synchronization.
    val fileReplacementLock = Any()
    var pendingReplacementEntryId: Long? = null
    @Volatile
    var fileReplacementGeneration = 0L
    // Stay armed across intermediate files until the requested entry actually starts.
    @Volatile
    var suppressEndFileFinishForReplace = false

    // On-load & automatic subtitle command queues.
    val onloadCommands = mutableListOf<Array<String>>()
    val automaticSubtitleCommands = mutableListOf<Array<String>>()

    // Resume & watch-later coordination.
    // True when the shell asked for playback from the beginning ("Play from start").
    var explicitStartFromBeginning = false
    @Volatile
    var lastStartedMpvPath: String? = null
    @Volatile
    var suppressWatchLaterResumeForNextLoad = false
    @Volatile
    var savedResumePlaybackOption: Boolean? = null

    // Playback lifecycle.
    var playbackHasStarted = false
    var playbackEnded = false

    // Periodic position saving.
    var shouldSavePosition = false
    // Set once the current file's final position is stored; mpv can still report 0 while it stops.
    @Volatile
    var progressClosed = false
    var lastPeriodicSavedPositionSec = Int.MIN_VALUE
    val periodicSaveHandler = Handler(Looper.getMainLooper())
    val periodicSaveRunnable: Runnable = object : Runnable {
        override fun run() {
            onPeriodicSaveTick()
            periodicSaveHandler.postDelayed(this, PERIODIC_SAVE_INTERVAL_MS)
        }
    }

    // Generation-scoped chapter cache.
    internal class ChapterCache(val replacementGeneration: Long) {
        @Volatile
        var fileLoaded = false
        @Volatile
        var revision = 0L
        @Volatile
        var chapters: List<MPVView.Chapter>? = null
        var snapshotRevision = -1L
        var emptyAtDurationSec = 0
    }

    @Volatile
    var chapterCache = ChapterCache(0L)
    val cachedChapters: List<MPVView.Chapter>
        get() = chapterCache.takeIf { it.replacementGeneration == fileReplacementGeneration }
            ?.chapters.orEmpty()
    var pendingChapterSeekTime: Double? = null
    val clearPendingChapterSeek = Runnable { pendingChapterSeekTime = null }

    // Session-level flags.
    @Volatile
    var preloadedTracksApplied = false
    @Volatile
    var prePlaybackSetupApplied = false
    @Volatile
    var initialFileLoadApplied = false
    var playlistExitWarning = true

    fun startPeriodicSave() {
        periodicSaveHandler.postDelayed(periodicSaveRunnable, PERIODIC_SAVE_INTERVAL_MS)
    }

    fun resetChapterCache(handler: Handler? = null) {
        chapterCache = ChapterCache(fileReplacementGeneration)
        pendingChapterSeekTime = null
        handler?.removeCallbacks(clearPendingChapterSeek)
    }

    fun clearOnloadQueues() {
        onloadCommands.clear()
        automaticSubtitleCommands.clear()
    }

    fun onDestroy() {
        periodicSaveHandler.removeCallbacks(periodicSaveRunnable)
    }
}
