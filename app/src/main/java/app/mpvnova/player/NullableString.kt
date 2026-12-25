package app.mpvnova.player

import android.content.SharedPreferences

internal fun SharedPreferences.getStringIfTyped(key: String): String? = try {
    getString(key, null)
} catch (_: ClassCastException) {
    null
}

internal fun String?.trimmedOrNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
