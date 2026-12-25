package app.mpvnova.player

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

private const val HARDWARE_DECODER_ERROR_TOAST_MS = 10_000L

internal class MpvActivityLifecycleObserver(private val activity: MPVActivity) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) {
        activity.activityIsStopped = false
    }

    override fun onStop(owner: LifecycleOwner) {
        activity.activityIsStopped = true
        activity.clearActivePlayerToast()
    }
}

/**
 * mpv event callback wrapper. Folds property updates into the playback-state
 * cache + media session, then dispatches UI handlers via typed property tables.
 */
internal class MpvActivityEventObserver(private val activity: MPVActivity) : MpvEventObserver {

    private var pendingEndFileReason: Long? = null
    private var pendingFileEntryId: Long? = null

    override fun eventProperty(property: String): Unit = with(activity) {
        if (activityIsDestroying) return
        if (property == "track-list") {
            player.trackSnapshot = emptyList()
        }
        val metaUpdated = psc.update(property)
        if (metaUpdated) updateMediaSession()
        dispatchEventThreadMetadata(property)
        if (!activityIsForeground) return
        postMetadataPropertyUi(property, metaUpdated)
    }

    override fun eventProperty(property: String, value: Boolean): Unit = with(activity) {
        if (activityIsDestroying) return
        val metaUpdated = psc.update(property, value)
        if (metaUpdated) updateMediaSession()
        dispatchEventThreadBoolean(property, metaUpdated)
        if (!activityIsForeground) return
        postBooleanPropertyUi(property, value)
    }

    override fun eventProperty(property: String, value: Long): Unit = with(activity) {
        if (activityIsDestroying) return
        if (property.startsWith("command-result/")) {
            val requestId = property.substringAfter('/').toLongOrNull() ?: return
            if (requestId == MPV_FIRE_AND_FORGET_COMMAND_ID) return
            // Cache cleanup must survive the foreground UI queue being cleared on pause.
            runOnUiThread {
                if (!activityIsDestroying) completeOpenSubtitlesAdd(requestId, value)
            }
            return
        }
        if (property == END_FILE_REASON_PROPERTY) {
            pendingEndFileReason = value
            return
        }
        if (property == FILE_EVENT_ENTRY_ID_PROPERTY) {
            pendingFileEntryId = value.takeUnless { it == -1L }
            return
        }
        if (property == HOOK_ON_PRELOADED_PROPERTY) {
            handleMpvOnPreloadedHook()
            return
        }
        if (property == HOOK_ON_LOADED_PROPERTY) {
            handleMpvOnLoadedHook()
            return
        }
        if (psc.update(property, value)) updateMediaSession()
        if (!activityIsForeground) return
        postLongPropertyUi(property)
    }

    override fun eventProperty(property: String, value: Double): Unit = with(activity) {
        if (activityIsDestroying) return
        if (psc.update(property, value)) updateMediaSession()
        if (!activityIsForeground) return
        // time-pos/full fires at frame rate — coalesce to ~5 UI/sec and skip
        // completely when no timeline overlay needs updates.
        if (property == "demuxer-cache-time") {
            if (isTimelineOverlayVisible && !bufferUiPending) {
                bufferUiPending = true
                eventUiHandler.postDelayed(bufferUiRunnable, TIME_POS_UI_COALESCE_DELAY_MS)
            }
        } else if (property == "time-pos/full") {
            if (isTimelineOverlayVisible && !timePosUiPending) {
                timePosUiPending = true
                eventUiHandler.postDelayed(timePosUiRunnable, TIME_POS_UI_COALESCE_DELAY_MS)
            }
        } else {
            postDoublePropertyUi(property)
        }
    }

    override fun eventProperty(property: String, value: String): Unit = with(activity) {
        if (activityIsDestroying) return
        val metaUpdated = psc.update(property, value)
        if (metaUpdated) updateMediaSession()
        if (property == "aid") {
            if (value == "no" || value == "false") {
                audioPassthroughBypass.clearPendingForLoad()
                reconcileAudioPassthroughForCurrentTrack()
            }
        }
        if (property == "audio-params/format" && value.isNotBlank()) {
            // Track switches change this between pcm and spdif-* without
            // triggering a file load. Reconcile speed and pitch.
            audioPassthroughBypass.clearPendingForLoad()
            reconcileAudioPassthroughForCurrentTrack()
        }
        if (!activityIsForeground) return
        postStringPropertyUi(property, metaUpdated)
    }

    override fun event(eventId: Int) {
        if (activity.activityIsDestroying) return
        val endFileReason = pendingEndFileReason
        val fileEntryId = pendingFileEntryId
        pendingEndFileReason = null
        pendingFileEntryId = null
        if (eventId == MpvEvent.MPV_EVENT_END_FILE &&
            endFileReason == END_REASON_REDIRECT
        ) return
        activity.handleMpvFileEvent(eventId, fileEntryId, endFileReason)
    }

    /** Event-thread side-effects that must run regardless of foreground state. */
    private fun MPVActivity.dispatchEventThreadBoolean(property: String, metaUpdated: Boolean) {
        when (property) {
            "mute" -> updateAudioPresence()
        }
        if (metaUpdated || property == "mute")
            handleAudioFocus()
    }

    /** FORMAT_NONE / metadata-string event-thread side-effects. */
    private fun MPVActivity.dispatchEventThreadMetadata(property: String) {
        when (property) {
            CHAPTER_LIST_PROPERTY -> invalidateChapterSnapshot()
            "current-tracks/audio/selected" -> {
                updateAudioPresence()
                reconcileAudioPassthroughForCurrentTrack()
            }
        }
        if (property == "pause" || property == "current-tracks/audio/selected")
            handleAudioFocus()
    }

    private companion object {
        const val END_FILE_REASON_PROPERTY = "end-file-reason"
        const val FILE_EVENT_ENTRY_ID_PROPERTY = "file-event-entry-id"
        const val HOOK_ON_PRELOADED_PROPERTY = "hook/on_preloaded"
        const val HOOK_ON_LOADED_PROPERTY = "hook/on_loaded"
    }
}

internal class MpvActivityLogObserver(private val activity: MPVActivity) : MpvLogObserver {
    override fun logMessage(prefix: String, level: Int, text: String) = activity.run {
        if (activityIsDestroying || level > MpvLogLevel.MPV_LOG_LEVEL_WARN) return@run
        maybeReportHardwareDecoderFailure(prefix, text)
        maybeApplyGpuNextRenderFallback(prefix, level, text)
    }

    private fun MPVActivity.maybeReportHardwareDecoderFailure(prefix: String, text: String) {
        val decoderMessage = prefix == "vd" || prefix.startsWith("vd/")
        if (!decoderMessage || !text.contains("Software decoding fallback is disabled.")) return
        if (!decoderFallback.gpuNextFallbackState.markHardwareDecoderRejected()) return
        val path = currentMpvPath()
        eventUiHandler.post {
            if (activityIsForeground && decoderFallback.gpuNextFallbackState.hardwareDecoderRejected &&
                currentMpvPath() == path
            ) {
                updateDecoderButton()
                showToast(
                    getString(R.string.error_hardware_decoder_rejected),
                    durationMs = HARDWARE_DECODER_ERROR_TOAST_MS,
                )
            }
        }
    }
}
