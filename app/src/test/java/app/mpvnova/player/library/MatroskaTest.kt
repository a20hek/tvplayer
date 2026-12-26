package app.mpvnova.player.library

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

class MatroskaTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** An element with its length written in eight bytes, as large files do. */
    private fun element(id: Long, content: ByteArray, size: Long = content.size.toLong()): ByteArray {
        val name = (3 downTo 0).map { (id shr 8 * it).toByte() }.dropWhile { it == 0.toByte() }.toByteArray()
        return name + bytes(1) + ByteArray(7) { (size shr 8 * (6 - it)).toByte() } + content
    }

    private fun track(kind: Int, codec: String, vararg more: ByteArray) =
        element(0xAE, more.fold(element(0x83, bytes(kind)) + element(0x86, codec.toByteArray())) { all, next -> all + next })

    private val header = element(0x1A45DFA3, ByteArray(4))
    private val list = element(
        0x1654AE6B,
        track(1, "V_MPEGH/ISO/HEVC", element(0xE0, element(0xB0, bytes(0x0F, 0x00)) + element(0xBA, bytes(0x06, 0x40)))) +
            track(2, "A_TRUEHD", element(0x22B59C, "jpn".toByteArray()), element(0xE1, element(0x9F, bytes(8)))) +
            track(0x11, "S_TEXT/ASS", element(0x22B59C, "ger".toByteArray())) + track(0x11, "S_TEXT/UTF8"),
    )

    private fun read(content: ByteArray) =
        matroskaTracks(folder.newFile().apply { writeBytes(content) }).map { listOf(it.kind, it.language, it.width, it.height, it.channels) }

    private val expected = listOf(
        listOf(Stream.Kind.VIDEO, "English", 3840, 1600, 0),
        listOf(Stream.Kind.AUDIO, "Japanese", 0, 0, 8),
        listOf(Stream.Kind.SUBTITLES, "German", 0, 0, 0),
        listOf(Stream.Kind.SUBTITLES, "English", 0, 0, 0),
    )

    @Test
    fun readsTheTracks() {
        assertEquals(expected, read(header + element(0x18538067, element(0xEC, ByteArray(99)) + list)))
        val endless = (1L shl 56) - 1
        assertEquals("of unknown length", expected, read(header + element(0x18538067, list, endless)))
    }

    @Test
    fun survivesFilesMadeToBreakIt() {
        val segment = element(0x18538067, list)
        val none = emptyList<List<Any?>>()
        val tooMany = element(0x18538067, element(0x1654AE6B, ByteArray(0), size = 1L shl 31))
        val otherStart = element(0xEC, ByteArray(4)) + segment
        for (file in listOf(ByteArray(0), header, otherStart, header + tooMany, ByteArray(64) { -1 }, ByteArray(64)))
            assertEquals(none, read(file))
        val whole = header + segment
        val random = Random(1)
        repeat(3000) {
            val broken = whole.copyOf(random.nextInt(1, whole.size + 1))
            repeat(random.nextInt(1, 6)) { broken[random.nextInt(broken.size)] = random.nextInt().toByte() }
            read(broken)
        }
    }

    @Test
    fun saysHowGoodThePictureIs() {
        fun quality(width: Int, height: Int) = Facts(0, width, height, null, emptyList(), 0, emptyList()).run { quality to lines }
        assertEquals("4K" to "4K", quality(3840, 1600))
        assertEquals("HD" to "1080p", quality(1920, 800))
        assertEquals("HD" to "720p", quality(960, 720))
        assertEquals(null to "480p", quality(640, 480))
        assertEquals(null to null, quality(0, 0))
    }
}
