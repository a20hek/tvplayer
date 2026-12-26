package app.mpvnova.player

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val SRT = "1\r\n00:00:01,000 --> 00:00:02,000\r\nHello\r\n"
private const val ASS = "[Script Info]\nTitle: x\n[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,Hi\n"

class SubtitleDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun download(reply: ByteArray, query: OpenSubtitlesQuery? = null): File =
        SubtitleCache.add(folder.root) { partial ->
            FakeHttps(FakeReply(body = reply)).client.downloadSubtitle(
                HttpsCall(), OnlineService.SUBDL_FILES, "https://dl.subdl.com/a.zip", partial, query = query,
            )
        }

    private fun refusal(reply: ByteArray): OpenSubtitlesFailureReason? = try {
        subtitleCall(AtomicReference()) { download(reply) }
        null
    } catch (error: OpenSubtitlesException) {
        error.reason
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
        return bytes.toByteArray()
    }

    @Test
    fun recognisesTextSubtitles() {
        val accepted = listOf(
            SRT to "srt",
            "\uFEFF\n00:00:01.5 --> 00:00:02.5\nno number" to "srt",
            "WEBVTT\n\n00:01.000 --> 00:02.000\nHi" to "vtt",
            ASS to "ass",
            "{0}{50}Hello" to "sub",
        )
        for ((text, extension) in accepted) assertEquals(text, extension, subtitleExtension(text.toByteArray()))
        assertEquals("srt", subtitleExtension(byteArrayOf(-1, -2) + SRT.toByteArray(Charsets.UTF_16LE)))
        // Not valid UTF-8, as many old subtitles aren't.
        assertEquals("srt", subtitleExtension(SRT.replace("Hello", "Olá").toByteArray(Charsets.ISO_8859_1)))
    }

    @Test
    fun refusesEverythingElse() {
        val refused = listOf(
            "", "<html>00:00:01,000 --> 00:00:02,000</html>", """{"error":"no"}""", "just words",
            // Playlists the player would follow to other files, with a real cue further down.
            "#EXTM3U\nfile:///sdcard/a.mkv\n$SRT", "# mpv EDL v0\n/sdcard/a.mkv\n$SRT",
            "ffconcat version 1.0\nfile a.mkv\n$SRT", "[playlist]\nFile1=/sdcard/a.mkv\n$SRT",
            // Fonts and pictures packed into a subtitle.
            "$ASS\n[Fonts]\nfontname: x.ttf\n!!!!", "$ASS\n  [graphics]\nfilename: x.png\n!!!!",
            "$SRT\u0000\u0001\u0002",
        )
        for (text in refused) assertEquals(text, null, subtitleExtension(text.toByteArray()))
        assertEquals(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE, refusal("just words".toByteArray()))
        assertEquals(emptyList<String>(), File(folder.root, "subtitles").list()?.toList())
    }

    @Test
    fun aZipCantChooseWhereItsFilesGo() {
        val saved = download(zip("../../escape.srt" to SRT.toByteArray(), "/tmp/readme.txt" to ByteArray(3)))
        assertEquals(File(folder.root, "subtitles"), saved.parentFile)
        assertTrue(saved.name, Regex("""subtitle\d+\.srt""").matches(saved.name))
        assertEquals(SRT, saved.readText())
        assertEquals(listOf(saved), folder.root.walk().filter { it.isFile }.toList())
    }

    @Test
    fun takesTheRightEpisodeFromAZip() {
        val episodes = zip(
            "Show.S01E01.srt" to SRT.replace("Hello", "one").toByteArray(),
            "Show.S01E12.srt" to SRT.replace("Hello", "twelve").toByteArray(),
            "Show.S01E02.vtt" to "WEBVTT\n\n00:01.000 --> 00:02.000\ntwo".toByteArray(),
        )
        val saved = download(episodes, OpenSubtitlesQuery("Show", season = 1, episode = 2))
        assertTrue(saved.readText().endsWith("two"))
        assertEquals("vtt", saved.extension)
    }

    @Test
    fun refusesHostileZips() {
        val many = Array(300) { "$it.srt" to SRT.toByteArray() }
        // 9 MB of spaces pack into a few kilobytes.
        val bomb = zip("a.srt" to SRT.toByteArray() + ByteArray(9 * 1024 * 1024) { ' '.code.toByte() })
        val damaged = zip("a.srt" to SRT.toByteArray()).copyOf(40)
        assertTrue(bomb.size < 100_000)
        assertEquals(OpenSubtitlesFailureReason.SIZE_LIMIT, refusal(zip(*many)))
        assertEquals(OpenSubtitlesFailureReason.SIZE_LIMIT, refusal(bomb))
        assertEquals(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE, refusal(damaged))
        assertEquals(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE, refusal(zip("run.sh" to SRT.toByteArray())))
        assertEquals(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE, refusal(zip("a.srt" to zip("b.srt" to SRT.toByteArray()))))
    }

    @Test
    fun keepsFourFilesAndNeverRemovesOneInUse() {
        val inUse = download(SRT.toByteArray())
        val old = List(3) { index -> download(SRT.toByteArray()).also { it.setLastModified(1000L + index) } }
        old.forEach(SubtitleCache::release)
        val newest = download(SRT.toByteArray())
        assertTrue(inUse.exists() && newest.exists())
        assertFalse(old[0].exists())
        assertTrue(old[1].exists() && old[2].exists())
        for (file in listOf(inUse, newest)) SubtitleCache.discard(file)
        assertFalse(inUse.exists())
    }

    @Test
    fun aFifthIsAddedWhenFourAreInUse() {
        val files = List(5) { download(SRT.toByteArray()) }
        assertTrue(files.all { it.exists() })
        files.forEach(SubtitleCache::discard)
    }

    @Test
    fun onlyDeletesItsOwnFiles() {
        val film = folder.newFile("film.srt")
        SubtitleCache.discard(film)
        assertTrue(film.exists())
    }

    @Test
    fun readsWhatTheServerSentUnchanged() {
        val bytes = SRT.replace("Hello", "Olá").toByteArray(Charsets.ISO_8859_1)
        assertArrayEquals(bytes, download(bytes).readBytes())
    }

    @Test
    fun cancellingLeavesNothingBehind() {
        val call = HttpsCall()
        try {
            SubtitleCache.add(folder.root) { partial ->
                partial.writeText(SRT)
                call.cancel()
                call.complete()
                "srt"
            }
            fail("Cancelled, but the file was kept")
        } catch (error: HttpsException) {
            assertEquals(HttpsProblem.CANCELLED, error.problem)
        }
        assertEquals(0, File(folder.root, "subtitles").list()?.size)
    }
}
