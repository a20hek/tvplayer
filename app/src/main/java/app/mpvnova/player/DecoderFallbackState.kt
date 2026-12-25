package app.mpvnova.player

import android.os.Handler
import java.util.concurrent.atomic.AtomicBoolean

internal class DecoderFallbackState(
    onResync: () -> Unit,
    onResumeTimeout: () -> Unit,
) {
    val pendingHi10pFallbackResync = AtomicBoolean(false)
    @Volatile
    var hi10pFallbackResumeAfter = false
    @Volatile
    var hi10pFallbackSkipResyncSeek = false
    @Volatile
    var playbackRestartCount = 0L
    val hi10pFallbackResumeTimeoutRunnable = Runnable { onResumeTimeout() }
    val hi10pFallbackResyncRunnable = Runnable { onResync() }
    var sessionDecoderMode: String? = null
    var autoDecoderFallback = true
    var hi10pFallbackEnabled = false
    var mpeg2SoftwareFallbackEnabled = false
    var mpeg4SoftwareFallbackEnabled = false
    var interlacedSoftwareFallbackEnabled = false
    var preferredDecoderMode = ""
    val gpuNextFallbackState = GpuNextFallbackState()
    @Volatile
    var automaticHi10pFallbackPath: String? = null

    fun clearPendingResync(handler: Handler) {
        pendingHi10pFallbackResync.set(false)
        hi10pFallbackSkipResyncSeek = false
        hi10pFallbackResumeAfter = false
        handler.removeCallbacks(hi10pFallbackResyncRunnable)
        handler.removeCallbacks(hi10pFallbackResumeTimeoutRunnable)
    }

    fun onPlaybackRestart(handler: Handler) {
        playbackRestartCount++
        if (pendingHi10pFallbackResync.compareAndSet(true, false)) {
            handler.post(hi10pFallbackResyncRunnable)
        }
    }

    fun onStartFile(path: String?, handler: Handler, player: MPVView): Boolean {
        player.invalidateHi10pH264Cache()
        player.decoderState.implicitHi10pDefaultSoftwareActive = false
        player.decoderState.videoInterlaced = false
        if (automaticHi10pFallbackPath != path) {
            player.decoderState.interlacedSoftwareFallbackActive = false
        }
        clearPendingResync(handler)
        val restoreAfterFailure = gpuNextFallbackState.shouldRestoreForFile(
            path,
            sessionDecoderMode,
            automaticHi10pFallbackPath,
        )
        gpuNextFallbackState.reset()
        return restoreAfterFailure
    }

    fun onPause(handler: Handler) = clearPendingResync(handler)

    fun onDestroy(handler: Handler) {
        clearPendingResync(handler)
        gpuNextFallbackState.reset()
    }
}
