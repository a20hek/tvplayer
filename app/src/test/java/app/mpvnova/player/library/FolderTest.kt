package app.mpvnova.player.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

class FolderTest {
    private val usb = Drive("/storage/1234-ABCD", "Holiday Drive")
    private val own = Drive("/storage/emulated/0", "This TV")

    /** The folders to choose from when [paths] are on [drives], and the files in each. */
    private fun choices(vararg drives: Drive, paths: List<String>): List<Pair<String, List<String>>> =
        Shelf(drives.toList(), paths.map { describeVideo(it, 0, numbered = false) }, ready = true).folders
            .map { folder -> folder.name to folder.videos.map { it.file.name } }

    private fun on(drive: Drive, vararg names: String) = names.map { "${drive.path}/$it" }

    @Test
    fun showsTheFoldersOfADriveInOrderWhateverTheirCase() {
        val paths = on(usb, "movies/Up.mkv", "TV/Dark/S01E10.mkv", "Anime/b.mkv", "TV/Dark/s01e02.mkv", "Anime/A.mkv")
        assertEquals(
            listOf(
                "Anime" to listOf("A.mkv", "b.mkv"),
                "movies" to listOf("Up.mkv"),
                "TV" to listOf("s01e02.mkv", "S01E10.mkv"),
            ),
            choices(usb, paths = paths),
        )
    }

    @Test
    fun aFolderThatHoldsEverythingIsLeftOut() {
        val deep = on(usb, "Media/All/TV/2.mkv", "Media/All/Films/Up.mkv", "Media/All/TV/1.mkv")
        val folders = listOf("Films" to listOf("Up.mkv"), "TV" to listOf("1.mkv", "2.mkv"))
        assertEquals(folders, choices(usb, paths = deep))
        assertEquals(
            "files beside its folders go under its own name",
            listOf("All" to listOf("Heat.mkv")) + folders,
            choices(usb, paths = deep + on(usb, "Media/All/Heat.mkv")),
        )
        assertEquals(
            "the last folder there is",
            listOf("All" to listOf("1.mkv", "2.mkv")),
            choices(usb, paths = on(usb, "Media/All/2.mkv", "Media/All/1.mkv")),
        )
    }

    @Test
    fun filesDirectlyOnTheDriveGoUnderTheNameOfItsFolder() {
        assertEquals(
            listOf("1234-ABCD" to listOf("Heat.mkv", "up.mkv"), "Films" to listOf("Moon.mkv")),
            choices(usb, paths = on(usb, "up.mkv", "Films/Moon.mkv", "Heat.mkv")),
        )
        assertEquals(listOf("1234-ABCD" to listOf("up.mkv")), choices(usb, paths = on(usb, "up.mkv")))
    }

    @Test
    fun everyDriveHasItsOwnFolders() {
        val beside = Drive("/storage/1234-ABCDE", "Similar Name")
        val empty = Drive("/storage/0000-0000", "Empty")
        val paths = on(own, "Movies/Up.mkv", "Download/a.mkv") + on(usb, "Media/TV/1.mkv", "Media/Films/Heat.mkv") +
            on(beside, "Zoo.mkv")
        assertEquals(
            listOf(
                "Films" to listOf("Heat.mkv"), "TV" to listOf("1.mkv"),
                "1234-ABCDE" to listOf("Zoo.mkv"),
                "Download" to listOf("a.mkv"), "Movies" to listOf("Up.mkv"),
            ),
            choices(usb, empty, beside, own, paths = paths),
        )
        assertEquals(emptyList<Any>(), choices(paths = emptyList()))
        val shelf = Shelf(listOf(usb, own), paths.map { describeVideo(it, 0, numbered = false) }, ready = true)
        assertEquals("each knows its drive", listOf(usb, usb, own, own), shelf.folders.map { it.drive })
    }

    @Test
    fun namesKeepTheOrderThePatternGave() {
        // What the app sorted by at first. Android's \d is every decimal digit there is, which Java writes \p{Nd}.
        fun key(video: Video) = Regex("""\p{Nd}+""")
            .replace(video.path.lowercase(Locale.ROOT)) { it.value.padStart(6, '0') }

        val parts = listOf(
            "a", "B", "b", "é", "É", "e\u0301", "Ç", "ß", "İ", "ı", "z", "Ж", "日本", "0", "1", "01", "2", "10", "000010",
            "999999", "1000000", "12345678901", "٣", "९८", "１２", "²", "Ⅷ", "½", "\uD835\uDFD7", "\uD83C\uDFAC", "\uD835",
            " ", ".", "-", "_", "/", "(", "Episode ", "episode ", "S01E",
        )
        val random = Random(7)
        val made = List(5000) { n ->
            Video("/storage/USB/" + List(random.nextInt(1, 7)) { parts.random(random) }.joinToString(""), n.toLong(), "")
        }
        val keys = made.map(::key)
        assertTrue("some have the same key, so their order must stay", keys.distinct().size < made.size)
        // Each has its own time, so two with the same name are told apart.
        assertEquals(made.sortedBy(::key), sortedByName(made))
        assertEquals(made.reversed().sortedBy(::key), sortedByName(made.reversed()))
    }

    @Test
    fun numbersCountAsNumbers() {
        val names = listOf("Episode 2", "episode 10", "Episode 0100", "Episode 1000000", "Episode 99999999", "Extra")
        val videos = names.map { Video("/storage/USB/$it.mkv", 0, it) }
        assertEquals(names, sortedByName(videos.shuffled(Random(7))).map { it.title })
    }
}
