package app.mpvnova.player

import android.content.Context
import androidx.preference.PreferenceManager
import org.json.JSONObject

internal object OpenSubtitlesSettings {
    const val ENABLED = "opensubtitles_enabled"
    private const val LANGUAGE = "opensubtitles_language"
    private val secrets = SecretFile("opensubtitles-account")

    fun isAvailable(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(ENABLED, false) &&
            credentials(context) != null

    fun language(context: Context): String =
        PreferenceManager.getDefaultSharedPreferences(context).getString(LANGUAGE, "en") ?: "en"

    fun setLanguage(context: Context, value: String) {
        if (OPEN_SUBTITLES_PREFERENCE_LANGUAGE.matches(value))
            PreferenceManager.getDefaultSharedPreferences(context).edit().putString(LANGUAGE, value).apply()
    }

    fun credentials(context: Context): OpenSubtitlesCredentials? = secrets.read(context)?.let { state ->
        val key = state.optString("key")
        if (!isValidApiKey(key)) null
        else OpenSubtitlesCredentials(
            key, state.optString("token"), state.optString("host", OPEN_SUBTITLES_API_HOST),
        )
    }

    fun username(context: Context): String = secrets.read(context)?.optString("username").orEmpty()

    /** Saves a key the service has just accepted. Keeps the sign-in when the key hasn't changed. */
    fun saveKey(context: Context, key: String) {
        require(isValidApiKey(key))
        if (credentials(context)?.apiKey != key) secrets.write(context, JSONObject().put("key", key))
    }

    fun saveSession(context: Context, session: OpenSubtitlesSession) = secrets.write(
        context,
        JSONObject().put("key", session.credentials.apiKey).put("token", session.credentials.token)
            .put("host", session.credentials.apiHost).put("username", session.username),
    )

    fun clearSession(context: Context) {
        credentials(context)?.let { secrets.write(context, JSONObject().put("key", it.apiKey)) }
    }

    fun clear(context: Context) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(ENABLED, false).apply()
        secrets.clear(context)
    }
}
