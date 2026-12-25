package app.mpvnova.player.library

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * The tracks listed at the start of a Matroska file. Android leaves out the subtitles, and the sound it can't play
 * itself.
 */
internal fun matroskaTracks(file: File): List<Stream> =
    readMatroska(file) { segment, _ -> find(segment, TRACKS)[TRACKS]?.let(::tracksIn) }.orEmpty()

/**
 * One picture of a Matroska file as a small file of its own: the track's description and a single key frame. Android
 * looks at every block up to the twentieth key frame before it gives out any picture, which takes seconds. The file's
 * index says where the key frames are, and in a file with one block there is nothing to look through.
 *
 * [moment] is told how long the video is and answers with the time wanted, both in milliseconds. The key frame is the
 * one Android would take. Null for anything unusual, which is better left to Android: a file without an index, a
 * packed or encrypted track, damage.
 */
internal fun matroskaKeyFrame(file: File, moment: (Long) -> Long): ByteArray? = readMatroska(file) { segment, header ->
    val top = find(segment, SEEK_HEAD, INFO, TRACKS)
    val info = top[INFO] ?: return@readMatroska null
    val track = top[TRACKS]?.let(::pictureTrackIn) ?: return@readMatroska null
    val number = track[TRACK_NUMBER] ?: return@readMatroska null
    val index = top[SEEK_HEAD]?.let(::indexPlaceIn)?.let { at(segment.start + it, CUES, segment.end) }?.let(::read)
    val cue = index?.let { cueFor(it, number, info, moment) } ?: return@readMatroska null
    val cluster = at(segment.start + cue.cluster, CLUSTER, segment.end) ?: return@readMatroska null
    val frame = keyFrame(cluster, number, cue.block) ?: return@readMatroska null
    val body = element(INFO, info) + element(TRACKS, element(TRACK_ENTRY, track)) + element(CLUSTER, frame)
    (element(EBML, header) + element(SEGMENT, body)).joined()
}

/**
 * Runs [read] on a Matroska file, with the place of all that follows its header, and the header. Nothing in the file is
 * trusted: every length is checked, only so much is ever held in memory, and whatever doesn't add up gives null.
 */
private fun <T> readMatroska(file: File, read: Source.(Element, Bytes) -> T?): T? = try {
    RandomAccessFile(file, "r").use { input ->
        val source = Source(input)
        val header = source.at(0, EBML, input.length()) ?: return null
        val content = source.read(header) ?: return null
        source.at(header.end, SEGMENT, input.length())?.let { source.read(it, content) }
    }
} catch (_: IOException) {
    null
}

private class Element(val id: Long, val start: Long, val end: Long)

/** Walks the elements of the file, jumping over what isn't asked for. */
private class Source(private val input: RandomAccessFile) {
    private var room = MAX_HELD

    /** The element at [place], if it is an [id] that ends before [limit]. */
    fun at(place: Long, id: Long, limit: Long): Element? = elementAt(place, limit)?.takeIf { it.id == id }

    private fun elementAt(place: Long, limit: Long): Element? {
        if (place !in 0 until limit) return null
        input.seek(place)
        val head = ByteArray(minOf(HEAD, limit - place).toInt()).also(input::readFully)
        val element = Bytes(head, 0, head.size).element(limit - place) ?: return null
        return Element(element.id, place + element.start, place + element.end)
    }

    /** What is directly inside [parent], one after the other. */
    private fun elementsIn(parent: Element, most: Int): Sequence<Element> =
        generateSequence(elementAt(parent.start, parent.end)) { elementAt(it.end, parent.end) }.take(most)

    /** What is in [element], or null once that is too much to hold. */
    fun read(element: Element): Bytes? {
        val size = element.end - element.start
        if (size > room) return null
        room -= size
        input.seek(element.start)
        return Bytes(ByteArray(size.toInt()).also(input::readFully), 0, size.toInt())
    }

