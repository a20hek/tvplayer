package app.mpvnova.player

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.IOException

internal object TmdbSettings {
    const val ENABLED = "tmdb_title_lookup"
    const val TOKEN_ACTION = "tmdb_read_token"
    private val API_KEY = Regex("[a-fA-F0-9]{32}")
    private val secrets = SecretFile("tmdb-key")
    @Volatile
    private var cachedKey: String? = null

    fun validApiKeyInput(value: String): Boolean = value.isEmpty() || API_KEY.matches(value)

    /** The key if it has been read already, so this never waits for the disk. */
    fun peekKey(): String? = cachedKey

    @Synchronized
    fun key(context: Context): String =
        cachedKey ?: secrets.read(context)?.optString("key").orEmpty().also { cachedKey = it }

    fun verificationResult(context: Context): TmdbKeyVerification? {
        val saved = secrets.read(context)?.optString("check") ?: return null
        return TmdbKeyVerification.entries.firstOrNull { it.name == saved }
    }

    @Synchronized
    fun recordVerification(context: Context, key: String, result: TmdbKeyVerification): Boolean {
        val current = key.isNotEmpty() && key(context) == key
        if (current) {
            try {
                secrets.write(context, JSONObject().put("key", key).put("check", result.name))
            } catch (_: IOException) {
                Log.w("mpv-tmdb", "Could not save the result of the key check")
            }
        }
        return current
    }

    @Synchronized
    fun saveKey(context: Context, value: String) {
        require(validApiKeyInput(value))
        if (value.isEmpty()) secrets.clear(context) else secrets.write(context, JSONObject().put("key", value))
        cachedKey = value
        TmdbTitleCache.shared.clear()
    }
}
