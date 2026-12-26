package app.mpvnova.player

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.addCallback
import androidx.annotation.RequiresApi
import app.mpvnova.player.playback.Player
import app.mpvnova.player.playback.PlayerScreen
import app.mpvnova.player.ui.FILL
import app.mpvnova.player.ui.Key
import app.mpvnova.player.ui.PlayerHud

/** The video, and on it the [stage] with the controls. */
internal class PlayerActivity : StageActivity(), PlayerScreen, SurfaceHolder.Callback {
    private lateinit var picture: SurfaceView
    private lateinit var player: Player
    private lateinit var hud: PlayerHud
    private var started = false
    private var pausedByLeaving = false
    private val tryStart = Runnable(::start)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        picture = SurfaceView(this)
        player = Player(this, this)
        val root = FrameLayout(this)
        root.addView(picture, FrameLayout.LayoutParams(FILL, FILL))
        root.addView(stage, FrameLayout.LayoutParams(FILL, FILL))
        setContentView(root)
        hideSystemBars()
        onBackPressedDispatcher.addCallback(this) { stage.send(Key.BACK) }
    }

    /** Waits for the player that was closed a moment ago, as there is only one mpv. */
    private fun start() {
        val path = intent.getStringExtra(EXTRA_FILE_PATH) ?: return finish()
        if (!player.start()) {
            stage.postDelayed(tryStart, RETRY_MS)
            return
        }
        started = true
        picture.holder.addCallback(this)
        val fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false)
        hud = PlayerHud(stage, player, picture, ::finish)
        player.open(path, fromStart)
        hud.run(on = true)
    }

    override fun onStart() {
        super.onStart()
        if (!started) return start()
        player.away = false
        hud.run(on = true)
        if (pausedByLeaving) hud.changed()
        pausedByLeaving = false
    }

    /** Home was pressed, or the TV went to sleep. */
    override fun onStop() {
        stage.removeCallbacks(tryStart)
        if (started) {
            pausedByLeaving = !player.paused
            player.away = true
            hud.run(on = false)
        }
        super.onStop()
    }

    override fun onDestroy() {
        picture.holder.removeCallback(this)
        if (started) hud.close()
        player.close()
        super.onDestroy()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = player.attach(holder.surface)
    override fun surfaceDestroyed(holder: SurfaceHolder) = player.detach()
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
        player.resize(width, height)

    override fun opened() = hud.opened()

    override fun changed() {
        val awake = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (player.paused) window.clearFlags(awake) else window.addFlags(awake)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) matchFrameRate(player.frameRate)
        hud.changed()
    }

    override fun leave(failed: Boolean) {
        if (failed) setResult(RESULT_FAILED)
        finish()
    }

    private var matched = 0.0

    /** Asks the TV to show as many pictures a second as the film has, if its own settings allow that. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun matchFrameRate(rate: Double) {
        val surface = picture.holder.surface
        if (rate <= 0 || rate == matched || !surface.isValid) return
        matched = rate
        val fixed = Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return surface.setFrameRate(rate.toFloat(), fixed)
        val displays = getSystemService(DISPLAY_SERVICE) as DisplayManager
        val always = displays.matchContentFrameRateUserPreference == DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS
        val change = if (always) Surface.CHANGE_FRAME_RATE_ALWAYS else Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
        surface.setFrameRate(rate.toFloat(), fixed, change)
    }

    companion object {
        /** The video couldn't be played to its end. */
        const val RESULT_FAILED = Activity.RESULT_FIRST_USER
        private const val RETRY_MS = 50L
    }
}
