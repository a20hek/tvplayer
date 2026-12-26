package app.mpvnova.player

import app.mpvnova.player.library.objects
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal const val OPEN_SUBTITLES_API_HOST = "api.opensubtitles.com"
private const val MAX_HEADER_LENGTH = 8192
internal const val MAX_JSON_BYTES = 2 * 1024 * 1024

/** Not a data class: its text would show the key and the token. */
class OpenSubtitlesCredentials(
    val apiKey: String,
    val token: String = "",
    val apiHost: String = OPEN_SUBTITLES_API_HOST,
)

data class OpenSubtitlesQuery(
    val title: String,
    val language: String = "en",
    val season: Int? = null,
    val episode: Int? = null,
    val movieHash: String? = null,
)

/** The subtitle services. [switchKey] and [keyFile] are names of what is saved on the TV, so they can't change. */
enum class SubtitleProvider(val displayName: String, val switchKey: String, val keyFile: String) {
    OPENSUBTITLES("OpenSubtitles", "opensubtitles_enabled", "opensubtitles-account"),
    WYZIE("Wyzie", "wyzie_subtitles_enabled", "wyzie-key"),
    SUBDL("SubDL", "subdl_subtitles_enabled", "subdl-key"),
    ;

    /** The only object for this file: it remembers what it has read. */
    internal val secrets = SecretFile(keyFile)
}

data class OpenSubtitlesLanguage(val code: String, val name: String)
data class OpenSubtitlesResult(
    /** Only OpenSubtitles has these. The others give a [downloadUrl]. */
    val fileId: Int = 0,
    val fileName: String,
    val language: String,
    val release: String,
    val hearingImpaired: Boolean = false,
    val downloadCount: Int = 0,
    val hashMatched: Boolean = false,
    val provider: SubtitleProvider = SubtitleProvider.OPENSUBTITLES,
    val downloadUrl: String = "",
)

data class OpenSubtitlesSession(
    val credentials: OpenSubtitlesCredentials,
    val username: String,
)

internal class OpenSubtitlesClient : SubtitleClient() {
    fun verifyApiKey(apiKey: String) = subtitleCall(active) { call ->
        // The language list accepts any key. A search doesn't, and it doesn't use up downloads.
        json(call, OpenSubtitlesCredentials(apiKey), "GET", "subtitles?query=key+check").getJSONArray("data")
        Unit
    }

    fun login(apiKey: String, username: String, password: String): OpenSubtitlesSession = subtitleCall(active) { call ->
        val response = json(call, OpenSubtitlesCredentials(apiKey), "POST", "login",
            JSONObject().put("username", username).put("password", password))
        val token = response.requiredString("token")
        // It goes into a header from now on, and HttpURLConnection crashes on one it can't send.
        if (token.length > MAX_HEADER_LENGTH || token.any { it !in '!'..'~' })
            fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
        val host = response.requiredString("base_url").removePrefix("https://").substringBefore('/')
        OnlineService.OPENSUBTITLES_API.allowedUri("https://$host/") ?: fail(OpenSubtitlesFailureReason.UNSAFE_HOST)
        OpenSubtitlesSession(OpenSubtitlesCredentials(apiKey, token, host), username)
    }

    fun logout(credentials: OpenSubtitlesCredentials) = subtitleCall(active) { call ->
        json(call, credentials, "DELETE", "logout")
        Unit
    }

    fun search(credentials: OpenSubtitlesCredentials, query: OpenSubtitlesQuery): List<OpenSubtitlesResult> =
        subtitleCall(active) { call ->
            // The service wants its parameters in alphabetical order.
            val path = addressOf(
                "subtitles",
                "episode_number" to query.episode,
                "languages" to query.language,
                "moviehash" to query.movieHash,
                "query" to query.title.trim().ifEmpty { null },
                "season_number" to query.season,
            )
            json(call, credentials, "GET", path).getJSONArray("data").subtitleResults()
        }

    fun download(
        credentials: OpenSubtitlesCredentials,
        result: OpenSubtitlesResult,
        cacheDir: File,
    ): File = subtitleCall(active) { call ->
        SubtitleCache.add(cacheDir) { partial ->
            // This request counts against the user's daily downloads, so there is room for the file by now.
            val response = json(call, credentials, "POST", "download", JSONObject().put("file_id", result.fileId))
            val remaining = response.optionalInt("remaining", allowNegative = true)
            val link = response.optionalString("link").orEmpty()
            if (link.isBlank()) fail(
                if ((remaining ?: 1) <= 0) OpenSubtitlesFailureReason.QUOTA
                else OpenSubtitlesFailureReason.INVALID_RESPONSE,
            )
            // Neither the key nor the login goes to the file servers.
            https.downloadSubtitle(call, OnlineService.OPENSUBTITLES_FILES, link, partial)
        }
    }

    private fun json(
        call: HttpsCall,
        credentials: OpenSubtitlesCredentials,
        method: String,
        path: String,
        body: JSONObject? = null,
    ): JSONObject {
        val headers = mutableMapOf("Api-Key" to credentials.apiKey)
        if (credentials.token.isNotEmpty()) headers["Authorization"] = "Bearer ${credentials.token}"
        val (status, text) = https.fetchText(call, HttpsRequest(
            OnlineService.OPENSUBTITLES_API, "https://${credentials.apiHost}/api/v1/$path", MAX_JSON_BYTES,
            method = method, headers = headers, jsonBody = body?.toString(),
        ))
        if (!isHttpSuccess(status)) throw openSubtitlesHttpFailure(status)
        // Signing out may be answered with nothing at all.
        if (method == "DELETE" && text.isBlank()) return JSONObject()
        val response = parseStrictJson(text) as? JSONObject ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
        if (response.has("status")) {
            val stated = response.requiredNonnegativeInt("status")
            if (!isHttpSuccess(stated)) throw openSubtitlesHttpFailure(stated)
        }
        if (response.has("error") || response.has("errors")) fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
        return response
    }
}

private fun JSONArray.subtitleResults(): List<OpenSubtitlesResult> {
    val results = mutableListOf<OpenSubtitlesResult>()
    for (entry in objects()) {
        val attributes = entry.getJSONObject("attributes")
        for (file in attributes.getJSONArray("files").objects()) {
            val id = file.requiredNonnegativeInt("file_id")
            if (id == 0) fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
            results.add(OpenSubtitlesResult(
                id, file.optionalString("file_name").orEmpty(), attributes.requiredString("language"),
                attributes.optionalString("release").orEmpty(), attributes.optBoolean("hearing_impaired"),
                attributes.optionalInt("download_count") ?: 0,
                attributes.optBoolean("moviehash_match"),
            ))
        }
    }
    return results
}

private fun JSONObject.requiredString(key: String): String = optionalString(key)?.takeIf { it.isNotBlank() }
    ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)

private fun JSONObject.optionalString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return (get(key) as? String) ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
}

private fun JSONObject.requiredNonnegativeInt(key: String): Int = optionalInt(key)
    ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)

private fun JSONObject.optionalInt(key: String, allowNegative: Boolean = false): Int? {
    if (!has(key) || isNull(key)) return null
    return get(key).toString().toIntOrNull()?.takeIf { allowNegative || it >= 0 }
        ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
}
