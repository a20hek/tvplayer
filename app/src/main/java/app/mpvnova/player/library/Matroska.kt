package app.mpvnova.player.library

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * The tracks listed at the start of a Matroska file. Android leaves out the subtitles, and the sound it can't play
 * itself. Nothing in the file is trusted: every length is checked, and only the track list is ever held in memory.
 */
internal fun matroskaTracks(file: File): List<Stream> = try {
    RandomAccessFile(file, "r").use { input ->
        val source = Source(input)
        if (source.next(input.length())?.id != EBML) return emptyList()
        source.skip()
        val segment = source.next(input.length())?.takeIf { it.id == SEGMENT } ?: return emptyList()
        source.find(TRACKS, minOf(segment.end, input.length()))?.let(::tracksIn).orEmpty()
    }
} catch (_: IOException) {
    emptyList()
}

private class Element(val id: Long, val start: Long, val end: Long)

/** Walks the elements at the top of the file, jumping over what isn't asked for. */
private class Source(private val input: RandomAccessFile) {
    private var last: Element? = null

    fun next(limit: Long): Element? {
        val from = input.filePointer
        if (from >= limit) return null
        val head = ByteArray(minOf(HEAD, limit - from).toInt()).also(input::readFully)
        val element = Bytes(head, 0, head.size).element(limit - from) ?: return null
        input.seek(from + element.start)
        return Element(element.id, from + element.start, from + element.end).also { last = it }
    }

    fun skip() = last?.let { input.seek(it.end) }

    fun find(id: Long, limit: Long): Bytes? {
        repeat(MAX_ELEMENTS) {
            val element = next(limit) ?: return null
            if (element.id == id) {
                val size = element.end - element.start
                if (size > MAX_TRACKS_SIZE) return null
                return Bytes(ByteArray(size.toInt()).also(input::readFully), 0, size.toInt())
            }
            // The tracks come before the first pictures and sound.
            if (element.id == CLUSTER) return null
            skip()
        }
        return null
    }
}

/** A stretch of bytes holding elements. */
private class Bytes(private val data: ByteArray, private var at: Int, private val end: Int) {
    /** The next element's place. Its end may lie outside these bytes, but not past [limit]. */
    fun element(limit: Long = end.toLong()): Element? {
        val id = number(keepMarker = true) ?: return null
        val size = number(keepMarker = false) ?: return null
        val stop = if (size == UNKNOWN_SIZE) limit else at + size
        return if (stop in at..limit) Element(id, at.toLong(), stop) else null
    }

    fun forEach(visit: (Long, Bytes) -> Unit) {
        while (at < end) {
            val element = element() ?: return
            visit(element.id, Bytes(data, element.start.toInt(), element.end.toInt()))
            at = element.end.toInt()
        }
    }

    fun int(): Int =
        if (end - at > Int.SIZE_BYTES) 0
        else (at until end).fold(0) { sum, i -> (sum shl Byte.SIZE_BITS) or (data[i].toInt() and BYTE) }

    fun text(): String = String(data, at, minOf(end - at, MAX_TEXT), Charsets.US_ASCII).trimEnd('\u0000')

    /** A number whose first byte says how many follow. */
    private fun number(keepMarker: Boolean): Long? {
        if (at >= end) return null
        val first = data[at].toInt() and BYTE
        val length = Integer.numberOfLeadingZeros(first) - LEADING_ZEROS_OF_A_BYTE + 1
        if (length > ByteBuffer.wrap(data, at, end - at).remaining() || length > Long.SIZE_BYTES) return null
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

private const val BYTE = 0xFF
private const val EBML = 0x1A45DFA3L
private const val SEGMENT = 0x18538067L
private const val CLUSTER = 0x1F43B675L
private const val TRACKS = 0x1654AE6BL
private const val TRACK_ENTRY = 0xAEL
private const val TRACK_TYPE = 0x83L
private const val CODEC = 0x86L
private const val LANGUAGE = 0x22B59CL
private const val LANGUAGE_TAG = 0x22B59DL
private const val VIDEO = 0xE0L
private const val AUDIO = 0xE1L
private const val WIDTH = 0xB0L
private const val HEIGHT = 0xBAL
private const val CHANNELS = 0x9FL
private val KINDS = mapOf(1 to Stream.Kind.VIDEO, 2 to Stream.Kind.AUDIO, 0x11 to Stream.Kind.SUBTITLES)

private const val HEAD = 16L
private const val UNKNOWN_SIZE = -1L
private const val LEADING_ZEROS_OF_A_BYTE = 24
private const val MAX_ELEMENTS = 64
private const val MAX_TRACKS = 128
private const val MAX_TRACKS_SIZE = 8L * 1024 * 1024
private const val MAX_TEXT = 64
