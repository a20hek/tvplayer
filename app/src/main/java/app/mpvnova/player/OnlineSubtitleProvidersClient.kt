package app.mpvnova.player

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.util.Locale

private const val MAX_RESULTS = 200
private const val WYZIE_SEARCH = "https://sub.wyzie.io/search"
private const val SUBDL_SEARCH = "https://api.subdl.com/api/v1/subtitles"
private const val SUBDL_FILES = "https://dl.subdl.com/"
private val SUBDL_AUTH_ERROR_PHRASES = listOf("unauthorized", "invalid key", "invalid token")

/** What can be searched for, in the order of the English names. */
internal val COMMON_SUBTITLE_LANGUAGES: List<OpenSubtitlesLanguage> = listOf(
    "ar", "bg", "zh-cn", "zh-tw", "hr", "cs", "da", "nl", "en", "et", "fi", "fr", "de", "el", "he", "hi", "hu", "id",
    "it", "ja", "ko", "lv", "lt", "ms", "no", "fa", "pl", "pt", "pt-br", "ro", "ru", "sr", "sk", "sl", "es", "sv",
    "ta", "te", "th", "tr", "uk", "vi",
).map { code ->
    val name = when (code) {
        "zh-cn" -> "Chinese (Simplified)"
        "zh-tw" -> "Chinese (Traditional)"
        else -> Locale.forLanguageTag(code).getDisplayName(Locale.ENGLISH)
    }
    OpenSubtitlesLanguage(code, name)
}

internal class WyzieSubtitlesClient : SubtitleClient() {
    fun verifyApiKey(apiKey: String) = subtitleCall(active) { call ->
        val address = addressOf(WYZIE_SEARCH, "id" to "tt0133093", "language" to "en", "key" to apiKey)
        https.searchJson(call, OnlineService.WYZIE, address)
    }

    /** Wyzie only knows films and shows by their IMDb id. */
    fun search(apiKey: String, query: OpenSubtitlesQuery, imdbId: String?): List<OpenSubtitlesResult> =
        subtitleCall(active) { call ->
            if (imdbId == null) return@subtitleCall emptyList()
            val address = addressOf(
                WYZIE_SEARCH,
                "id" to imdbId,
                "language" to query.language.substringBefore('-'),
                "season" to query.season,
                "episode" to query.episode,
                "key" to apiKey,
            )
            val array = when (val reply = https.searchJson(call, OnlineService.WYZIE, address)) {
                is JSONArray -> reply
                is JSONObject -> reply.optJSONArray("subtitles") ?: reply.optJSONArray("data")
                else -> null
            }
            array?.results { parseWyzieItem(it, query.language) }.orEmpty()
        }

    fun download(apiKey: String, result: OpenSubtitlesResult, cacheDir: File): File =
        subtitleCall(active) { call ->
            SubtitleCache.add(cacheDir) { partial ->
                https.downloadSubtitle(
                    call, OnlineService.WYZIE, result.downloadUrl, partial, headers = mapOf("X-Wyzie-Key" to apiKey),
                )
            }
        }

    private fun parseWyzieItem(obj: JSONObject, fallbackLanguage: String): OpenSubtitlesResult? {
        val url = obj.nonNullText("url")
        if (OnlineService.WYZIE.allowedUri(url) == null) return null
        val release = obj.nonNullText("release")
        val fileName = obj.nonNullText("fileName")
            .ifEmpty { obj.nonNullText("media") }
            .ifEmpty { "subtitle.srt" }
        val language = obj.nonNullText("language").ifEmpty { fallbackLanguage }
        val hi = obj.optBoolean("isHearingImpaired")
        return OpenSubtitlesResult(
            fileName = fileName,
            language = language,
            release = release.ifEmpty { obj.nonNullText("display") },
            hearingImpaired = hi,
            provider = SubtitleProvider.WYZIE,
            downloadUrl = url,
        )
    }
}

