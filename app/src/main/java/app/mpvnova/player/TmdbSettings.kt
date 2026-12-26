package app.mpvnova.player

import android.content.Context
import org.json.JSONObject

internal object TmdbSettings {
    const val ENABLED = "tmdb_title_lookup"
    private val API_KEY = Regex("[a-fA-F0-9]{32}")
    private val secrets = SecretFile("tmdb-key")

    fun validApiKeyInput(value: String): Boolean = API_KEY.matches(value)

    fun key(context: Context): String = secrets.read(context)?.optString("key").orEmpty()

    /** An empty [value] removes the key. */
    fun saveKey(context: Context, value: String) {
        if (value.isEmpty()) secrets.clear(context) else secrets.write(context, JSONObject().put("key", value))
    }
}