    /** The parts of [segment] called [ids], as far as they come before the first pictures and sound. */
    fun find(segment: Element, vararg ids: Long): Map<Long, Bytes> {
        val found = HashMap<Long, Bytes>()
        elementsIn(segment, MAX_ELEMENTS).takeWhile { it.id != CLUSTER && found.size < ids.size }.forEach { element ->
            if (element.id in ids && element.id !in found) read(element)?.let { found[element.id] = it }
        }
        return found
    }

    /** The time of [cluster] and its first key frame of [track], from the block with the number [from] on. */
    fun keyFrame(cluster: Element, track: Long, from: Long): List<Bytes>? {
        var time: Bytes? = null
        var blocks = 0
        // A cluster that doesn't say how long it is ends where the next one starts.
        val frame = elementsIn(cluster, MAX_BLOCKS).takeWhile { it.id != CLUSTER }.firstOrNull { element ->
            if (element.id == CLUSTER_TIME) time = read(element)
            val isBlock = element.id == SIMPLE_BLOCK || element.id == BLOCK_GROUP
            isBlock && ++blocks >= from && isKeyFrame(element, track)
        }
        val content = frame?.let(::read) ?: return null
        return time?.let { element(CLUSTER_TIME, it) + element(frame.id, content) }
    }

    /** A block in a group has no mark. It is a key frame when it doesn't name another one that it builds on. */
    private fun isKeyFrame(block: Element, track: Long): Boolean {
        if (block.id == SIMPLE_BLOCK) return startOf(block).isBlockOf(track, marked = true)
        val parts = elementsIn(block, MAX_ELEMENTS).toList()
        return parts.none { it.id == REFERENCE } &&
            parts.any { it.id == BLOCK && startOf(it).isBlockOf(track, marked = false) }
    }

    private fun startOf(block: Element): Bytes {
        val size = minOf(HEAD, block.end - block.start).toInt()
        input.seek(block.start)
        return Bytes(ByteArray(size).also(input::readFully), 0, size)
    }
}

/** A stretch of bytes holding elements. */
private class Bytes(private val data: ByteArray, private var at: Int, private val end: Int) {
    val size get() = end - at

    /** The next element's place. Its end may lie outside these bytes, but not past [limit]. */
    fun element(limit: Long = end.toLong()): Element? {
        val id = number(keepMarker = true) ?: return null
        val size = number(keepMarker = false) ?: return null
        val stop = if (size == UNKNOWN_SIZE) limit else at + size
        return if (stop in at..limit) Element(id, at.toLong(), stop) else null
    }

    fun forEach(visit: (Long, Bytes) -> Unit) {
        val rest = Bytes(data, at, end)
        while (rest.at < end) {
            val element = rest.element() ?: return
            visit(element.id, Bytes(data, element.start.toInt(), element.end.toInt()))
            rest.at = element.end.toInt()
        }
    }

    /** The number in the first element called [id]. */
    operator fun get(id: Long): Long? {
        var found: Long? = null
        forEach { name, value -> if (name == id && found == null) found = value.long() }
        return found
    }

    fun int(): Int = if (size > Int.SIZE_BYTES) 0 else long().toInt()

    fun long(): Long =
        if (size > Long.SIZE_BYTES) 0
        else (at until end).fold(0L) { sum, i -> (sum shl Byte.SIZE_BITS) or (data[i].toInt() and BYTE).toLong() }

    fun real(): Double = when (size) {
        Float.SIZE_BYTES -> Float.fromBits(int()).toDouble()
        Double.SIZE_BYTES -> Double.fromBits(long())
        else -> 0.0
    }

    fun text(): String = String(data, at, minOf(size, MAX_TEXT), Charsets.US_ASCII).trimEnd('\u0000')

    /** Whether a block starting like this belongs to [track] and, if that matters, is [marked] as a key frame. */
    fun isBlockOf(track: Long, marked: Boolean): Boolean {
        val ours = number(keepMarker = false) == track
        return ours && (!marked || size > BLOCK_TIME_SIZE && data[at + BLOCK_TIME_SIZE].toInt() and KEY_FRAME != 0)
    }

