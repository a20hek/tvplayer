package app.mpvnova.player.ui

import android.view.KeyEvent

/** What the remote can say. HOLD is OK kept down. */
internal enum class Key { UP, DOWN, LEFT, RIGHT, OK, HOLD, BACK, PLAY, NEXT, PREVIOUS }

/** Something on screen that takes the remote's keys while it is on top. */
internal interface Layer {
    fun key(key: Key, repeats: Int)

    /** Whether something on it is highlighted: only the top layer has a highlight. */
    fun focus(on: Boolean)

    /** Whether the highlighted thing does something when OK is held. */
    val canHold: Boolean get() = false
}

/** Turns Android's key events into [Key]s. Back comes through the activity, which newer Android insists on. */
internal class Remote(private val canHold: () -> Boolean, private val send: (Key, Int) -> Unit) {
    private var okIsDown = false

    fun read(event: KeyEvent): Boolean {
        val key = KEYS[event.keyCode] ?: return false
        val down = event.action == KeyEvent.ACTION_DOWN
        when {
            key == Key.OK -> readOk(event, down)
            down && (event.repeatCount == 0 || key in REPEATING) -> send(key, event.repeatCount)
        }
        return true
    }

    /** Waits for the release only where holding means something, so OK feels instant everywhere else. */
    private fun readOk(event: KeyEvent, down: Boolean) {
        if (down && event.repeatCount == 0) {
            okIsDown = canHold()
            if (!okIsDown) send(Key.OK, 0)
        } else if (okIsDown && down && event.eventTime - event.downTime >= HOLD_MS) {
            okIsDown = false
            send(Key.HOLD, 0)
        } else if (okIsDown && !down) {
            okIsDown = false
            if (!event.isCanceled) send(Key.OK, 0)
        }
    }

    private companion object {
        const val HOLD_MS = 480L
        val REPEATING = setOf(Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT)
        val KEYS = mapOf(
            KeyEvent.KEYCODE_DPAD_UP to Key.UP,
            KeyEvent.KEYCODE_DPAD_DOWN to Key.DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT to Key.LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT to Key.RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER to Key.OK,
            KeyEvent.KEYCODE_ENTER to Key.OK,
            KeyEvent.KEYCODE_NUMPAD_ENTER to Key.OK,
            KeyEvent.KEYCODE_BUTTON_A to Key.OK,
            KeyEvent.KEYCODE_BUTTON_SELECT to Key.OK,
            KeyEvent.KEYCODE_SPACE to Key.PLAY,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to Key.PLAY,
            KeyEvent.KEYCODE_HEADSETHOOK to Key.PLAY,
            KeyEvent.KEYCODE_MEDIA_NEXT to Key.NEXT,
            KeyEvent.KEYCODE_CHANNEL_UP to Key.NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS to Key.PREVIOUS,
            KeyEvent.KEYCODE_CHANNEL_DOWN to Key.PREVIOUS,
        )
    }
}
