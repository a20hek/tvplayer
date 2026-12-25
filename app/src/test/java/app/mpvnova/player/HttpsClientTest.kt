package app.mpvnova.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEARCH = "https://api.opensubtitles.com/api/v1/subtitles?query=film"

class HttpsClientTest {
    private fun request(
        address: String, method: String = "GET", body: String? = null, maxBytes: Int = 100,
    ) = HttpsRequest(
        OnlineService.OPENSUBTITLES_API, address, maxBytes, method = method,
        headers = mapOf("Api-Key" to "secret-key"), jsonBody = body,
    )

    private fun problem(net: FakeHttps, request: HttpsRequest, call: HttpsCall = HttpsCall()): HttpsProblem? = try {
        net.client.fetchText(call, request)
        null
    } catch (error: HttpsException) {
        error.problem
    }

    @Test
    fun refusesEveryAddressButHttpsOnAKnownHost() {
        val refused = listOf(
            "http://api.opensubtitles.com/", "ftp://api.opensubtitles.com/", "file:///sdcard/film.mkv",
            "https://example.com/", "https://api.opensubtitles.com.example.com/", "https://example.com/api.opensubtitles.com",
            "https://api.opensubtitles.com@example.com/", "https://user@api.opensubtitles.com/",
            "https://api.opensubtitles.com:8443/", "https://127.0.0.1/", "https://api.opensubtitles.com./",
            "https://api.opensubtitles.com\\@example.com/", "https://api.opensubtitles.com/\r\nHost: example.com",
            "//api.opensubtitles.com/", "",
            // A real host, but one of another service: keys must not cross over.
            "https://sub.wyzie.io/search",
        )
        for (address in refused) {
            val net = FakeHttps(FakeReply())
            assertEquals(address, HttpsProblem.ADDRESS, problem(net, request(address)))
            assertTrue(address, net.opened.isEmpty())
        }
    }

    @Test
    fun checksTheAddressAgainAfterEveryRedirect() {
        val escapes = listOf(
            "http://api.opensubtitles.com/", "https://example.com/", "//example.com/", "file:///etc/hosts",
            "https://dl.opensubtitles.com/", "ht tp://", "",
        )
        for (target in escapes) {
            val net = FakeHttps(redirectTo("/moved"), redirectTo(target), FakeReply())
            assertEquals(target, HttpsProblem.ADDRESS, problem(net, request(SEARCH)))
            assertEquals(target, 2, net.opened.size)
        }
    }

    @Test
    fun followsRedirectsThatStayWithTheService() {
        val net = FakeHttps(redirectTo("https://vip-api.opensubtitles.com/b"), redirectTo("c"), FakeReply(body = "ok".toByteArray()))
        assertEquals(200 to "ok", net.client.fetchText(HttpsCall(), request(SEARCH)))
        assertEquals("https://vip-api.opensubtitles.com/c", net.opened.last().url.toString())
    }

    @Test
    fun givesUpOnARedirectLoop() {
        val net = FakeHttps(*Array(10) { redirectTo("/again") })
        assertEquals(HttpsProblem.ADDRESS, problem(net, request(SEARCH)))
        assertEquals(4, net.opened.size)
    }

    @Test
    fun neverSendsALoginTwice() {
        val net = FakeHttps(redirectTo("/elsewhere"), FakeReply())
        val (status, text) = net.client.fetchText(HttpsCall(), request(SEARCH, "POST", """{"password":"p"}"""))
        assertEquals(302 to "", status to text)
        assertEquals("""{"password":"p"}""", net.opened.single().sentBody.toString("UTF-8"))
    }

    @Test
    fun stopsReadingAtTheSizeLimit() {
        assertEquals(null, problem(FakeHttps(FakeReply(body = ByteArray(100) { 'a'.code.toByte() })), request(SEARCH)))
        assertEquals(HttpsProblem.SIZE, problem(FakeHttps(FakeReply(body = ByteArray(101))), request(SEARCH)))
        // A small gzip body can unpack to anything.
        val packed = FakeReply(body = ByteArray(9), headers = mapOf("Content-Encoding" to "gzip"))
        assertEquals(HttpsProblem.REPLY, problem(FakeHttps(packed), request(SEARCH)))
    }

    @Test
    fun ignoresTheTextOfAnError() {
        val net = FakeHttps(FakeReply(status = 500, body = ByteArray(5000)))
        assertEquals(500 to "", net.client.fetchText(HttpsCall(), request(SEARCH)))
    }

    @Test
    fun saysNothingAboutTheDeviceOrTheUser() {
        val net = FakeHttps(FakeReply())
        net.client.fetchText(HttpsCall(), request(SEARCH))
        val connection = net.opened.single()
        assertEquals(setOf("Accept", "Accept-Encoding", "Api-Key", "User-Agent"), connection.sentHeaders.keys)
        assertEquals("TVPlayer v${BuildConfig.VERSION_NAME}", connection.sentHeaders["User-Agent"])
        assertFalse(connection.useCaches)
        assertFalse(connection.instanceFollowRedirects)
        assertTrue(connection.connectTimeout > 0 && connection.readTimeout > 0)
    }

    @Test
    fun stopsWhenCancelledOrOutOfTime() {
        val cancelled = FakeHttps(FakeReply())
        assertEquals(HttpsProblem.CANCELLED, problem(cancelled, request(SEARCH), HttpsCall().apply { cancel() }))
        assertEquals(HttpsProblem.TIMEOUT, problem(FakeHttps(FakeReply()), request(SEARCH), HttpsCall(timeoutMillis = 0)))
        assertTrue(cancelled.opened.isEmpty())
    }
}
