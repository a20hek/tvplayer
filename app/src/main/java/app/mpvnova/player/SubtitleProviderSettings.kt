package app.mpvnova.player

import android.content.Context
import org.json.JSONObject

private val API_KEY_LENGTH = 8..512

/** Printable, and safe to put in a header or an address. */
internal fun isValidApiKey(value: String): Boolean = value.length in API_KEY_LENGTH && value.all { it in '!'..'~' }

/** The Wyzie and SubDL keys and switches, and which of the three subtitle services are in use. */
internal object SubtitleProviderSettings {
    const val WYZIE_ENABLED = "wyzie_subtitles_enabled"
    const val SUBDL_ENABLED = "subdl_subtitles_enabled"
    const val PROVIDER_ALL = "all"

    private class KeyStorage(val enabledPreference: String, val secrets: SecretFile)

    private val storage = mapOf(
        SubtitleProvider.WYZIE to KeyStorage(WYZIE_ENABLED, SecretFile("wyzie-key")),
        SubtitleProvider.SUBDL to KeyStorage(SUBDL_ENABLED, SecretFile("subdl-key")),
    )

    fun isAnyProviderAvailable(context: Context): Boolean = enabledProviders(context).isNotEmpty()

    fun enabledProviders(context: Context): List<SubtitleProvider> = SubtitleProvider.entries.filter {
        if (it == SubtitleProvider.OPENSUBTITLES) OpenSubtitlesSettings.isAvailable(context)
        else isAvailable(context, it)
    }

    private fun isAvailable(context: Context, provider: SubtitleProvider): Boolean =
        Preferences.of(context)
            .getBoolean(storage.getValue(provider).enabledPreference, false) && apiKey(context, provider) != null

    fun apiKey(context: Context, provider: SubtitleProvider): String? =
        storage.getValue(provider).secrets.read(context)?.optString("key")?.takeIf(::isValidApiKey)

    fun saveKey(context: Context, provider: SubtitleProvider, key: String) {
        require(isValidApiKey(key))
        storage.getValue(provider).secrets.write(context, JSONObject().put("key", key))
    }

    fun clear(context: Context, provider: SubtitleProvider) {
        val saved = storage.getValue(provider)
        Preferences.of(context)
            .edit()
            .putBoolean(saved.enabledPreference, false)
            .apply()
        saved.secrets.clear(context)
    }
}
