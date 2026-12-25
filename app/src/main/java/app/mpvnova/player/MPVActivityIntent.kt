package app.mpvnova.player

import android.content.Intent
import java.io.File

/** Only the shell starts this activity, but the path is still checked again before mpv sees it. */
internal fun playableFileFrom(intent: Intent): File? =
    LocalMedia.resolve(intent.getStringExtra(EXTRA_FILE_PATH), LocalMedia.VIDEO_EXTENSIONS)

internal fun MPVActivity.prepareStartPosition(intent: Intent) {
    playbackSession.clearOnloadQueues()
    val fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false)
    playbackSession.explicitStartFromBeginning = fromStart
    // resume-playback is read before START_FILE returns, so it is switched off right before loadfile.
    playbackSession.suppressWatchLaterResumeForNextLoad = fromStart
    if (fromStart) addOnloadOption("start", "0")
}

internal fun MPVActivity.resolveVideoTitle(): String? = MediaTitleResolver.resolve(
    mediaTitle = psc.meta.mediaTitle,
    fileName = currentFileName,
)

internal fun MPVActivity.trackSwitchNotification(f: () -> TrackData) {
    val (track_id, track_type) = f()
    val trackPrefix = when (track_type) {
        "audio" -> getString(R.string.track_audio)
        "sub"   -> getString(R.string.track_subs)
        "video" -> "Video"
        else    -> "???"
    }

    val detail = if (track_id == -1) {
        getString(R.string.track_off)
    } else {
        player.tracks[track_type]?.firstOrNull{ it.mpvId == track_id }?.name ?: "???"
    }
    showToast(trackPrefix, detail, true)
}
