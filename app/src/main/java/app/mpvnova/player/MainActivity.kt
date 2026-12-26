package app.mpvnova.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.library.Library
import app.mpvnova.player.library.Video
import app.mpvnova.player.ui.Browser
import app.mpvnova.player.ui.Icon
import app.mpvnova.player.ui.Key
import kotlin.concurrent.thread

/** Everything outside the player: Home, Library, titles and Settings. */
internal class MainActivity : StageActivity() {
    private lateinit var browser: Browser
    private val player = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == PlayerActivity.RESULT_FAILED) stage.toast(Icon.INFO, "Couldn’t Play This File")
    }
    private val changed: () -> Unit = { browser.refresh() }
    private val drives = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = Library.refresh(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        browser = Browser(stage, StoragePermission(this) { Library.refresh(this) }, ::play, ::finish)
        setContentView(stage)
        hideSystemBars()
        onBackPressedDispatcher.addCallback(this) { stage.send(Key.BACK) }
        Library.listen(changed)
        val plugged = IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply {
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        // Only Android itself can send these.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(drives, plugged, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(drives, plugged)
        }
        thread(name = "prune", isDaemon = true) { Artwork.prune(applicationContext) }
    }

    override fun onStart() {
        super.onStart()
        browser.refresh()
        Library.refresh(this)
    }

    override fun onDestroy() {
        Library.stopListening(changed)
        unregisterReceiver(drives)
        super.onDestroy()
    }

    private fun play(video: Video, fromStart: Boolean) = player.launch(playerIntent(this, video.file, fromStart))
}
