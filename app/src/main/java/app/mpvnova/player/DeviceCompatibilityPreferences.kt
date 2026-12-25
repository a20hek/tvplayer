package app.mpvnova.player

import android.content.SharedPreferences

internal const val PREF_HI10P_FALLBACK = "hi10p_fallback"
internal const val PREF_MPEG2_SOFTWARE_FALLBACK = "mpeg2_software_fallback"
internal const val PREF_MPEG4_SOFTWARE_FALLBACK = "mpeg4_software_fallback"
internal const val PREF_INTERLACED_SOFTWARE_FALLBACK = "interlaced_software_fallback"
internal const val PREF_AUTOPAUSE_HI10P = "autopause_hi10p"

internal fun SharedPreferences.hi10pFallbackEnabled(): Boolean =
    getBoolean(PREF_HI10P_FALLBACK, false)

internal fun SharedPreferences.mpeg2SoftwareFallbackEnabled(): Boolean =
    getBoolean(PREF_MPEG2_SOFTWARE_FALLBACK, false)

internal fun SharedPreferences.mpeg4SoftwareFallbackEnabled(): Boolean =
    getBoolean(PREF_MPEG4_SOFTWARE_FALLBACK, false)

internal fun SharedPreferences.interlacedSoftwareFallbackEnabled(): Boolean =
    getBoolean(PREF_INTERLACED_SOFTWARE_FALLBACK, false)

internal fun SharedPreferences.autoPauseHi10pEnabled(): Boolean =
    getBoolean(PREF_AUTOPAUSE_HI10P, false)
