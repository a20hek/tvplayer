package app.mpvnova.player

import android.content.Context
import org.json.JSONObject

/** The language to search for, and the OpenSubtitles sign-in. */
internal object OpenSubtitlesSettings {
    private const val LANGUAGE = "opensubtitles_language"
    private val secrets = SubtitleProvider.OPENSUBTITLES.secrets

    fun language(context: Context): String =
        Preferences.of(context).getString(LANGUAGE, "en") ?: "en"

    fun setLanguage(context: Context, value: String) {
        Preferences.of(context).edit().putString(LANGUAGE, value).apply()
    }

    fun credentials(context: Context): OpenSubtitlesCredentials? = secrets.read(context)?.let { state ->
        OpenSubtitlesCredentials(
            state.optString("key"), state.optString("token"), state.optString("host", OPEN_SUBTITLES_API_HOST),
        )
    }

    fun username(context: Context): String = secrets.read(context)?.optString("username").orEmpty()

    fun saveSession(context: Context, session: OpenSubtitlesSession) = secrets.write(
        context,
        JSONObject().put("key", session.credentials.apiKey).put("token", session.credentials.token)
            .put("host", session.credentials.apiHost).put("username", session.username),
    )

    fun clearSession(context: Context) {
        credentials(context)?.let { secrets.write(context, JSONObject().put("key", it.apiKey)) }
    }
}
