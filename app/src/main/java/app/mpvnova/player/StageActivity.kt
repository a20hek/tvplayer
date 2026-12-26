package app.mpvnova.player

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.mpvnova.player.ui.Scale
import app.mpvnova.player.ui.Stage

/** An activity that fills the screen and leaves the remote to its [stage]. */
internal abstract class StageActivity : ComponentActivity() {
    protected val stage by lazy { Stage(this) }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Scale.wrap(newBase))

    @SuppressLint("RestrictedApi") // Lint mistakes the public method for the library's own.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = stage.read(event) || super.dispatchKeyEvent(event)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    protected fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
