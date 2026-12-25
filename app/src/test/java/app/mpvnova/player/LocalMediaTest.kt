package app.mpvnova.player

import app.mpvnova.player.playback.lockdownOptions
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class LocalMediaTest {
    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var storage: File

    @Before
    fun createStorage() {
        storage = folder.root.canonicalFile.resolve("storage").apply { mkdirs() }
    }

    private fun file(name: String, parent: File = storage) = File(parent, name).apply { writeText("x") }

    private fun resolve(path: String?) = LocalMedia.resolve(path, LocalMedia.VIDEO_EXTENSIONS, storage)

    private fun link(name: String, target: File) =
        File(storage, name).also { Files.createSymbolicLink(it.toPath(), target.toPath()) }

    @Test
    fun opensVideosAndLocalPlaylists() {
        for (name in listOf("film.mkv", "FILM.MP4", "cut.edl", "cut.m3u8", "list.m3u"))
            assertEquals(name, file(name), resolve("$storage/$name"))
        assertEquals("the real path", file("film.mkv"), resolve("$storage/sub/../film.mkv".also { File(storage, "sub").mkdir() }))
    }

    @Test
    fun refusesWhatIsNotAVideoOnSharedStorage() {
        val notes = file("notes.txt")
        file("song.mp3")
        file("no-extension")
        file("film.mkv")
        file("film.mkv", folder.root)
        File(storage, "folder.mkv").mkdir()
        link("disguised.mkv", notes)
        link("outside.mkv", File(folder.root, "film.mkv"))
        val refused = listOf(
            null, "", "film.mkv", "$storage/notes.txt", "$storage/song.mp3", "$storage/no-extension",
            "$storage/missing.mkv", "$storage/folder.mkv", "$storage/../film.mkv", "$storage/disguised.mkv",
            "$storage/outside.mkv", "$storage/film.mkv\u0000.mkv", "file://$storage/film.mkv",
            "http://example.com/film.mkv", "edl://$storage/film.mkv", "smb://nas/film.mkv", "content://media/1.mkv",
        )
        for (path in refused) assertEquals(path, null, resolve(path))
    }

    @Test
    fun theBrowserListsFoldersAndVideosOnly() {
        File(storage, "Season 1").mkdir()
        for (name in listOf("a.mkv", "b.MP4", "c.edl", "d.m3u8", "e.srt", "f.apk", "g.jpg", "h.mp3", "i.sh", "mkv")) file(name)
        val listed = storage.listFiles().orEmpty().filter { LocalMedia.isListed(it, LocalMedia.VIDEO_EXTENSIONS) }
        assertEquals(setOf("Season 1", "a.mkv", "b.MP4", "c.edl", "d.m3u8"), listed.map { it.name }.toSet())
    }

    @Test
    fun mpvStaysOfflineAndInert() {
        val options = lockdownOptions().toMap()
        for (name in listOf("config", "ytdl", "load-scripts", "load-unsafe-playlists", "curl-enabled"))
            assertEquals(name, "no", options[name])
        assertEquals("", options["input-ipc-server"])
        for (name in listOf("demuxer-lavf-o", "stream-lavf-o"))
            assertEquals(name, "protocol_whitelist=[file,crypto,data]", options[name])
    }
}
