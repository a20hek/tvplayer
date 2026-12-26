package app.mpvnova.player

import android.content.Context
import org.json.JSONObject

private val API_KEY_LENGTH = 8..512

/** Printable, and safe to put in a header or an address. */
internal fun isValidApiKey(value: String): Boolean = value.length in API_KEY_LENGTH && value.all { it in '!'..'~' }

/** The switches and keys of the subtitle services. */
internal object SubtitleProviderSettings {
    fun enabledProviders(context: Context): List<SubtitleProvider> = SubtitleProvider.entries.filter {
        Preferences.of(context).getBoolean(it.switchKey, false) && apiKey(context, it) != null
    }

    fun apiKey(context: Context, provider: SubtitleProvider): String? =
        provider.secrets.read(context)?.optString("key")

    /** Saves a key the service has just accepted. Keeps the OpenSubtitles sign-in when the key hasn't changed. */
    fun saveKey(context: Context, provider: SubtitleProvider, key: String) {
        if (apiKey(context, provider) != key) provider.secrets.write(context, JSONObject().put("key", key))
    }

    fun clear(context: Context, provider: SubtitleProvider) {
        Preferences.of(context).edit().putBoolean(provider.switchKey, false).apply()
        provider.secrets.clear(context)
    }
}
