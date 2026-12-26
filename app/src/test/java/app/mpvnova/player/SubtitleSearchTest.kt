package app.mpvnova.player

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SubtitleSearchTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** Another name would lose the keys, the sign-in and the switches of everyone who updates. */
    @Test
    fun keepsTheNamesOfWhatIsSaved() {
        val saved = SubtitleProvider.entries.associate { it to (it.switchKey to it.keyFile) }
        assertEquals("opensubtitles_enabled" to "opensubtitles-account", saved[SubtitleProvider.OPENSUBTITLES])
        assertEquals("wyzie_subtitles_enabled" to "wyzie-key", saved[SubtitleProvider.WYZIE])
        assertEquals("subdl_subtitles_enabled" to "subdl-key", saved[SubtitleProvider.SUBDL])
    }

    @Test
    fun hashesAFilmTheWayOpenSubtitlesDoes() {
        val film = folder.newFile("film.mkv")
        film.writeBytes(ByteArray(200_001) { (it * 7 + it / 251).toByte() })
        assertEquals("06c6864503c56b80", openSubtitlesMovieHash(film))
        film.writeBytes(ByteArray(1000))
        assertEquals("too small", null, openSubtitlesMovieHash(film))
        assertEquals("can't be read", null, openSubtitlesMovieHash(folder.root))
    }
}