    fun writeTo(output: ByteBuffer) { output.put(data, at, size) }

    /** A number whose first byte says how many follow. */
    private fun number(keepMarker: Boolean): Long? {
        if (at >= end) return null
        val first = data[at].toInt() and BYTE
        val length = Integer.numberOfLeadingZeros(first) - LEADING_ZEROS_OF_A_BYTE + 1
        if (length > size || length > Long.SIZE_BYTES) return null
        var value = (if (keepMarker) first else first and (BYTE shr length)).toLong()
        for (i in 1 until length) value = (value shl Byte.SIZE_BITS) or (data[at + i].toInt() and BYTE).toLong()
        at += length
        val allOnes = (1L shl (Byte.SIZE_BITS - 1) * length) - 1
        return if (!keepMarker && value == allOnes) UNKNOWN_SIZE else value
    }
}

private fun tracksIn(bytes: Bytes): List<Stream> {
    val tracks = ArrayList<Stream>()
    bytes.forEach { id, entry -> if (id == TRACK_ENTRY && tracks.size < MAX_TRACKS) tracks += trackIn(entry) }
    return tracks
}

private fun trackIn(entry: Bytes): Stream {
    var kind = Stream.Kind.OTHER
    var codec = ""
    var language = "eng" // What the format says when the file doesn't.
    val numbers = HashMap<Long, Int>()
    entry.forEach { id, value ->
        when (id) {
            TRACK_TYPE -> kind = KINDS[value.int()] ?: Stream.Kind.OTHER
            CODEC -> codec = value.text()
            LANGUAGE, LANGUAGE_TAG -> language = value.text()
            VIDEO, AUDIO -> value.forEach { inner, number -> numbers[inner] = number.int() }
        }
    }
    return Stream(
        kind, codec, languageName(language),
        numbers[WIDTH] ?: 0, numbers[HEIGHT] ?: 0,
        if (kind == Stream.Kind.AUDIO) numbers[CHANNELS] ?: 1 else 0,
    )
}

/** The first track with pictures, which is the one Android shows. */
private fun pictureTrackIn(tracks: Bytes): Bytes? {
    var found: Bytes? = null
    tracks.forEach { id, entry ->
        if (id == TRACK_ENTRY && found == null && entry[TRACK_TYPE] == PICTURES) found = entry
    }
    return found?.takeIf { it[PACKING] == null }
}

/** Where the index starts, counted from the start of the segment. */
private fun indexPlaceIn(seekHead: Bytes): Long? {
    var found: Long? = null
    seekHead.forEach { id, entry -> if (id == SEEK && entry[SEEK_ID] == CUES) found = entry[SEEK_POSITION] }
    return found
}

/** Where to look for a key frame: from which block of which cluster on. */
private class Cue(val time: Long, val cluster: Long, val block: Long)

/**
 * The last key frame up to the [moment] wanted, or the first of all. Android's reader never takes the one after. Beside
 * Opus sound it looks 80 ms too early, which can cost it a whole key frame, and that isn't copied here.
 */
private fun cueFor(index: Bytes, track: Long, info: Bytes, moment: (Long) -> Long): Cue? {
    val scale = info[TIME_SCALE] ?: NANOS_PER_MILLI
    var length = 0.0
    info.forEach { id, value -> if (id == DURATION) length = value.real() }
    // Android rounds to microseconds on the way, and it has to come out the same.
    val micros = ((length * scale).toLong() + HALF_A_THOUSAND) / THOUSAND
    val wanted = moment((micros + HALF_A_THOUSAND) / THOUSAND) * NANOS_PER_MILLI
    var best: Cue? = null
    index.forEach { id, point ->
        val cue = if (id == CUE_POINT) cueIn(point, track) else null
        if (cue != null && (best == null || cue.time * scale <= wanted)) best = cue
    }
    return best
}

