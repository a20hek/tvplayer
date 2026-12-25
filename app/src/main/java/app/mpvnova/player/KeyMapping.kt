package app.mpvnova.player

import android.view.KeyEvent

internal fun KeyEvent.isRepeatedPlayerVerticalKey(): Boolean =
    action == KeyEvent.ACTION_DOWN && repeatCount > 0 &&
        (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)

/**
 * The keys mpv may see, under its own names. Letters and digits are left out: mpv binds them to
 * things like taking a screenshot or changing the contrast.
 */
val keyMapping = mapOf(
    KeyEvent.KEYCODE_SPACE to "SPACE",
    KeyEvent.KEYCODE_ENTER to "ENTER",
    KeyEvent.KEYCODE_PAGE_UP to "PGUP",
    KeyEvent.KEYCODE_PAGE_DOWN to "PGDWN",
    KeyEvent.KEYCODE_DPAD_RIGHT to "RIGHT",
    KeyEvent.KEYCODE_DPAD_LEFT to "LEFT",
    KeyEvent.KEYCODE_DPAD_DOWN to "DOWN",
    KeyEvent.KEYCODE_DPAD_UP to "UP",
    KeyEvent.KEYCODE_MEDIA_PLAY to "PLAYONLY",
    KeyEvent.KEYCODE_MEDIA_PAUSE to "PAUSEONLY",
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "PLAYPAUSE",
    KeyEvent.KEYCODE_MEDIA_STOP to "STOP",
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to "FORWARD",
    KeyEvent.KEYCODE_MEDIA_REWIND to "REWIND",
    KeyEvent.KEYCODE_MEDIA_NEXT to "NEXT",
    KeyEvent.KEYCODE_MEDIA_PREVIOUS to "PREV",
    KeyEvent.KEYCODE_CHANNEL_UP to "CHANNEL_UP",
    KeyEvent.KEYCODE_CHANNEL_DOWN to "CHANNEL_DOWN",
)
