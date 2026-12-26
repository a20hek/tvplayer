package app.mpvnova.player.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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

    private fun number(id: Long, value: Int) = element(id, bytes(value shr 24, value shr 16, value shr 8, value))

    /** Two minutes long, in milliseconds. */
    private val info = element(0x1549A966, number(0x2AD7B1, 1_000_000) + element(0x4489, bytes(0x47, 0xEA, 0x60, 0)))
    private val soundTrack = track(2, "A_AAC", number(0xD7, 1))
    private val filmTrack = track(1, "V_MPEG4/ISO/AVC", number(0xD7, 2), element(0x63A2, ByteArray(30) { 7 }))
    private val otherFilmTrack = track(1, "V_VP9", number(0xD7, 3))
    private fun tracks(vararg entries: ByteArray) = element(0x1654AE6B, entries.reduce(ByteArray::plus))

    /** What a block starts with, and a picture that is nothing but [mark]. */
    private fun block(track: Int, mark: Int, flags: Int = 0) = bytes(0x80 or track, 0, 0, flags) + ByteArray(50) { mark.toByte() }
    private fun simple(track: Int, mark: Int, key: Boolean = true) = element(0xA3, block(track, mark, if (key) 0x80 else 0))
    private fun group(track: Int, mark: Int, key: Boolean = true) =
        element(0xA0, element(0xA1, block(track, mark)) + if (key) number(0x9B, 40) else element(0xFB, bytes(-40)))
    private fun cluster(seconds: Int, vararg blocks: ByteArray) =
        element(0x1F43B675, blocks.fold(number(0xE7, seconds * 1000), ByteArray::plus))

    private fun cue(seconds: Int, place: Int, track: Int = 2, vararg more: ByteArray) = element(
        0xBB, number(0xB3, seconds * 1000) + element(0xB7, more.fold(number(0xF7, track) + number(0xF1, place), ByteArray::plus)),
    )

    private fun seekHead(cues: Int) = element(0x114D9B74, element(0x4DBB, number(0x53AB, 0x1C53BB6B) + number(0x53AC, cues)))

    /**
     * A film with [clusters] at the seconds that they are listed under. [cues] is given the place of each, and the
     * index comes at the end or, with [indexFirst], before the pictures.
     */
    private fun film(
        clusters: Map<Int, ByteArray>,
        tracks: ByteArray = tracks(soundTrack, filmTrack),
        indexFirst: Boolean = false,
        cues: (Map<Int, Int>) -> ByteArray? = { places -> places.map { cue(it.key, it.value) }.reduce(ByteArray::plus) },
    ): ByteArray {
        fun index(places: Map<Int, Int>) = cues(places)?.let { element(0x1C53BB6B, it) } ?: ByteArray(0)
        val top = seekHead(0).size + info.size + tracks.size
        val indexSize = index(clusters.mapValues { 0 }).size
        var next = top + if (indexFirst) indexSize else 0
        val places = clusters.mapValues { (_, cluster) -> next.also { next += cluster.size } }
        val start = seekHead(if (indexFirst) top else next) + info + tracks
        val pictures = clusters.values.reduce(ByteArray::plus)
        return header + element(0x18538067, start + if (indexFirst) index(places) + pictures else pictures + index(places))
    }

    /** Four clusters, thirty seconds apart, with a picture that is marked with its time. */
    private val plain = listOf(0, 30, 60, 90).associateWith { cluster(it, simple(1, 99), simple(2, it), simple(2, 98, key = false)) }

    private fun small(cluster: ByteArray, track: ByteArray = filmTrack) =
        header + element(0x18538067, info + tracks(track) + cluster)

    private fun keyFrame(content: ByteArray, seconds: Int) =
        matroskaKeyFrame(folder.newFile().apply { writeBytes(content) }) { seconds * 1000L }

    private fun assertKeyFrame(expected: ByteArray?, content: ByteArray, seconds: Int, message: String = "") =
        assertEquals(message, expected?.toList(), keyFrame(content, seconds)?.toList())

    @Test
    fun cutsOutTheKeyFrameBefore() {
        for (indexFirst in listOf(false, true)) for ((seconds, chosen) in mapOf(0 to 0, 29 to 0, 30 to 30, 59 to 30, 500 to 90))
            assertKeyFrame(small(cluster(chosen, simple(2, chosen))), film(plain, indexFirst = indexFirst), seconds, "at $seconds")
        val late = film(plain) { places -> cue(60, places.getValue(60)) + cue(90, places.getValue(90)) }
        assertKeyFrame(small(cluster(60, simple(2, 60))), late, 10, "before the first one listed")
    }

    @Test
    fun saysHowLongTheVideoIs() {
        var length = 0L
        val file = folder.newFile().apply { writeBytes(film(plain)) }
        assertNotNull(matroskaKeyFrame(file) { length = it; 0 })
        assertEquals(120_000, length)
    }

    @Test
    fun findsKeyFramesInGroups() {
        val content = film(mapOf(0 to cluster(0, group(1, 99), group(2, 98, key = false), group(2, 5), simple(2, 6))))
        assertKeyFrame(small(cluster(0, group(2, 5))), content, 0)
    }

    @Test
    fun startsAtTheBlockTheIndexNames() {
        val blocks = cluster(0, simple(2, 1), simple(1, 99), simple(2, 2), group(2, 3))
        fun content(from: Int) = film(mapOf(0 to blocks)) { cue(0, it.getValue(0), more = arrayOf(number(0x5378, from))) }
        assertKeyFrame(small(cluster(0, simple(2, 1))), content(1), 0)
        assertKeyFrame(small(cluster(0, simple(2, 2))), content(2), 0)
        assertKeyFrame(small(cluster(0, group(2, 3))), content(4), 0)
    }

    @Test
    fun takesTheFirstOfSeveralFilms() {
        val clusters = mapOf(0 to cluster(0, simple(3, 1), simple(2, 2)), 30 to cluster(30, simple(3, 3), simple(2, 4)))
        val content = film(clusters, tracks(soundTrack, filmTrack, otherFilmTrack)) { places ->
            cue(0, places.getValue(0)) + cue(30, places.getValue(30), track = 3)
        }
        assertKeyFrame(small(cluster(0, simple(2, 2))), content, 60, "the cue at 30 is for the other one")
        val swapped = film(clusters, tracks(otherFilmTrack, soundTrack, filmTrack)) { cue(30, it.getValue(30), track = 3) }
        assertKeyFrame(small(cluster(30, simple(3, 3)), otherFilmTrack), swapped, 60)
    }

    @Test
    fun leavesWhatIsUnusualToAndroid() {
        val packed = track(1, "V_MPEG4/ISO/AVC", number(0xD7, 2), element(0x6D80, element(0x6240, number(0x5031, 0))))
        val noKeyFrame = mapOf(0 to cluster(0, simple(1, 1), simple(2, 2, key = false), group(2, 3, key = false)))
        val endless = (1L shl 56) - 1
        val open = element(0x1F43B675, number(0xE7, 0) + simple(1, 1), size = endless)
        val unusual = mapOf(
            "no index" to film(plain) { null },
            "an empty index" to film(plain) { ByteArray(0) },
            "an index for the sound" to film(plain) { cue(0, it.getValue(0), track = 1) },
            "an index that leads elsewhere" to film(plain) { cue(0, it.getValue(0) + 1) },
            "an index that leads out of the file" to film(plain) { cue(0, Int.MAX_VALUE) + cue(0, -1) },
            "no list of parts" to header + element(0x18538067, info + tracks(filmTrack) + plain.getValue(0)),
            "no film" to film(plain, tracks(soundTrack)),
            "a packed film" to film(plain, tracks(soundTrack, packed)),
            "no key frame" to film(noKeyFrame),
            "none before the next cluster" to film(mapOf(0 to open, 30 to cluster(30, simple(2, 1)))) { cue(0, it.getValue(0)) },
            "another kind of file" to bytes(0, 0, 0, 0x18) + "ftypmp42".toByteArray() + ByteArray(99),
        )
        for ((what, content) in unusual) assertKeyFrame(null, content, 0, what)
    }

    @Test
    fun survivesFilmsMadeToBreakIt() {
        val whole = film(plain)
        for (size in whole.indices) assertKeyFrame(null, whole.copyOf(size), 60, "cut off at $size")
        val huge = 1L shl 40
        val lying = listOf(
            film(mapOf(0 to element(0x1F43B675, number(0xE7, 0) + simple(2, 1), size = huge))),
            film(mapOf(0 to cluster(0, element(0xA3, block(2, 1, 0x80), size = huge)))),
            film(mapOf(0 to cluster(0, element(0xA0, element(0xA1, block(2, 1), size = huge))))),
            film(plain) { element(0xBB, ByteArray(0), size = huge) },
            film(plain, element(0x1654AE6B, element(0xAE, ByteArray(9), size = huge))),
            film(plain, tracks(track(1, "V_VP9", element(0xD7, ByteArray(9))))),
        )
        for ((index, content) in lying.withIndex()) assertKeyFrame(null, content, 0, "lie $index")
        // Too large to hold.
        val large = element(0xA3, block(2, 1, 0x80) + ByteArray(9 * 1024 * 1024))
        assertKeyFrame(null, film(mapOf(0 to cluster(0, large))), 0)
        val random = Random(2)
        repeat(5000) {
            val broken = whole.copyOf(if (random.nextBoolean()) whole.size else random.nextInt(1, whole.size + 1))
            repeat(random.nextInt(1, 6)) { broken[random.nextInt(broken.size)] = random.nextInt().toByte() }
            val result = keyFrame(broken, random.nextInt(-10, 200))
            assertTrue("not more than there was", result == null || result.size <= broken.size)
            folder.root.listFiles()?.forEach { it.delete() }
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
