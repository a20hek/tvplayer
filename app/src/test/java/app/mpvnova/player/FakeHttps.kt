package app.mpvnova.player

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

internal class FakeReply(
    val status: Int = 200,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
    val onClose: () -> Unit = {},
)

internal fun redirectTo(address: String) = FakeReply(302, headers = mapOf("Location" to address))

internal class FakeHttps(private vararg val replies: FakeReply) {
    val opened = mutableListOf<FakeConnection>()
    val client = HttpsClient { url -> FakeConnection(url, replies[opened.size]).also { opened += it } }
}

internal class FakeConnection(url: URL, private val reply: FakeReply) : HttpURLConnection(url) {
    val sentHeaders = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER)
    val sentBody = ByteArrayOutputStream()

    override fun connect() = Unit
    override fun disconnect() = Unit
    override fun usingProxy() = false
    override fun getResponseCode(): Int = reply.status
    override fun getHeaderField(name: String): String? = reply.headers[name]
    override fun getInputStream(): InputStream = object : ByteArrayInputStream(reply.body) {
        override fun close() = reply.onClose()
    }
    override fun getOutputStream(): OutputStream = sentBody

    override fun setRequestProperty(key: String, value: String) {
        sentHeaders[key] = value
    }
}
