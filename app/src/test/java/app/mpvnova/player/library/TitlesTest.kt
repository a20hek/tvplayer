package app.mpvnova.player.library

import app.mpvnova.player.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val HOUR = 3_600_000L

class TitlesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun read(path: String, numbered: Boolean = false) =
        describeVideo("/storage/USB/$path", 0, numbered).run { listOf(title, year, season, episode, episodeTitle) }

    @Test
    fun readsNamesOfFilmsAndEpisodes() {
        val names = mapOf(
            "Movies/Arrival.2016.1080p.BluRay.x264.mkv" to listOf("Arrival", 2016, null, null, null),
            "Movies/Heat (1995).mp4" to listOf("Heat", 1995, null, null, null),
            "Movies/Heat.1995.Cut.m3u8" to listOf("Heat 1995 Cut", null, null, null, null),
            "Blade Runner 2049.mkv" to listOf("Blade Runner 2049", null, null, null, null),
            "Movies/Moon (2009)/movie.mkv" to listOf("Moon", 2009, null, null, null),
            "TV/Dark.S02E03.Ghosts.1080p.WEB-DL.mkv" to listOf("Dark", null, 2, 3, "Ghosts"),
            "TV/Dark/Season 2/S02E03 - Ghosts.mkv" to listOf("Dark", null, 2, 3, "Ghosts"),
            "TV/Dark/Season 3/Episode 4.mkv" to listOf("Dark", null, 3, 4, null),
            "TV/Dark (2017)/Specials/S00E01.mkv" to listOf("Dark", 2017, 0, 1, null),
            "TV/Dark/Specials/Episode 1.mkv" to listOf("Dark", null, 0, 1, null),
        )
        for ((path, expected) in names) assertEquals(path, expected, read(path))
    }

    @Test
    fun aNumberIsAnEpisodeOnlyAmongOthers() {
        assertEquals(listOf("Dark", null, 1, 3, "Past and Present"), read("Dark/03 - Past and Present.mkv", numbered = true))
        assertNull(read("Films/300.mkv")[3])
    }

    @Test
    fun looksThroughADriveForVideosOnly() {
        val names = listOf(
            "Dark/Season 1/01.mkv", "Dark/Season 1/02.mkv", "Heat (1995).mkv", "Heat (1995)-trailer.mkv",
            "Heat-sample.mkv", ".hidden/a.mkv", "Android/data/b.mkv", "virus.apk", "notes.txt", "._Heat.mkv",
        )
        for (name in names) File(folder.root, name).apply { parentFile?.mkdirs() }.writeText("x")
        val drive = Drive(folder.root.path, "USB", removable = true)
        val found = scan(listOf(drive), emptyMap())
        assertEquals(setOf("Dark" to 1, "Dark" to 2, "Heat" to null), found.map { it.title to it.episode }.toSet())

        val known = found.associate { it.path to it.copy(title = "Kept") }
        assertTrue(scan(listOf(drive), known).all { it.title == "Kept" })
        found.forEach { it.file.setLastModified(1000) }
        assertTrue("changed files are read again", scan(listOf(drive), known).none { it.title == "Kept" })
    }

    private fun episode(season: Int, number: Int, modified: Long = 0, title: String = "Dark", path: String = "") =
        Video("/$title/$season/$number$path.mkv", modified, title, season = season, episode = number)

    @Test
    fun putsEpisodesTogetherInOrder() {
        val videos = listOf(
            episode(2, 1), episode(0, 1), episode(1, 2), episode(1, 1), episode(1, 1, modified = 5, path = "-better"),
            Video("/Dark.mkv", 0, "Dark"), Video("/It 1990.mkv", 0, "It", 1990), Video("/It 2017.mkv", 0, "It", 2017),
        )
        val titles = titlesOf(videos)
        val show = titles.single { it.isShow }
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1, 0 to 1), show.videos.map { it.season to it.episode })
        assertEquals("the newer of two copies", 5L, show.videos.first().modifiedMs)
        assertEquals(listOf("Dark" to null, "It" to 1990, "It" to 2017), titles.filter { !it.isShow }.map { it.name to it.year })
        assertEquals("every title has its own id", titles.size, titles.map { it.id }.distinct().size)
    }

    private val show = titlesOf(listOf(episode(1, 1), episode(1, 2), episode(1, 3))).single()
    private fun at(ms: Long, time: Long = 1, done: Boolean = false) = Progress(ms, HOUR, done, time)
    private fun history(vararg seen: Pair<Int, Progress>): (String) -> Progress? {
        val byPath = seen.associate { (number, progress) -> show.videos[number - 1].path to progress }
        return byPath::get
    }

    @Test
    fun goesOnWhereYouStopped() {
        fun next(vararg seen: Pair<Int, Progress>) =
            nextUp(show, history(*seen))?.let { it.video.episode to it.progress?.positionMs }
        assertNull(next())
        assertEquals(1 to HOUR / 2, next(1 to at(HOUR / 2)))
        assertEquals("the credits count as seen", 2 to null, next(1 to at(HOUR * 95 / 100)))
        assertEquals("the last one played", 1 to HOUR / 2, next(2 to at(HOUR / 3, 1), 1 to at(HOUR / 2, 2)))
        assertEquals("seen ones are passed over", 3 to null, next(2 to at(0, 1, done = true), 1 to at(0, 2, done = true)))
        assertNull("all seen", next(3 to at(0, 1, done = true)))
    }

    @Test
    fun spoilersStayHidden() {
        val seen = history(1 to at(0, done = true))
        assertEquals(listOf(true, true, false), show.videos.map { mayReveal(it, show, hideSpoilers = true, seen) })
        assertTrue(show.videos.all { mayReveal(it, show, hideSpoilers = false, seen) })
        assertFalse(mayReveal(show.videos[1], show, hideSpoilers = true) { null })
    }

    @Test
    fun languagesAreTheSameHoweverTheyAreWritten() {
        for (code in listOf("de", "deu", "ger", "de-AT")) assertEquals(code, "German", languageName(code))
        for (code in listOf(null, "", "und", "zxx", "x", "track name")) assertNull(code, languageName(code))
        for ((name, code) in listOf(".en.srt" to "en", "English.ass" to "English", " - forced_de.srt" to "de", ".srt" to null))
            assertEquals(name, code, languageOfFile(name))
        for ((a, b) in listOf("en" to "eng", "English" to "en", "FR" to "fre", "zh-Hans" to "chi")) assertTrue(a, sameLanguage(a, b))
        for ((a, b) in listOf("en" to "es", "ja" to "zh", "" to "", "" to "en")) assertFalse(a, sameLanguage(a, b))
    }
}
