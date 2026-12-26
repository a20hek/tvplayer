package app.mpvnova.player

import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicReference

internal const val HTTP_TOO_MANY_REQUESTS = 429

enum class OpenSubtitlesFailureReason {
    INVALID_REQUEST, UNSAFE_HOST, AUTHENTICATION, QUOTA, RATE_LIMIT, HTTP,
    NETWORK, TIMEOUT, CANCELLED, INVALID_RESPONSE, SIZE_LIMIT, UNSUPPORTED_SUBTITLE, CACHE,
}

/** Never holds a server's text, an address, a path or a key. */
class OpenSubtitlesException(val reason: OpenSubtitlesFailureReason) :
    IOException("Online subtitles failed: ${reason.name}")

internal fun fail(reason: OpenSubtitlesFailureReason): Nothing = throw OpenSubtitlesException(reason)

/** A subtitle service. Its calls block, so make them on a worker thread, one at a time. Any thread may [cancel]. */
internal abstract class SubtitleClient {
    protected val https = HttpsClient()
    protected val active = AtomicReference<HttpsCall?>()

    fun cancel() {
        active.get()?.cancel()
    }
}

/** Runs [action] as the only job of [active], and turns whatever goes wrong into an [OpenSubtitlesException]. */
internal fun <T> subtitleCall(active: AtomicReference<HttpsCall?>, action: (HttpsCall) -> T): T {
    val call = HttpsCall()
    active.set(call)
    val deadline = call.startDeadline()
    try {
        return action(call)
    } catch (error: IOException) {
        throw subtitleFailure(call, error)
    } catch (_: JSONException) {
        fail(OpenSubtitlesFailureReason.INVALID_RESPONSE)
    } finally {
        deadline.cancel(false)
        active.set(null)
    }
}

private fun subtitleFailure(call: HttpsCall, error: IOException): OpenSubtitlesException {
    val problem = call.stopped() ?: (error as? HttpsException)?.problem
    if (problem == null && error is OpenSubtitlesException) return error
    return OpenSubtitlesException(
        when (problem) {
            HttpsProblem.ADDRESS -> OpenSubtitlesFailureReason.UNSAFE_HOST
            HttpsProblem.SIZE -> OpenSubtitlesFailureReason.SIZE_LIMIT
            HttpsProblem.REPLY -> OpenSubtitlesFailureReason.INVALID_RESPONSE
            HttpsProblem.CANCELLED -> OpenSubtitlesFailureReason.CANCELLED
            HttpsProblem.TIMEOUT -> OpenSubtitlesFailureReason.TIMEOUT
            null -> if (error is SocketTimeoutException) OpenSubtitlesFailureReason.TIMEOUT
            else OpenSubtitlesFailureReason.NETWORK
        },
    )
}

internal fun openSubtitlesHttpFailure(status: Int): OpenSubtitlesException = OpenSubtitlesException(
    when (status) {
        HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN ->
            OpenSubtitlesFailureReason.AUTHENTICATION
        HttpURLConnection.HTTP_NOT_ACCEPTABLE -> OpenSubtitlesFailureReason.QUOTA
        HTTP_TOO_MANY_REQUESTS -> OpenSubtitlesFailureReason.RATE_LIMIT
        else -> OpenSubtitlesFailureReason.HTTP
    },
)

internal fun subtitleFailureText(error: IOException): String = when ((error as? OpenSubtitlesException)?.reason) {
    OpenSubtitlesFailureReason.AUTHENTICATION -> "The key or sign-in wasn't accepted."
    OpenSubtitlesFailureReason.QUOTA -> "No downloads are left for today."
    OpenSubtitlesFailureReason.RATE_LIMIT -> "Too many requests. Try again in a minute."
    OpenSubtitlesFailureReason.NETWORK -> "The service can't be reached."
    OpenSubtitlesFailureReason.TIMEOUT -> "The service took too long to answer."
    OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE -> "This isn't a subtitle file the player can show."
    OpenSubtitlesFailureReason.SIZE_LIMIT -> "The file is too large for subtitles."
    OpenSubtitlesFailureReason.CACHE -> "There is no room to save the subtitles."
    else -> "Something went wrong. Try again."
}
