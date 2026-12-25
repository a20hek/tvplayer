package app.mpvnova.player

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private const val CONNECT_TIMEOUT_MS = 10_000
private const val READ_TIMEOUT_MS = 15_000
private const val MAX_REDIRECTS = 3
private const val MAX_ADDRESS_LENGTH = 8192
private const val HTTPS_PORT = 443
private const val COPY_BUFFER_BYTES = 8192
private const val USER_AGENT = "TVPlayer v${BuildConfig.VERSION_NAME}"

@Suppress("MagicNumber") // Standard redirect codes.
private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

@Suppress("MagicNumber")
internal fun isHttpSuccess(status: Int): Boolean = status in 200..299

/** Every host this app may talk to, grouped by the service that runs them. */
internal enum class OnlineService(vararg hosts: String) {
    OPENSUBTITLES_API("api.opensubtitles.com", "vip-api.opensubtitles.com"),
    OPENSUBTITLES_FILES(
        "www.opensubtitles.com", "opensubtitles.com", "dl.opensubtitles.com", "dl.opensubtitles.org",
        "api.opensubtitles.com", "vip-api.opensubtitles.com",
    ),
    WYZIE("sub.wyzie.io", "sub.wyzie.ru"),
    SUBDL_API("api.subdl.com"),
    SUBDL_FILES("dl.subdl.com", "api.subdl.com"),
    TMDB_API("api.themoviedb.org"),
    TMDB_IMAGES("image.tmdb.org"),
    ;

    private val hosts = hosts.toSet()

    /** [address] when it is plain https on one of this service's hosts, otherwise null. */
    fun allowedUri(address: String): URI? {
        if (address.length > MAX_ADDRESS_LENGTH) return null
        val uri = try { URI(address) } catch (_: URISyntaxException) { return null }
        val plainHttps = uri.scheme.equals("https", ignoreCase = true) && uri.port in setOf(-1, HTTPS_PORT) &&
            uri.rawUserInfo == null && uri.rawFragment == null
        return uri.takeIf { plainHttps && it.host?.lowercase(Locale.ROOT) in hosts }
    }
}

/** [base] followed by the parameters that have a value. */
internal fun addressOf(base: String, vararg parameters: Pair<String, Any?>): String =
    parameters.filter { it.second != null }
        .joinToString("&", if ('?' in base) "$base&" else "$base?") { (name, value) ->
            "$name=" + URLEncoder.encode(value.toString(), "UTF-8")
        }

internal class HttpsRequest(
    val service: OnlineService,
    val address: String,
    val maxBytes: Int,
    val method: String = "GET",
    val accept: String = "application/json",
    /** Keys and tokens. They follow a redirect, but a redirect can't leave [service]. */
    val headers: Map<String, String> = emptyMap(),
    val jsonBody: String? = null,
)

internal enum class HttpsProblem { ADDRESS, SIZE, REPLY, CANCELLED, TIMEOUT }

/** Says only what kind of thing went wrong, so nothing private can reach a log through it. */
internal class HttpsException(val problem: HttpsProblem) : IOException("Request failed: ${problem.name}")

/**
 * The only way out to the network: https to a known host, checked again after every redirect,
 * with timeouts, a size limit, no cookies and no cache.
 */
internal class HttpsClient(
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    /** Returns the status, and writes the reply to [output] when it is a success. */
    fun fetch(call: HttpsCall, request: HttpsRequest, output: OutputStream): Int {
        var uri = request.service.allowedUri(request.address) ?: throw HttpsException(HttpsProblem.ADDRESS)
        var redirects = 0
        while (true) {
            val connection = connect(call, request, uri)
            try {
                val status = connection.responseCode
                // Never send a login or any other body a second time.
                if (status !in REDIRECT_CODES || request.method != "GET") {
                    if (isHttpSuccess(status)) copyReply(call, connection, request.maxBytes, output)
                    return status
                }
                if (redirects++ == MAX_REDIRECTS) throw HttpsException(HttpsProblem.ADDRESS)
                uri = redirectTarget(connection, uri, request.service)
            } finally {
                call.release(connection)
            }
        }
    }

    /** The status, and the reply as text (empty unless it is a success). */
    fun fetchText(call: HttpsCall, request: HttpsRequest): Pair<Int, String> {
        val output = ByteArrayOutputStream()
        val status = fetch(call, request, output)
        val text = decodeStrictly(output.toByteArray(), Charsets.UTF_8) ?: throw HttpsException(HttpsProblem.REPLY)
        return status to text
    }

    private fun connect(call: HttpsCall, request: HttpsRequest, uri: URI): HttpURLConnection {
        call.checkActive()
        val connection = open(uri.toURL())
        call.track(connection)
        var ready = false
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = request.method
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", request.accept)
            // A compressed reply could unpack to far more than the size limit.
            connection.setRequestProperty("Accept-Encoding", "identity")
            request.headers.forEach(connection::setRequestProperty)
            request.jsonBody?.let { sendJson(connection, it) }
            ready = true
            return connection
        } finally {
            if (!ready) call.release(connection)
        }
    }

    private fun sendJson(connection: HttpURLConnection, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setFixedLengthStreamingMode(bytes.size)
        connection.outputStream.use { it.write(bytes) }
    }

    private fun redirectTarget(connection: HttpURLConnection, from: URI, service: OnlineService): URI {
        val location = connection.getHeaderField("Location")?.ifEmpty { null }
        val target = try { location?.let(from::resolve) } catch (_: IllegalArgumentException) { null }
        return target?.let { service.allowedUri(it.toString()) } ?: throw HttpsException(HttpsProblem.ADDRESS)
    }

    private fun copyReply(call: HttpsCall, connection: HttpURLConnection, limit: Int, output: OutputStream) {
        val encoding = connection.getHeaderField("Content-Encoding")
        if (encoding != null && !encoding.equals("identity", ignoreCase = true))
            throw HttpsException(HttpsProblem.REPLY)
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var total = 0
        connection.inputStream.use { input ->
            while (true) {
                call.checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw HttpsException(HttpsProblem.SIZE)
                output.write(buffer, 0, count)
            }
        }
    }
}
