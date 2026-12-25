package app.mpvnova.player.playback

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import app.mpvnova.player.Preferences

/**
 * Shares the loudspeakers with other apps, and keeps one sound delay for the TV and one for Bluetooth, whose
 * headphones are always late. [pause] is called with true when something else needs to be heard, and with false when
 * that is over. [route] is called when the sound goes somewhere else.
 */
internal class Sound(
    private val context: Context,
    private val pause: (Boolean) -> Unit,
    private val route: () -> Unit,
) {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var listening = false
    private var interrupted = false

    private val focus = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (interrupted) {
                interrupted = false
                pause(false)
            }
            AudioManager.AUDIOFOCUS_LOSS -> pause(true)
            // Talking over a film isn't worth hearing it, so a short sound pauses it as well.
            else -> if (listening) {
                interrupted = true
                pause(true)
            }
        }
    }

    /** Headphones were pulled out: the room shouldn't suddenly hear the film. */
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause(true)
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = route()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = route()
    }

    init { manager.registerAudioDeviceCallback(devices, main) }

    /** Follows the player: [playing] takes the loudspeakers, pausing keeps them until [close]. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag") // Only Android itself can send this one.
    fun follow(playing: Boolean) {
        if (playing) {
            interrupted = false
            request()
        }
        if (playing == listening) return
        listening = playing
        if (!playing) context.unregisterReceiver(unplugged)
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(unplugged, NOISY, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(unplugged, NOISY)
        }
    }

    fun close() {
        follow(playing = false)
        manager.unregisterAudioDeviceCallback(devices)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.abandonAudioFocusRequest(modernRequest())
        else @Suppress("DEPRECATION") manager.abandonAudioFocus(focus)
    }

    /** The delay for where the sound goes now. It holds for every video, as the lateness is the speaker's. */
    var delayMs: Int
        get() = Preferences.of(context).getInt(delayKey(), 0)
        set(value) = Preferences.of(context).edit { putInt(delayKey(), value) }

    private fun delayKey() = if (onBluetooth()) "bluetooth_sound_delay" else "sound_delay"

    private fun onBluetooth() = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in BLUETOOTH }

    private fun request() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.requestAudioFocus(modernRequest())
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    /** Requests with the same listener are the same to Android. */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun modernRequest() = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build(),
        )
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(focus, main)
        .build()

    private companion object {
        val NOISY = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        @SuppressLint("InlinedApi")
        val BLUETOOTH = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST,
        )
    }
}
