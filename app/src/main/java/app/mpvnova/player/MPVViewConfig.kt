package app.mpvnova.player

import android.content.SharedPreferences
import androidx.preference.PreferenceManager

internal fun startupPreferredDecoderMode(sharedPreferences: SharedPreferences): String? {
    if (sharedPreferences.getBoolean("decoder_auto_fallback", true))
        return null
    return normalizedPreferredDecoderMode(sharedPreferences.getString("preferred_decoder_mode", ""))
}

internal fun MPVView.startupVo(
    sharedPreferences: SharedPreferences,
    startupDecoderMode: String?
): String {
    return when (startupDecoderMode) {
        MPVView.DECODER_MODE_HW_PLUS, MPVView.DECODER_MODE_HW, MPVView.DECODER_MODE_SW -> MPV_VIEW_VO_GPU
        MPVView.DECODER_MODE_GNEXT, MPVView.DECODER_MODE_GNEXT_DIRECT,
        MPVView.DECODER_MODE_GNEXT_SW -> MPV_VIEW_VO_GPU_NEXT
        else -> defaultVo(sharedPreferences)
    }
}

internal fun MPVView.startupHwdec(
    sharedPreferences: SharedPreferences,
    startupDecoderMode: String?
): String {
    return when (startupDecoderMode) {
        MPVView.DECODER_MODE_AUTO_SAFE -> MPV_VIEW_HWDEC_AUTO_SAFE
        MPVView.DECODER_MODE_HW_PLUS, MPVView.DECODER_MODE_GNEXT_DIRECT -> MPV_VIEW_HWDEC_MEDIACODEC
        MPVView.DECODER_MODE_HW, MPVView.DECODER_MODE_GNEXT -> MPV_VIEW_HWDEC_MEDIACODEC_COPY
        MPVView.DECODER_MODE_SW, MPVView.DECODER_MODE_GNEXT_SW -> MPV_VIEW_HWDEC_NONE
        else -> defaultHwdec(sharedPreferences)
    }
}

internal fun nativeSoftwareFallback(
    mode: String?,
    autoFallback: Boolean,
    hi10pFallback: Boolean,
    configuredFallback: String,
): String = when (mode) {
    MPVView.DECODER_MODE_SW, MPVView.DECODER_MODE_GNEXT_SW ->
        configuredFallback.takeUnless { it == "no" } ?: "3"
    MPVView.DECODER_MODE_AUTO_SAFE, MPVView.DECODER_MODE_HW_PLUS, MPVView.DECODER_MODE_HW,
    MPVView.DECODER_MODE_GNEXT, MPVView.DECODER_MODE_GNEXT_DIRECT ->
        if (!autoFallback && !hi10pFallback) "no" else configuredFallback
    else -> configuredFallback
}

internal fun MPVView.applyNativeDecoderFallbackPolicy(mode: String?) {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    val value = nativeSoftwareFallback(
        mode, prefs.getBoolean("decoder_auto_fallback", true), prefs.hi10pFallbackEnabled(),
        decoderState.configuredSoftwareFallback,
    )
    if (getOptionString("hwdec-software-fallback") != value)
        setRuntimeOption("hwdec-software-fallback", value)
}
