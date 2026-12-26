package app.mpvnova.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TracksTest {
    private fun subtitle(id: Int, title: String, lang: String = "eng", forced: Boolean = false) =
        Track(id, title, lang, forced)

    private fun audio(id: Int, lang: String, channels: Int = 2, title: String = "") =
        Track(id, title, lang, type = Track.AUDIO, channels = channels)

    @Test
    fun readsWhatMpvSaysAndSkipsWhatMakesNoSense() {
        val json = """[
            {"id":1,"type":"video"},
            {"id":2,"type":"audio","lang":"jpn","demux-channel-count":6,"selected":true},
            {"id":1,"type":"sub","title":"en.forced.srt","forced":true,"external-filename":"/a.en.forced.srt"},
            {"type":"sub"}, {"id":"3","type":"sub"}, "sub", null
        ]"""
        assertEquals(
            listOf(
                Track(1, "", "", type = "video"),
                Track(2, "", "jpn", type = Track.AUDIO, channels = 6, selected = true),
                Track(1, "en.forced.srt", "en", forced = true, file = "/a.en.forced.srt"),
            ),
            tracksFrom(json),
        )
        for (broken in listOf(null, "", "{}", "[")) assertEquals(emptyList<Track>(), tracksFrom(broken))
    }

    @Test
    fun readsChapters() {
        val chapters = chaptersFrom("""[{"title":" Opening ","time":1.5},{"time":90},{"title":"x"}]""")
        assertEquals(listOf("Opening" to 1500L, null to 90_000L), chapters.map { it.title to it.atMs })
    }

    @Test
    fun menusNameTracksByLanguageAndTellTwinsApart() {
        val tracks = listOf(
            audio(1, "jpn", channels = 6), audio(2, "ger"), audio(3, "", title = "Commentary"), audio(4, "und", 0),
            subtitle(1, "Full", "en"), subtitle(2, "Signs & Songs"), subtitle(3, "English SDH"),
            subtitle(4, "Dialogue", "eng"), subtitle(5, "", "spa"), subtitle(6, "", "spa"),
            subtitle(7, "", "fra").copy(file = "/found.srt"), subtitle(8, "de.srt", "de").copy(file = "/a.de.srt"),
            subtitle(9, "srt", "").copy(file = "/a.srt"),
        )
        assertEquals(
            listOf(
                "Japanese · 5.1", "German · Stereo", "Commentary · Stereo", "Track 4",
                "English · Full", "English · Signs", "English · SDH", "English · Dialogue",
                "Spanish 1", "Spanish 2", "French · Online", "German · File", "Subtitle File",
            ),
            tracks.map { nameOf(it, tracks, online = setOf("/found.srt")) },
        )
    }

    @Test
    fun findsTheChosenTrackInTheNextFile() {
        val next = listOf(
            subtitle(1, "[Group] Signs and Songs (English)"), subtitle(4, "Dialogue [Other]", "en"),
            subtitle(2, "Full Subtitles [Group]", "en"), subtitle(3, "Completo", "spa"),
        )
        fun pick(title: String, lang: String = "eng", forced: Boolean = false, among: List<Track> = next) =
            saved(subtitle(9, title, lang, forced), listOf(subtitle(9, title, lang, forced)))
                .match(among, Track.SUBTITLE)
        assertEquals("signs", 1, pick("Signs & Songs"))
        assertEquals("forced ones are signs", 1, pick("English", forced = true))
        assertEquals("dialogue", 2, pick("Full Subtitles"))
        assertEquals("the only one that fits", 3, pick("Something Else", "spa"))
        assertEquals("signs don't count as one that fits", 2, pick("Something Else", among = next - next[1]))
        assertEquals("another way to write the language", 3, pick("Completo", "es"))
        assertEquals("a language that isn't there", null, pick("Full Subtitles", "fra"))
    }

    @Test
    fun twinsAreFoundByTheirPlace() {
        val tracks = listOf(audio(1, "eng"), audio(2, "eng"), audio(3, "eng"))
        assertEquals(2, saved(tracks[1], tracks).match(tracks, Track.AUDIO))
    }

    @Test
    fun choicesCarryOverTogether() {
        val dub = SavedTrack("Dub", "eng")
        val signs = SavedTrack("Signs", "eng")
        val both = listOf(audio(1, "jpn"), audio(2, "eng"), subtitle(1, "Full"), subtitle(2, "Signs"))
        assertEquals(
            listOf(TrackChoice(Track.AUDIO, 2), TrackChoice(Track.SUBTITLE, 2)), Choices(dub, signs).of(both),
        )
        assertEquals("signs without the dub", emptyList<TrackChoice>(), Choices(dub, signs).of(both - both[1]))
        assertEquals(
            "off stays off", listOf(TrackChoice(Track.SUBTITLE, null)), Choices(subtitle = saved(null, both)).of(both),
        )
        assertEquals(emptyList<TrackChoice>(), Choices().of(both))
    }

    @Test
    fun tellsSignsFromDialogue() {
        val signs = listOf("Signs", "Signs & Songs", "S&S", "English (Forced)", "For English Audio")
        val dialogue = listOf("Full + Signs", "Dialogue", "Not Forced", "English", "Designs", "For Japanese Audio")
        for (title in signs) assertTrue(title, isCompanionSubtitleTrack(title, forced = false, "eng"))
        for (title in dialogue) assertFalse(title, isCompanionSubtitleTrack(title, forced = false, "eng"))
        assertTrue(isCompanionSubtitleTrack("Dialogue", forced = true))
    }
}
