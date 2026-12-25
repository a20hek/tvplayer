package app.mpvnova.player

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

private const val MAX_RESULTS = 200
private const val WYZIE_SEARCH = "https://sub.wyzie.io/search"
private const val SUBDL_SEARCH = "https://api.subdl.com/api/v1/subtitles"
private const val SUBDL_FILES = "https://dl.subdl.com/"
private val SUBDL_AUTH_ERROR_PHRASES = listOf("api_key", "unauthorized", "invalid key", "invalid token")

internal val COMMON_SUBTITLE_LANGUAGES: List<OpenSubtitlesLanguage> = listOf(
    OpenSubtitlesLanguage("ar", "Arabic"),
    OpenSubtitlesLanguage("bg", "Bulgarian"),
    OpenSubtitlesLanguage("zh-cn", "Chinese (Simplified)"),
    OpenSubtitlesLanguage("zh-tw", "Chinese (Traditional)"),
    OpenSubtitlesLanguage("hr", "Croatian"),
    OpenSubtitlesLanguage("cs", "Czech"),
    OpenSubtitlesLanguage("da", "Danish"),
    OpenSubtitlesLanguage("nl", "Dutch"),
    OpenSubtitlesLanguage("en", "English"),
    OpenSubtitlesLanguage("et", "Estonian"),
    OpenSubtitlesLanguage("fi", "Finnish"),
    OpenSubtitlesLanguage("fr", "French"),
    OpenSubtitlesLanguage("de", "German"),
    OpenSubtitlesLanguage("el", "Greek"),
    OpenSubtitlesLanguage("he", "Hebrew"),
    OpenSubtitlesLanguage("hi", "Hindi"),
    OpenSubtitlesLanguage("hu", "Hungarian"),
    OpenSubtitlesLanguage("id", "Indonesian"),
    OpenSubtitlesLanguage("it", "Italian"),
    OpenSubtitlesLanguage("ja", "Japanese"),
    OpenSubtitlesLanguage("ko", "Korean"),
    OpenSubtitlesLanguage("lv", "Latvian"),
    OpenSubtitlesLanguage("lt", "Lithuanian"),
    OpenSubtitlesLanguage("ms", "Malay"),
    OpenSubtitlesLanguage("no", "Norwegian"),
    OpenSubtitlesLanguage("fa", "Persian"),
    OpenSubtitlesLanguage("pl", "Polish"),
    OpenSubtitlesLanguage("pt", "Portuguese"),
    OpenSubtitlesLanguage("pt-br", "Portuguese (Brazil)"),
    OpenSubtitlesLanguage("ro", "Romanian"),
    OpenSubtitlesLanguage("ru", "Russian"),
    OpenSubtitlesLanguage("sr", "Serbian"),
    OpenSubtitlesLanguage("sk", "Slovak"),
    OpenSubtitlesLanguage("sl", "Slovenian"),
    OpenSubtitlesLanguage("es", "Spanish"),
    OpenSubtitlesLanguage("sv", "Swedish"),
    OpenSubtitlesLanguage("ta", "Tamil"),
    OpenSubtitlesLanguage("te", "Telugu"),
    OpenSubtitlesLanguage("th", "Thai"),
    OpenSubtitlesLanguage("tr", "Turkish"),
    OpenSubtitlesLanguage("uk", "Ukrainian"),
    OpenSubtitlesLanguage("vi", "Vietnamese"),
)

internal class WyzieSubtitlesClient(private val https: HttpsClient = HttpsClient()) {
    private val active = AtomicReference<HttpsCall?>()

    fun cancel() {
        active.get()?.cancel()
    }

    fun verifyApiKey(apiKey: String) = subtitleCall(active) { call ->
        val address = addressOf(WYZIE_SEARCH, "id" to "tt0133093", "language" to "en", "key" to apiKey)
        https.searchJson(call, OnlineService.WYZIE, address)
        Unit
    }

    /** Wyzie only knows films and shows by their IMDb id. */
    fun search(apiKey: String, query: OpenSubtitlesQuery, imdbId: String?): List<OpenSubtitlesResult> =
        subtitleCall(active) { call ->
            if (imdbId == null) return@subtitleCall emptyList()
            val episode = query.episode.takeIf { query.season != null }
            val address = addressOf(
                WYZIE_SEARCH,
                "id" to imdbId,
                "language" to query.language.substringBefore('-'),
                "season" to query.season.takeIf { episode != null },
                "episode" to episode,
                "key" to apiKey,
            )
            val array = when (val reply = https.searchJson(call, OnlineService.WYZIE, address)) {
                is JSONArray -> reply
                is JSONObject -> reply.optJSONArray("subtitles") ?: reply.optJSONArray("data")
                else -> null
            }
            if (array == null) emptyList() else parseWyzieResults(array, query.language)
        }

