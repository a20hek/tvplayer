package app.mpvnova.player.playback

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import app.mpvnova.player.Preferences

internal const val PREF_PASS_THROUGH = "pass_sound_through"

/** A kind of sound a receiver may be able to decode: mpv's name, how it travels over HDMI, and Android's names. */
internal enum class Codec(val mpv: String, val sampleRate: Int, val channelMask: Int, vararg val encodings: Int) {
    AC3("ac3", 48_000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_AC3),

    @SuppressLint("InlinedApi")
    EAC3(
        "eac3", 192_000, AudioFormat.CHANNEL_OUT_STEREO,
        AudioFormat.ENCODING_E_AC3, AudioFormat.ENCODING_E_AC3_JOC,
    ),

    @SuppressLint("InlinedApi")
    TRUEHD("truehd", 192_000, AudioFormat.CHANNEL_OUT_7POINT1_SURROUND, AudioFormat.ENCODING_DOLBY_TRUEHD),
    DTS("dts", 48_000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_DTS),
    DTS_HD("dts-hd", 192_000, AudioFormat.CHANNEL_OUT_7POINT1_SURROUND, AudioFormat.ENCODING_DTS_HD),
}

private val KNOWN_ENCODINGS = Codec.entries.flatMap { it.encodings.asList() }.toSet()

private val FILM_SOUND: AudioAttributes by lazy {
    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
}

internal fun Context.audioPassthroughConfigured(): Boolean =
    Preferences.of(this).getBoolean(PREF_PASS_THROUGH, false)

internal fun isSpdifAudioFormat(format: String?): Boolean = format?.startsWith("spdif-") == true

/** What mpv should send on without decoding it. Nothing means that the TV gets plain sound. */
internal fun Context.audioPassthroughMpvCodecs(preferences: SharedPreferences): List<String> {
    if (!preferences.getBoolean(PREF_PASS_THROUGH, false)) return emptyList()
    val manager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val outputs = manager.hdmiOutputs().ifEmpty { return emptyList() }
    val advertised = manager.advertisedEncodings(outputs)
    return Codec.entries.filter { canPassThrough(it, travels(it), advertised, ::playsDirectly) }.map { it.mpv }
}

/** A receiver that lists what it understands is believed. One that lists nothing is asked for each codec. */
internal fun canPassThrough(codec: Codec, travels: Boolean, advertised: Set<Int>, asks: (Int) -> Boolean): Boolean {
    if (!travels) return false
    val lists = advertised.any { it in KNOWN_ENCODINGS }
    return if (lists) codec.encodings.any { it in advertised } else codec.encodings.any(asks)
}

@SuppressLint("InlinedApi")
private val HDMI = setOf(
    AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC,
)

@SuppressLint("InlinedApi")
private val HEADPHONES = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_USB_HEADSET,
)

/** The HDMI devices that get the sound, or none when headphones or the TV's own speakers do. */
private fun AudioManager.hdmiOutputs(): List<AudioDeviceInfo> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val routed = getAudioDevicesForAttributes(FILM_SOUND)
        if (routed.isNotEmpty()) return if (routed.all { it.type in HDMI }) routed else emptyList()
    }
    val outputs = getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    return if (outputs.any { it.type in HEADPHONES }) emptyList() else outputs.filter { it.type in HDMI }
}

private fun AudioManager.advertisedEncodings(outputs: List<AudioDeviceInfo>): Set<Int> {
    val encodings = outputs.flatMap { it.encodings.asList() }.toMutableSet()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getDirectProfilesForAttributes(FILM_SOUND).mapTo(encodings) { it.format }
    }
    return encodings
}

/** What nearly every film has. */
private const val FILM_RATE = 48_000

/** Whether the wrapping that all of them travel in, IEC 61937, gets through at the codec's rate. */
private fun travels(codec: Codec): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
    supported(AudioFormat.ENCODING_IEC61937, codec.sampleRate, codec.channelMask)

private fun playsDirectly(encoding: Int): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
    listOf(AudioFormat.CHANNEL_OUT_5POINT1, AudioFormat.CHANNEL_OUT_STEREO).any { supported(encoding, FILM_RATE, it) }

@Suppress("DEPRECATION") // The newer question doesn't exist on this TV's Android.
@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
private fun supported(encoding: Int, sampleRate: Int, channelMask: Int): Boolean = try {
    val format = AudioFormat.Builder()
        .setEncoding(encoding).setSampleRate(sampleRate).setChannelMask(channelMask).build()
    AudioTrack.isDirectPlaybackSupported(format, FILM_SOUND)
} catch (_: IllegalArgumentException) {
    false
}
