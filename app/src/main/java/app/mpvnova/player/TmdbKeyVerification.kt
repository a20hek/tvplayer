package app.mpvnova.player

import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection

internal enum class TmdbKeyVerification { VERIFIED, REJECTED, UNAVAILABLE }

internal fun verifyTmdbKey(key: String): TmdbKeyVerification = try {
    val response = requestTmdbJson("authentication", key)
    when (response.opt("success") as? Boolean) {
        true -> TmdbKeyVerification.VERIFIED
        false -> TmdbKeyVerification.REJECTED
        null -> TmdbKeyVerification.UNAVAILABLE
    }
} catch (error: TmdbHttpException) {
    if (error.status == HttpURLConnection.HTTP_UNAUTHORIZED) TmdbKeyVerification.REJECTED
    else TmdbKeyVerification.UNAVAILABLE
} catch (_: IOException) {
    TmdbKeyVerification.UNAVAILABLE
} catch (_: JSONException) {
    TmdbKeyVerification.UNAVAILABLE
}
