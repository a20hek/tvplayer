package app.mpvnova.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SubtitlesBesideTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun subtitleBaseMatchesNamesWithASeparator() {
        assertTrue(subtitleBaseMatchesVideo("Episode_01-en", "Episode_01"))
        assertTrue(subtitleBaseMatchesVideo("Episode_01_eng", "Episode_01"))
        assertTrue(subtitleBaseMatchesVideo("Episode_01 English", "Episode_01"))
    }

    @Test
    fun matchingLocalSubtitleFilesFindsExactPrefixAndSubdirectoryMatches() {
        val root = folder.root.canonicalFile
        val video = File(root, "Episode_01.mp4").also { it.writeText("video") }
        File(root, "Episode_01.ass").writeText("exact")
        File(root, "Episode_01.extra.srt").writeText("prefix")
        File(root, "Episode_010.srt").writeText("adjacent")
        File(root, "OtherEpisode_01.srt").writeText("suffix")
        File(root, "Unrelated.ass").writeText("unrelated")
        File(root, "subs").mkdir()
        File(root, "subs/Episode_01.vtt").writeText("nested")

        val names = matchingLocalSubtitleFiles(video).map { it.name }

        assertEquals(
            listOf("Episode_01.ass", "Episode_01.vtt", "Episode_01.extra.srt"),
            names
        )
    }

    @Test
    fun matchingLocalSubtitleFilesSupportsSharedAndEpisodeSpecificSubtitleFolders() {
        val root = folder.root.canonicalFile
        val episodeOne = File(root, "Show.S01E01.mkv").also { it.writeText("episode one") }
        val episodeTwo = File(root, "Show.S01E02.mkv").also { it.writeText("episode two") }
        File(root, "subtitles").mkdir()
        File(root, "subtitles/Show.S01E01.ass").writeText("shared folder exact")
        File(root, "subtitles/Show.S01E02.ass").writeText("shared folder other episode")
        File(root, "subtitles/Show.S01E01").mkdir()
        File(root, "subtitles/Show.S01E01/English.ass").writeText("episode folder language name")
        File(root, "subtitles/Show.S01E01/Signs.srt").writeText("episode folder signs")
        File(root, "subtitles/Show.S01E02").mkdir()
        File(root, "subtitles/Show.S01E02/English.ass").writeText("episode two language name")
        File(root, "subtitles/Unrelated").mkdir()
        File(root, "subtitles/Unrelated/English.ass").writeText("unrelated folder")

        assertEquals(
            listOf("Show.S01E01.ass", "English.ass", "Signs.srt"),
            matchingLocalSubtitleFiles(episodeOne).map { it.name }
        )
        assertEquals(
            listOf("Show.S01E02.ass", "English.ass"),
            matchingLocalSubtitleFiles(episodeTwo).map { it.name }
        )
    }
}
