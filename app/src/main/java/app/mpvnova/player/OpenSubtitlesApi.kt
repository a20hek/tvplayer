package app.mpvnova.player

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

internal const val OPEN_SUBTITLES_API_HOST = "api.opensubtitles.com"
private const val MAX_USERNAME_LENGTH = 256
private const val MAX_PASSWORD_LENGTH = 4096
private const val MAX_QUERY_LENGTH = 512
private const val MAX_HEADER_LENGTH = 8192
private const val MAX_PAGE_RESULTS = 2000
internal const val MAX_JSON_BYTES = 2 * 1024 * 1024

data class OpenSubtitlesCredentials(
    val apiKey: String,
    val token: String = "",
    val apiHost: String = OPEN_SUBTITLES_API_HOST,
) {
    override fun toString(): String = "OpenSubtitlesCredentials(redacted)"
}

data class OpenSubtitlesQuery(
    val title: String,
    val language: String = "en",
    val season: Int? = null,
    val episode: Int? = null,
    val movieHash: String? = null,
)

enum class SubtitleProvider(val id: String, val displayName: String) {
    OPENSUBTITLES("opensubtitles", "OpenSubtitles"),
    WYZIE("wyzie", "Wyzie"),
    SUBDL("subdl", "SubDL"),
    ;

    companion object {
        fun fromIdOrNull(id: String?): SubtitleProvider? = entries.firstOrNull { it.id == id }
    }
}

data class OpenSubtitlesLanguage(val code: String, val name: String)
data class OpenSubtitlesResult(
    val fileId: Int,
    val fileName: String,
    val language: String,
    val release: String,
    val hearingImpaired: Boolean = false,
    val downloadCount: Int = 0,
    val hashMatched: Boolean = false,
    val provider: SubtitleProvider = SubtitleProvider.OPENSUBTITLES,
    val downloadUrl: String = "",
)

data class OpenSubtitlesSearchPage(val results: List<OpenSubtitlesResult>, val page: Int, val totalPages: Int)
data class OpenSubtitlesSession(
    val credentials: OpenSubtitlesCredentials,
    val username: String,
)

data class OpenSubtitlesDownload(val file: File, val remaining: Int? = null, val resetTime: String? = null)

/** Blocking, so call it from a worker thread. One job at a time: a second caller is told BUSY. */
class OpenSubtitlesClient internal constructor(private val https: HttpsClient) {
    constructor() : this(HttpsClient())

    private val active = AtomicReference<HttpsCall?>()

    fun cancel() {
        active.get()?.cancel()
    }

    fun verifyApiKey(apiKey: String) = subtitleCall(active) { call ->
        // The language list accepts any key. A search doesn't, and it doesn't use up downloads.
        json(call, OpenSubtitlesCredentials(apiKey), "GET", "subtitles?query=key+check").getJSONArray("data")
        Unit
    }

    fun login(apiKey: String, username: String, password: String): OpenSubtitlesSession = subtitleCall(active) { call ->
        if (username.isBlank() || username.length > MAX_USERNAME_LENGTH)
            fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
        if (password.isEmpty() || password.length > MAX_PASSWORD_LENGTH)
            fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
        val response = json(call, OpenSubtitlesCredentials(apiKey), "POST", "login",
            JSONObject().put("username", username).put("password", password))
        val token = response.requiredString("token")
        requireHeader(token)
        val host = response.requiredString("base_url").removePrefix("https://").substringBefore('/')
        OnlineService.OPENSUBTITLES_API.allowedUri("https://$host/") ?: fail(OpenSubtitlesFailureReason.UNSAFE_HOST)
        OpenSubtitlesSession(OpenSubtitlesCredentials(apiKey, token, host), username)
    }

    fun logout(credentials: OpenSubtitlesCredentials) = subtitleCall(active) { call ->
        requireHeader(credentials.token)
        json(call, credentials, "DELETE", "logout")
        Unit
    }

    fun languages(credentials: OpenSubtitlesCredentials): List<OpenSubtitlesLanguage> = subtitleCall(active) { call ->
        val data = json(call, credentials, "GET", "infos/languages").getJSONArray("data")
        (0 until data.length()).map { index ->
            val entry = data.getJSONObject(index)
            OpenSubtitlesLanguage(entry.requiredString("language_code"), entry.requiredString("language_name"))
        }
    }

