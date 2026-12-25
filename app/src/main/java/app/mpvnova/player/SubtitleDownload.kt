package app.mpvnova.player

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

private const val MAX_SUBTITLE_BYTES = 8 * 1024 * 1024
private const val MAX_ZIP_ENTRIES = 256
private const val COPY_BUFFER_BYTES = 8192
private const val SCORE_PREFERRED_FORMAT = 1
private const val SCORE_PARTIAL_EPISODE = 10
private const val SCORE_EXACT_EPISODE = 100

private val ZIP_START = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)
private val UTF_16LE_START = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
private val UTF_16BE_START = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

// A file has to begin as its kind does. The player looks at the beginning too, so a playlist
// can't get to it by hiding a few subtitle lines further down.
private val SUBTITLE_STARTS = mapOf(
    "srt" to Regex("""(?:\d{1,9}[ \t]{0,9}\r?\n)?\d{1,3}:\d{2}:\d{2}[,.]\d{1,3}[ \t]{0,9}-->"""),
    "vtt" to Regex("""WEBVTT\s"""),
    "ass" to Regex("""\[Script Info]""", RegexOption.IGNORE_CASE),
    "sub" to Regex("""\{\d{1,9}\}\{\d{1,9}\}"""),
)
private val ASS_ATTACHMENTS =
    Regex("""^[ \t]*\[(?:Fonts|Graphics)]""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
private val ANY_EPISODE = Regex("""(?<![a-z0-9])(?:s\d{1,2}e\d{1,3}|\d{1,2}x\d{1,3})(?!\d)""")

/**
 * Downloads a subtitle into [file], unpacks it if it is a zip, and returns the extension it should have.
 * The server isn't trusted: anything but a plain text subtitle is refused.
 */
internal fun HttpsClient.downloadSubtitle(
    call: HttpsCall, service: OnlineService, address: String, file: File,
    headers: Map<String, String> = emptyMap(), query: OpenSubtitlesQuery? = null,
): String {
    val request = HttpsRequest(service, address, MAX_SUBTITLE_BYTES, headers = headers, accept = "*/*")
    val status = file.outputStream().use { fetch(call, request, it) }
    if (!isHttpSuccess(status)) throw openSubtitlesHttpFailure(status)
    if (startsWith(file, ZIP_START)) file.writeBytes(readZippedSubtitle(file, query))
    val extension = subtitleExtension(file.readBytes()) ?: fail(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE)
    call.complete()
    return extension
}

/** The kind of subtitle [bytes] hold, or null when they are something else. */
internal fun subtitleExtension(bytes: ByteArray): String? {
    val text = decodeSubtitle(bytes).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    val extension = SUBTITLE_STARTS.entries.firstOrNull { it.value.matchesAt(text, 0) }?.key
    val plainText = text.none { it < ' ' && it !in "\t\r\n" }
    // Fonts packed into a subtitle would be parsed by native code.
    return extension?.takeIf { plainText && !(it == "ass" && ASS_ATTACHMENTS.containsMatchIn(text)) }
}

private fun decodeSubtitle(bytes: ByteArray): String = when {
    bytes.startsWith(UTF_16LE_START) -> String(bytes, Charsets.UTF_16LE)
    bytes.startsWith(UTF_16BE_START) -> String(bytes, Charsets.UTF_16BE)
    else -> decodeStrictly(bytes, Charsets.UTF_8) ?: String(bytes, Charsets.ISO_8859_1)
}

internal fun decodeStrictly(bytes: ByteArray, charset: Charset): String? = try {
    charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    null
}

/** The subtitle in the zip that fits [query] best. Names in the zip only help to choose; none is used as a path. */
internal fun readZippedSubtitle(file: File, query: OpenSubtitlesQuery?): ByteArray = try {
    ZipFile(file).use { zip ->
        if (zip.size() > MAX_ZIP_ENTRIES) fail(OpenSubtitlesFailureReason.SIZE_LIMIT)
        val best = zip.entries().asSequence().filter(::isSubtitle).maxByOrNull { scoreFor(it, query) }
            ?: fail(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE)
        zip.getInputStream(best).use(::readUpToLimit)
    }
} catch (error: IOException) {
    throw error as? OpenSubtitlesException
        ?: OpenSubtitlesException(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE)
} catch (_: IllegalArgumentException) {
    // A name the zip reader can't decode.
    fail(OpenSubtitlesFailureReason.UNSUPPORTED_SUBTITLE)
}

private fun isSubtitle(entry: ZipEntry): Boolean = !entry.isDirectory && "__MACOSX/" !in entry.name &&
    entry.name.substringAfterLast('.').lowercase(Locale.ROOT) in LocalMedia.SUBTITLE_EXTENSIONS

private fun scoreFor(entry: ZipEntry, query: OpenSubtitlesQuery?): Int {
    val name = entry.name.substringAfterLast('/').lowercase(Locale.ROOT)
    val format = if (name.endsWith(".srt") || name.endsWith(".ass")) SCORE_PREFERRED_FORMAT else 0
    val season = query?.season
    val episode = query?.episode
    if (season == null || episode == null) return format
    val exact = Regex("""(?<![a-z0-9])(?:s0*${season}e0*$episode|0*${season}x0*$episode)(?!\d)""")
    val partial = Regex("""(?<![a-z0-9])(?:e0*$episode|ep\.?\s*0*$episode)(?!\d)""")
    return format + when {
        exact.containsMatchIn(name) -> SCORE_EXACT_EPISODE
        !ANY_EPISODE.containsMatchIn(name) && partial.containsMatchIn(name) -> SCORE_PARTIAL_EPISODE
        else -> 0
    }
}

/** Counts the real bytes: the size a zip states for an entry can be a lie. */
private fun readUpToLimit(input: InputStream): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > MAX_SUBTITLE_BYTES) fail(OpenSubtitlesFailureReason.SIZE_LIMIT)
        output.write(buffer, 0, count)
    }
}

private fun startsWith(file: File, start: ByteArray): Boolean = file.inputStream().use { input ->
    val head = ByteArray(start.size)
    input.read(head) == start.size && head.contentEquals(start)
}

private fun ByteArray.startsWith(start: ByteArray): Boolean =
    size >= start.size && start.indices.all { this[it] == start[it] }