internal class SubDlSubtitlesClient : SubtitleClient() {
    fun verifyApiKey(apiKey: String) = subtitleCall(active) { call ->
        val address = addressOf(
            SUBDL_SEARCH, "api_key" to apiKey, "film_name" to "matrix", "type" to "movie", "languages" to "EN",
            "subs_per_page" to 1,
        )
        val reply = https.searchJson(call, OnlineService.SUBDL_API, address) as? JSONObject
        verifySubDlStatus(reply ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE))
    }

    fun search(apiKey: String, query: OpenSubtitlesQuery, imdbId: String?): List<OpenSubtitlesResult> =
        subtitleCall(active) { call ->
            val byId = if (imdbId == null) emptyList() else querySubDl(call, apiKey, query, imdbId)
            if (byId.isNotEmpty() || extractEmbeddedImdbId(query.title) != null || query.title.isBlank()) byId
            else querySubDl(call, apiKey, query, imdbId = null)
        }

    fun download(
        apiKey: String, result: OpenSubtitlesResult, cacheDir: File, query: OpenSubtitlesQuery,
    ): File = subtitleCall(active) { call ->
        val address = addressOf(result.downloadUrl, "api_key" to apiKey)
        SubtitleCache.add(cacheDir) { partial ->
            https.downloadSubtitle(call, OnlineService.SUBDL_FILES, address, partial, query = query)
        }
    }

    private fun querySubDl(
        call: HttpsCall, apiKey: String, query: OpenSubtitlesQuery, imdbId: String?,
    ): List<OpenSubtitlesResult> {
        val address = addressOf(
            SUBDL_SEARCH,
            "api_key" to apiKey,
            "imdb_id" to imdbId,
            "film_name" to query.title.trim().takeIf { imdbId == null },
            "type" to if (query.episode != null) "tv" else "movie",
            "season_number" to query.season,
            "episode_number" to query.episode,
            "languages" to subdlLanguageCode(query.language),
            "subs_per_page" to 30,
        )
        val reply = https.searchJson(call, OnlineService.SUBDL_API, address) ?: return emptyList()
        val json = reply as? JSONObject ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
        verifySubDlStatus(json)
        return json.optJSONArray("subtitles")?.results { parseSubDlItem(it, query) }.orEmpty()
    }

    private fun verifySubDlStatus(json: JSONObject) {
        if (json.optBoolean("status")) return
        val err = json.nonNullText("error").lowercase(Locale.US)
        if (isSubDlAuthError(err)) fail(OpenSubtitlesFailureReason.AUTHENTICATION)
        if ("limit" in err || "quota" in err) {
            fail(OpenSubtitlesFailureReason.QUOTA)
        }
        fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
    }

    private fun isSubDlAuthError(err: String): Boolean =
        ("api" in err && "key" in err) || SUBDL_AUTH_ERROR_PHRASES.any { it in err }

    private fun parseSubDlItem(obj: JSONObject, query: OpenSubtitlesQuery): OpenSubtitlesResult? {
        val rawUrl = obj.nonNullText("url")
        if (rawUrl.isEmpty()) return null
        val fullUrl = if (rawUrl.startsWith("https://", ignoreCase = true)) rawUrl
        else SUBDL_FILES + rawUrl.removePrefix("/")
        if (OnlineService.SUBDL_FILES.allowedUri(fullUrl) == null) return null
        val releaseName = obj.nonNullText("release_name").ifEmpty { obj.nonNullText("name") }
        val hi = obj.optBoolean("hi")
        val downloads = obj.optInt("download_count").coerceAtLeast(0)
        return OpenSubtitlesResult(
            fileName = "subtitle.srt",
            language = query.language,
            release = releaseName,
            hearingImpaired = hi,
            downloadCount = downloads,
            provider = SubtitleProvider.SUBDL,
            downloadUrl = fullUrl,
        )
    }
}

/** The entries [parse] can use, at most [MAX_RESULTS] of them. */
private fun JSONArray.results(parse: (JSONObject) -> OpenSubtitlesResult?): List<OpenSubtitlesResult> =
    (0 until length()).asSequence().mapNotNull { optJSONObject(it)?.let(parse) }.take(MAX_RESULTS).toList()

/** The service's reply, or null when it has nothing for this film. */
private fun HttpsClient.searchJson(call: HttpsCall, service: OnlineService, address: String): Any? {
    val (status, text) = fetchText(call, HttpsRequest(service, address, MAX_JSON_BYTES))
    if (status == HttpURLConnection.HTTP_NOT_FOUND) return null
    if (!isHttpSuccess(status)) throw openSubtitlesHttpFailure(status)
    return parseStrictJson(text)
}

private fun subdlLanguageCode(code: String): String = when (code) {
    "pt-br" -> "BR_PT"
    "zh-tw" -> "ZH_BG"
    "zh-cn" -> "ZH"
    else -> code.substringBefore('-').uppercase(Locale.US)
}

private fun JSONObject.nonNullText(key: String): String =
    (opt(key) as? String)?.trim().orEmpty()
