package app.mpvnova.player

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val HASH_CHUNK_BYTES = 65536

/**
 * Read-only OSHash: size plus first/last 64 KiB little-endian words, modulo 2^64.
 * Null for a file that is too small or can't be read. The search can do without it.
 */
fun openSubtitlesMovieHash(file: File): String? = try {
    RandomAccessFile(file, "r").use { input ->
        val size = input.length()
        if (size < 2L * HASH_CHUNK_BYTES) return null
        var hash = size
        val words = ByteBuffer.allocate(HASH_CHUNK_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (offset in longArrayOf(0L, size - HASH_CHUNK_BYTES)) {
            input.seek(offset)
            input.readFully(words.array())
            words.rewind()
            while (words.hasRemaining()) hash += words.long
        }
        // A file that is still growing has no hash yet.
        hash.toHexString().takeIf { input.length() == size }
    }
} catch (_: IOException) {
    null
}