    fun download(apiKey: String, result: OpenSubtitlesResult, cacheDir: File): OpenSubtitlesDownload =
        subtitleCall(active) { call ->
            OpenSubtitlesDownload(SubtitleCache.add(cacheDir) { partial ->
                https.downloadSubtitle(
                    call, OnlineService.WYZIE, result.downloadUrl, partial, headers = mapOf("X-Wyzie-Key" to apiKey),
                )
            })
        }

    private fun parseWyzieResults(
        array: JSONArray,
        fallbackLanguage: String,
    ): List<OpenSubtitlesResult> {
        val out = ArrayList<OpenSubtitlesResult>(minOf(array.length(), MAX_RESULTS))
        for (i in 0 until array.length()) {
            if (out.size >= MAX_RESULTS) break
            parseWyzieItem(array.optJSONObject(i), fallbackLanguage)?.let(out::add)
        }
        return out
    }

    private fun parseWyzieItem(obj: JSONObject?, fallbackLanguage: String): OpenSubtitlesResult? {
        if (obj == null) return null
        val url = obj.nonNullText("url")
        if (OnlineService.WYZIE.allowedUri(url) == null) return null
        val release = obj.nonNullText("release")
        val fileName = obj.nonNullText("fileName")
            .ifEmpty { release }
            .ifEmpty { obj.nonNullText("media") }
            .ifEmpty { "subtitle.srt" }
        val language = obj.nonNullText("language").ifEmpty { fallbackLanguage }
        val hi = obj.optBoolean("isHearingImpaired", false)
        val stableKey = "${url.substringBefore('?')}|$fileName|$language"
        return OpenSubtitlesResult(
            fileId = syntheticSubtitleId(SubtitleProvider.WYZIE, stableKey),
            fileName = fileName,
            language = language,
            release = release.ifEmpty { obj.nonNullText("display") },
            hearingImpaired = hi,
            downloadCount = 0,
            hashMatched = false,
            provider = SubtitleProvider.WYZIE,
            downloadUrl = url,
        )
    }
}

internal class SubDlSubtitlesClient(private val https: HttpsClient = HttpsClient()) {
    private val active = AtomicReference<HttpsCall?>()

