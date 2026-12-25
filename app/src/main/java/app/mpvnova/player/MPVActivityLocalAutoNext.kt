package app.mpvnova.player

import androidx.preference.PreferenceManager.getDefaultSharedPreferences
import java.io.File

internal const val PREF_LOCAL_AUTO_NEXT = "local_auto_next"

/** Lets mpv queue the videos beside [file], in its own order. A playlist file is its own queue. */
internal fun MPVActivity.prepareLocalAutoNext(file: File) {
    val enabled = getDefaultSharedPreferences(applicationContext).getBoolean(PREF_LOCAL_AUTO_NEXT, true)
    val queues = enabled && !file.hasExtensionIn(LocalMedia.PLAYLIST_EXTENSIONS)
    mpvSetPropertyString("autocreate-playlist", if (queues) "same" else "no")
}
