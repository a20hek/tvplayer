package app.mpvnova.player

import android.app.Application
import android.os.Looper
import android.os.Process
import androidx.preference.PreferenceManager.getDefaultSharedPreferences
import kotlin.concurrent.thread

/** Process-wide setup: first-run defaults, then the slow work off the main thread. Nothing here uses the network. */
internal class MpvNovaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = getDefaultSharedPreferences(this)
        if (!prefs.contains(PREF_AUDIO_PASSTHROUGH_MODE)) {
            prefs.edit().putString(PREF_AUDIO_PASSTHROUGH_MODE, AUDIO_PASSTHROUGH_OFF).apply()
        }
        if (!prefs.contains(PREF_AUDIO_PASSTHROUGH_CODECS)) {
            prefs.edit().putStringSet(PREF_AUDIO_PASSTHROUGH_CODECS, AUDIO_PASSTHROUGH_ALL_CODECS).apply()
        }
        inBackground("startup-warm") {
            Utils.prepareSubtitleFonts(this)
            // Unlocking the keys takes a moment; do it before a dialog needs them.
            runCatching { TmdbSettings.token(this) }
            runCatching { SubtitleProviderSettings.isAnyProviderAvailable(this) }
        }
        // Defer loading libmpv.so / libplayer.so until the first frame is idle so cold start
        // doesn't contend with MainActivity layout inflation on 4-core TV CPUs.
        Looper.getMainLooper().queue.addIdleHandler {
            inBackground("native-warm") { ensureNativeLibrariesLoaded() }
            false
        }
    }

    private fun inBackground(name: String, work: () -> Unit) {
        thread(name = name, isDaemon = true) {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            work()
        }
    }
}