    fun cancel() {
        active.get()?.cancel()
    }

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
        apiKey: String, result: OpenSubtitlesResult, cacheDir: File, query: OpenSubtitlesQuery?,
    ): OpenSubtitlesDownload = subtitleCall(active) { call ->
        val address = addressOf(result.downloadUrl, "api_key" to apiKey)
        OpenSubtitlesDownload(SubtitleCache.add(cacheDir) { partial ->
            https.downloadSubtitle(call, OnlineService.SUBDL_FILES, address, partial, query = query)
        })
    }

    private fun querySubDl(
        call: HttpsCall, apiKey: String, query: OpenSubtitlesQuery, imdbId: String?,
    ): List<OpenSubtitlesResult> {
        val address = addressOf(
            SUBDL_SEARCH,
            "api_key" to apiKey,
            "imdb_id" to imdbId,
            "film_name" to query.title.trim().takeIf { imdbId == null },
            "type" to if (query.season != null || query.episode != null) "tv" else "movie",
            "season_number" to query.season,
            "episode_number" to query.episode,
            "languages" to subdlLanguageCode(query.language),
            "subs_per_page" to 30,
        )
        val reply = https.searchJson(call, OnlineService.SUBDL_API, address) ?: return emptyList()
        val json = reply as? JSONObject ?: fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
        verifySubDlStatus(json)
        return json.optJSONArray("subtitles")?.let { parseSubDlResults(it, query) }.orEmpty()
    }

    private fun verifySubDlStatus(json: JSONObject) {
        if (json.optBoolean("status", false)) return
        val err = json.nonNullText("error").lowercase(Locale.US)
        if (isSubDlAuthError(err)) {
            throw OpenSubtitlesException(OpenSubtitlesFailureReason.AUTHENTICATION, HttpURLConnection.HTTP_UNAUTHORIZED)
        }
        if ("limit" in err || "quota" in err) {
            fail(OpenSubtitlesFailureReason.QUOTA)
        }
        fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
    }

    private fun isSubDlAuthError(err: String): Boolean =
        ("api" in err && "key" in err) || SUBDL_AUTH_ERROR_PHRASES.any { it in err }

    private fun parseSubDlResults(
        array: JSONArray,
        query: OpenSubtitlesQuery,
    ): List<OpenSubtitlesResult> {
        val out = ArrayList<OpenSubtitlesResult>(minOf(array.length(), MAX_RESULTS))
        for (i in 0 until array.length()) {
            if (out.size >= MAX_RESULTS) break
            parseSubDlItem(array.optJSONObject(i), query)?.let(out::add)
        }
        return out
    }

    private fun parseSubDlItem(obj: JSONObject?, query: OpenSubtitlesQuery): OpenSubtitlesResult? {
        if (obj == null) return null
        val rawUrl = obj.nonNullText("url")
        if (rawUrl.isEmpty()) return null
        val fullUrl = when {
            rawUrl.startsWith("https://", ignoreCase = true) -> rawUrl
            rawUrl.startsWith("/") -> "https://dl.subdl.com$rawUrl"
            else -> "https://dl.subdl.com/$rawUrl"
        }
        if (OnlineService.SUBDL_FILES.allowedUri(fullUrl) == null) return null
        val releaseName = obj.nonNullText("release_name").ifEmpty { obj.nonNullText("name") }
        val name = obj.nonNullText("name").ifEmpty { releaseName }.ifEmpty { "subtitle.srt" }
        val lang = normalizeSubDlLanguage(obj.nonNullText("lang"), query.language)
        val hi = obj.optBoolean("hi", false)
        val downloads = obj.optInt("download_count", 0).coerceAtLeast(0)
        val epKey = "${query.season ?: 0}:${query.episode ?: 0}"
        val key = "${obj.optLong("subtitle_id", 0L)}|$fullUrl|$epKey"
        return OpenSubtitlesResult(
            fileId = syntheticSubtitleId(SubtitleProvider.SUBDL, key),
            fileName = name,
            language = lang,
            release = releaseName,
            hearingImpaired = hi,
            downloadCount = downloads,
            hashMatched = false,
            provider = SubtitleProvider.SUBDL,
            downloadUrl = fullUrl,
        )
    }
}

/** The service's reply, or null when it has nothing for this film. */
private fun HttpsClient.searchJson(call: HttpsCall, service: OnlineService, address: String): Any? {
    val (status, text) = fetchText(call, HttpsRequest(service, address, MAX_JSON_BYTES))
    if (status == HttpURLConnection.HTTP_NOT_FOUND) return null
    if (!isHttpSuccess(status)) throw openSubtitlesHttpFailure(status)
    return parseStrictJson(text)
}

private fun syntheticSubtitleId(provider: SubtitleProvider, uniqueKey: String): Int {
    val raw = "${provider.id}:$uniqueKey".hashCode() and Int.MAX_VALUE
    return -raw - 1
}

private fun subdlLanguageCode(code: String): String = when (val lower = code.trim().lowercase(Locale.US)) {
    "pt-br" -> "BR_PT"
    "zh-tw" -> "ZH_BG"
    "zh-cn" -> "ZH"
    else -> lower.substringBefore('-').uppercase(Locale.US)
}

private fun normalizeSubDlLanguage(raw: String, fallbackLanguage: String): String {
    val clean = raw.trim().lowercase(Locale.US).replace('_', '-')
    if (clean.isEmpty()) return fallbackLanguage
    if (OPEN_SUBTITLES_LANGUAGE_CODE.matches(clean)) return clean
    return when (clean) {
        "brazillian-portuguese", "brazilian-portuguese", "br-pt" -> "pt-br"
        "big-5-code", "zh-bg" -> "zh-tw"
        "chinese-bg-code", "chinese" -> "zh-cn"
        else -> COMMON_SUBTITLE_LANGUAGES.firstOrNull {
            it.name.equals(raw.trim(), ignoreCase = true)
        }?.code ?: fallbackLanguage
    }
}

private fun JSONObject.nonNullText(key: String): String =
    (opt(key) as? String)?.trim().orEmpty()