    fun search(
        credentials: OpenSubtitlesCredentials,
        query: OpenSubtitlesQuery,
        page: Int = 1,
    ): OpenSubtitlesSearchPage = subtitleCall(active) { call ->
        validateQuery(query, page)
        // The service wants its parameters in alphabetical order, and redirects away from page=1.
        val path = addressOf(
            "subtitles",
            "episode_number" to query.episode,
            "languages" to query.language,
            "moviehash" to query.movieHash?.lowercase(Locale.ROOT),
            "page" to page.takeIf { it > 1 },
            "query" to query.title.trim().ifEmpty { null },
            "season_number" to query.season,
        )
        val response = json(call, credentials, "GET", path)
        val returnedPage = response.requiredNonnegativeInt("page")
        val totalPages = response.requiredNonnegativeInt("total_pages")
        if (returnedPage != page) fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
        OpenSubtitlesSearchPage(response.getJSONArray("data").subtitleResults(), returnedPage, totalPages)
    }

    fun download(
        credentials: OpenSubtitlesCredentials,
        result: OpenSubtitlesResult,
        cacheDir: File,
    ): OpenSubtitlesDownload = subtitleCall(active) { call ->
        if (result.fileId <= 0) fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
        var remaining: Int? = null
        var resetTime: String? = null
        val file = SubtitleCache.add(cacheDir) { partial ->
            // This request counts against the user's daily downloads, so there is room for the file by now.
            val response = json(call, credentials, "POST", "download", JSONObject().put("file_id", result.fileId))
            remaining = response.optionalInt("remaining", allowNegative = true)
            resetTime = response.optionalString("reset_time_utc") ?: response.optionalString("reset_time")
            val link = response.optionalString("link").orEmpty()
            if (link.isBlank()) fail(
                if ((remaining ?: 1) <= 0) OpenSubtitlesFailureReason.QUOTA
                else OpenSubtitlesFailureReason.INVALID_RESPONSE,
            )
            // Neither the key nor the login goes to the file servers.
            https.downloadSubtitle(call, OnlineService.OPENSUBTITLES_FILES, link, partial)
        }
        OpenSubtitlesDownload(file, remaining, resetTime)
    }

    private fun json(
        call: HttpsCall,
        credentials: OpenSubtitlesCredentials,
        method: String,
        path: String,
        body: JSONObject? = null,
    ): JSONObject {
        requireHeader(credentials.apiKey)
        val headers = mutableMapOf("Api-Key" to credentials.apiKey)
        if (credentials.token.isNotEmpty()) {
            requireHeader(credentials.token)
            headers["Authorization"] = "Bearer ${credentials.token}"
        }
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

private fun requireHeader(value: String) {
    if (value.isEmpty() || value.length > MAX_HEADER_LENGTH || value.any { it !in '!'..'~' })
        fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
}

private fun validateQuery(query: OpenSubtitlesQuery, page: Int) {
    if (page < 1 || query.title.length > MAX_QUERY_LENGTH) fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
    if (query.title.isBlank() && query.movieHash == null) fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
    if (!OPEN_SUBTITLES_LANGUAGE_CODE.matches(query.language))
        fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
    if (query.season?.let { it < 0 } == true || query.episode?.let { it < 1 } == true)
        fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
    if (query.movieHash?.let { !OPEN_SUBTITLES_HASH.matches(it) } == true)
        fail(OpenSubtitlesFailureReason.INVALID_REQUEST)
}

private fun JSONArray.subtitleResults(): List<OpenSubtitlesResult> {
    val results = mutableListOf<OpenSubtitlesResult>()
    for (index in 0 until length()) {
        val attributes = getJSONObject(index).getJSONObject("attributes")
        val files = attributes.getJSONArray("files")
        for (fileIndex in 0 until files.length()) {
            val file = files.getJSONObject(fileIndex)
            val id = file.requiredNonnegativeInt("file_id")
            if (id == 0) fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
            results.add(OpenSubtitlesResult(
                id, file.optionalString("file_name").orEmpty(), attributes.requiredString("language"),
                attributes.optionalString("release").orEmpty(), attributes.optBoolean("hearing_impaired"),
                attributes.optionalInt("download_count") ?: 0,
                attributes.optBoolean("moviehash_match"),
            ))
            if (results.size > MAX_PAGE_RESULTS) fail(OpenSubtitlesFailureReason.SIZE_LIMIT)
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
    val value = get(key)
    val parsed = when (value) {
        is Number -> value.toString().toIntOrNull()
        is String -> value.toIntOrNull()
        else -> null
    }
    return parsed?.takeIf { allowNegative || it >= 0 } ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
}
