package app.mpvnova.player

import android.app.Application
import android.os.Looper
import android.os.Process
import app.mpvnova.player.playback.SubtitleFonts
import kotlin.concurrent.thread

/** Does the slow work of the first playback early, off the main thread. Nothing here uses the network. */
internal class TvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The first screen comes first; a television has few cores.
        Looper.getMainLooper().queue.addIdleHandler {
            thread(name = "warm-up", isDaemon = true) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                SubtitleFonts.prepare(this)
                // Unlocking the keys takes a moment.
                TmdbSettings.key(this)
                SubtitleProviderSettings.isAnyProviderAvailable(this)
                ensureNativeLibrariesLoaded()
            }
            false
        }
    }
}
