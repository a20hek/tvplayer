package app.mpvnova.player

internal data class AudioPassthroughRestore(
    val playbackSpeed: Double,
    val playbackPitch: Double,
)

/**
 * Captures the user's speed and pitch before a bitstream temporarily forces
 * them back to normal. Repeated enter() calls keep the original snapshot so a
 * second bitstream cannot overwrite it.
 */
internal class AudioPassthroughBypassState {
    @Volatile
    var active: Boolean = false
        private set

    @Volatile
    var pendingForLoad: Boolean = false
        private set

    private var savedPlaybackSpeed = AUDIO_PASSTHROUGH_NORMAL_SPEED
    private var savedPlaybackPitch = 1.0

    @Synchronized
    fun enter(
        playbackSpeed: Double,
        playbackPitch: Double,
    ): Boolean {
        if (active) return false
        active = true
        savedPlaybackSpeed = playbackSpeed.takeIf { it.isFinite() && it > 0.0 }
            ?: AUDIO_PASSTHROUGH_NORMAL_SPEED
        savedPlaybackPitch = playbackPitch.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        return true
    }

    @Synchronized
    fun markPendingForLoad() {
        pendingForLoad = true
    }

    @Synchronized
    fun clearPendingForLoad() {
        pendingForLoad = false
    }

    @Synchronized
    fun leave(): AudioPassthroughRestore? {
        if (!active) return null
        active = false
        pendingForLoad = false
        return AudioPassthroughRestore(savedPlaybackSpeed, savedPlaybackPitch)
    }
}

internal fun isSpdifAudioFormat(audioFormat: String?): Boolean =
    audioFormat?.startsWith("spdif-") == true

internal fun shouldBypassAudioProcessing(passthroughPending: Boolean, audioFormat: String?): Boolean =
    isSpdifAudioFormat(audioFormat) || (passthroughPending && audioFormat.isNullOrBlank())

internal fun hasConfiguredAudioSpdifOption(optionValue: String?): Boolean {
    val value = optionValue?.trim().orEmpty()
    return value.isNotEmpty() &&
        !value.equals("no", ignoreCase = true) &&
        !value.equals("none", ignoreCase = true)
}
