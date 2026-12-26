package app.mpvnova.player

import android.content.Context
import org.json.JSONObject

internal object TmdbSettings {
    const val ENABLED = "tmdb_title_lookup"
    private val API_KEY = Regex("[a-fA-F0-9]{32}")
    private val secrets = SecretFile("tmdb-key")
    @Volatile
    private var cachedKey: String? = null

    fun validApiKeyInput(value: String): Boolean = value.isEmpty() || API_KEY.matches(value)

    @Synchronized
    fun key(context: Context): String =
        cachedKey ?: secrets.read(context)?.optString("key").orEmpty().also { cachedKey = it }

    @Synchronized
    fun saveKey(context: Context, value: String) {
        require(validApiKeyInput(value))
        if (value.isEmpty()) secrets.clear(context) else secrets.write(context, JSONObject().put("key", value))
        cachedKey = value
        TmdbTitleCache.clear()
    }
}
