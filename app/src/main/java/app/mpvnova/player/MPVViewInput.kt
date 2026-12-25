package app.mpvnova.player

import android.view.KeyEvent

internal fun MPVView.onKey(event: KeyEvent): Boolean {
    val mapped = keyMapping[event.keyCode] ?: return false

    return when (event.action) {
        KeyEvent.ACTION_DOWN -> {
            val key = mpvKeyWithModifiers(event, mapped)
            if (heldMpvKeys.press(event.keyCode, key)) {
                mpvCommandFireAndForget("keydown", key)
            }
            // Android repeats are consumed here because mpv repeats a held key itself.
            true
        }
        KeyEvent.ACTION_UP -> {
            val key = heldMpvKeys.release(event.keyCode) ?: mpvKeyWithModifiers(event, mapped)
            mpvCommandFireAndForget("keyup", key)
            true
        }
        else -> false
    }
}

/**
 * Releases a key that was previously forwarded to mpv before another UI handler can consume
 * its ACTION_UP. This matters when a held D-pad key changes the visible controls or focus state.
 */
internal fun MPVView.releaseMpvKey(event: KeyEvent): Boolean =
    if (event.action != KeyEvent.ACTION_UP) {
        false
    } else {
        heldMpvKeys.release(event.keyCode)?.let { key ->
            mpvCommandFireAndForget("keyup", key)
            true
        } ?: false
    }

internal fun MPVView.releaseAllMpvKeys() {
    if (!heldMpvKeys.clear()) return
    // mpv documents keyup without a key name as releasing every held key.
    mpvCommandFireAndForget("keyup")
}

private fun mpvKeyWithModifiers(event: KeyEvent, mapped: String): String {
    val modifiers = listOfNotNull(
        "shift".takeIf { event.isShiftPressed },
        "ctrl".takeIf { event.isCtrlPressed },
        "alt".takeIf { event.isAltPressed },
        "meta".takeIf { event.isMetaPressed },
    )
    return (modifiers + mapped).joinToString("+")
}

internal class MpvHeldKeyTracker {
    private val keys = linkedMapOf<Int, String>()

    fun press(keyCode: Int, mpvKey: String): Boolean {
        if (keys.containsKey(keyCode)) return false
        keys[keyCode] = mpvKey
        return true
    }

    fun release(keyCode: Int): String? = keys.remove(keyCode)

    /** Returns whether any held keys were cleared. */
    fun clear(): Boolean {
        if (keys.isEmpty()) return false
        keys.clear()
        return true
    }
}