private fun cueIn(point: Bytes, track: Long): Cue? {
    var cue: Cue? = null
    point.forEach { id, place ->
        val cluster = if (id == CUE_PLACE && place[CUE_TRACK] == track) place[CUE_CLUSTER] else null
        if (cue == null && cluster != null) cue = Cue(point[CUE_TIME] ?: 0, cluster, place[CUE_BLOCK] ?: 1)
    }
    return cue
}

private fun element(id: Long, content: Bytes) = element(id, listOf(content))

/** An element around [content], with its length written in eight bytes. */
private fun element(id: Long, content: List<Bytes>): List<Bytes> {
    val head = ByteBuffer.allocate(Int.SIZE_BYTES + Long.SIZE_BYTES)
    for (byte in Int.SIZE_BYTES - 1 downTo 0) {
        val rest = id shr byte * Byte.SIZE_BITS
        if (rest != 0L) head.put(rest.toByte())
    }
    head.putLong(EIGHT_BYTES_FOLLOW or content.sumOf { it.size.toLong() })
    return listOf(Bytes(head.array(), 0, head.position())) + content
}

private fun List<Bytes>.joined(): ByteArray =
    ByteBuffer.allocate(sumOf { it.size }).also { output -> forEach { it.writeTo(output) } }.array()

private const val BYTE = 0xFF
private const val EBML = 0x1A45DFA3L
private const val SEGMENT = 0x18538067L
private const val SEEK_HEAD = 0x114D9B74L
private const val SEEK = 0x4DBBL
private const val SEEK_ID = 0x53ABL
private const val SEEK_POSITION = 0x53ACL
private const val INFO = 0x1549A966L
private const val TIME_SCALE = 0x2AD7B1L
private const val DURATION = 0x4489L
private const val CLUSTER = 0x1F43B675L
private const val CLUSTER_TIME = 0xE7L
private const val SIMPLE_BLOCK = 0xA3L
private const val BLOCK_GROUP = 0xA0L
private const val BLOCK = 0xA1L
private const val REFERENCE = 0xFBL
private const val CUES = 0x1C53BB6BL
private const val CUE_POINT = 0xBBL
private const val CUE_TIME = 0xB3L
private const val CUE_PLACE = 0xB7L
private const val CUE_TRACK = 0xF7L
private const val CUE_CLUSTER = 0xF1L
private const val CUE_BLOCK = 0x5378L
private const val TRACKS = 0x1654AE6BL
private const val TRACK_ENTRY = 0xAEL
private const val TRACK_NUMBER = 0xD7L
private const val TRACK_TYPE = 0x83L
private const val PICTURES = 1L
private const val PACKING = 0x6D80L
private const val CODEC = 0x86L
private const val LANGUAGE = 0x22B59CL
private const val LANGUAGE_TAG = 0x22B59DL
private const val VIDEO = 0xE0L
private const val AUDIO = 0xE1L
private const val WIDTH = 0xB0L
private const val HEIGHT = 0xBAL
private const val CHANNELS = 0x9FL
private val KINDS = mapOf(1 to Stream.Kind.VIDEO, 2 to Stream.Kind.AUDIO, 0x11 to Stream.Kind.SUBTITLES)

/** Enough for an element's name and length, and for the start of a block. */
private const val HEAD = 16L
private const val EIGHT_BYTES_FOLLOW = 1L shl 56
private const val BLOCK_TIME_SIZE = 2
private const val KEY_FRAME = 0x80
private const val NANOS_PER_MILLI = 1_000_000L
private const val THOUSAND = 1000L
private const val HALF_A_THOUSAND = 500L
private const val UNKNOWN_SIZE = -1L
private const val LEADING_ZEROS_OF_A_BYTE = 24
private const val MAX_ELEMENTS = 64
private const val MAX_TRACKS = 128
private const val MAX_BLOCKS = 20_000
private const val MAX_HELD = 8L * 1024 * 1024
private const val MAX_TEXT = 64
