package app.mpvnova.player

private const val MKV_CODEC_PRIVATE_LOOKAHEAD = 2_048
private const val MKV_CODEC_PRIVATE_LOOKBEHIND = 256
private const val MKV_MIN_CODEC_PRIVATE_SIZE = 7
private const val MKV_MAX_CODEC_PRIVATE_SIZE = 4_096
private const val MP4_MIN_AVCC_BOX_SIZE = 15
private const val MP4_MAX_AVCC_BOX_SIZE = 4_096
private const val MP4_BOX_SIZE_FIELD_BYTES = 4
private const val MP4_BOX_HEADER_SIZE = 8
private const val AVC_CONFIG_VERSION_BYTE: Byte = 1
private const val EBML_CODEC_PRIVATE_ID_0: Byte = 0x63
private const val EBML_CODEC_PRIVATE_ID_1: Byte = 0xA2.toByte()
private const val EBML_CODEC_PRIVATE_ID_BYTES = 2
private const val EBML_VINT_LEADING_MASK = 0x80
private const val EBML_VINT_MAX_BYTES = 8
private const val BYTE_MASK = 0xFF
private const val MPEG_TS_SYNC_BYTE: Byte = 0x47
private const val MPEG_TS_PACKET_SIZE = 188
private const val M2TS_PACKET_SIZE = 192
private const val M2TS_SYNC_OFFSET = 4
private const val SHIFT_24 = 24
private const val SHIFT_16 = 16
private const val SHIFT_8 = 8
private const val BYTE_OFFSET_2 = 2
private const val BYTE_OFFSET_3 = 3
private val MKV_AVC_CODEC_ID = "V_MPEG4/ISO/AVC".toByteArray(Charsets.US_ASCII)
private val MP4_AVCC_FOURCC = "avcC".toByteArray(Charsets.US_ASCII)

internal fun probeContainerBytesForH264Characteristics(data: ByteArray): H264SpsCharacteristics {
    if (data.isEmpty()) return H264SpsCharacteristics()
    val csd = extractMkvAvcCodecPrivate(data)
        ?: extractMp4AvcConfig(data)
        ?: data.takeIf(::looksLikeMpegTs)
    return csd?.let(::h264CsdCharacteristics) ?: H264SpsCharacteristics()
}

private fun looksLikeMpegTs(data: ByteArray): Boolean {
    val isTs = data.size > MPEG_TS_PACKET_SIZE &&
        data[0] == MPEG_TS_SYNC_BYTE &&
        data[MPEG_TS_PACKET_SIZE] == MPEG_TS_SYNC_BYTE
    val isM2ts = data.size > M2TS_PACKET_SIZE + M2TS_SYNC_OFFSET &&
        data[M2TS_SYNC_OFFSET] == MPEG_TS_SYNC_BYTE &&
        data[M2TS_SYNC_OFFSET + M2TS_PACKET_SIZE] == MPEG_TS_SYNC_BYTE
    return isTs || isM2ts
}

internal fun extractMkvAvcCodecPrivate(data: ByteArray): ByteArray? {
    val codecOffset = data.indexOfBytes(MKV_AVC_CODEC_ID, 0)
    if (codecOffset < 0) return null
    val afterStart = codecOffset + MKV_AVC_CODEC_ID.size
    val afterEnd = (afterStart + MKV_CODEC_PRIVATE_LOOKAHEAD).coerceAtMost(data.size)
    findMkvAvcCodecPrivateInRange(data, afterStart, afterEnd)?.let { return it }

    val beforeStart = (codecOffset - MKV_CODEC_PRIVATE_LOOKBEHIND).coerceAtLeast(0)
    return findMkvAvcCodecPrivateInRange(data, beforeStart, codecOffset)
}

private fun findMkvAvcCodecPrivateInRange(data: ByteArray, start: Int, end: Int): ByteArray? {
    var cursor = start
    while (cursor + EBML_CODEC_PRIVATE_ID_BYTES < end) {
        if (data[cursor] == EBML_CODEC_PRIVATE_ID_0 && data[cursor + 1] == EBML_CODEC_PRIVATE_ID_1) {
            val payload = readEbmlAvcPayload(data, cursor + EBML_CODEC_PRIVATE_ID_BYTES)
            if (payload != null) return payload
        }
        cursor++
    }
    return null
}

@Suppress("ReturnCount")
private fun readEbmlAvcPayload(data: ByteArray, vintOffset: Int): ByteArray? {
    val (payloadSize, vintLength) = readEbmlVint(data, vintOffset) ?: return null
    val payloadStart = vintOffset + vintLength
    val sizeInRange = payloadSize in MKV_MIN_CODEC_PRIVATE_SIZE..MKV_MAX_CODEC_PRIVATE_SIZE
    if (!sizeInRange || payloadStart + payloadSize > data.size) {
        return null
    }
    if (data[payloadStart] != AVC_CONFIG_VERSION_BYTE) return null
    return data.copyOfRange(payloadStart, payloadStart + payloadSize)
}

@Suppress("ReturnCount")
private fun readEbmlVint(data: ByteArray, offset: Int): Pair<Int, Int>? {
    if (offset >= data.size) return null
    val first = data[offset].toInt() and BYTE_MASK
    if (first == 0) return null
    var mask = EBML_VINT_LEADING_MASK
    var length = 1
    while (length <= EBML_VINT_MAX_BYTES && (first and mask) == 0) {
        mask = mask ushr 1
        length++
    }
    if (length > EBML_VINT_MAX_BYTES || offset + length > data.size) return null
    var value = (first and (mask - 1)).toLong()
    for (index in 1 until length) {
        value = (value shl Byte.SIZE_BITS) or (data[offset + index].toInt() and BYTE_MASK).toLong()
    }
    if (value > Int.MAX_VALUE) return null
    return value.toInt() to length
}

@Suppress("ReturnCount")
internal fun extractMp4AvcConfig(data: ByteArray): ByteArray? {
    var searchFrom = MP4_BOX_SIZE_FIELD_BYTES
    while (searchFrom + MP4_AVCC_FOURCC.size < data.size) {
        val fourccOffset = data.indexOfBytes(MP4_AVCC_FOURCC, searchFrom)
        if (fourccOffset < MP4_BOX_SIZE_FIELD_BYTES) return null
        val boxStart = fourccOffset - MP4_BOX_SIZE_FIELD_BYTES
        val boxSize = data.readBigEndianInt(boxStart)
        val payloadStart = boxStart + MP4_BOX_HEADER_SIZE
        val payloadSize = boxSize - MP4_BOX_HEADER_SIZE
        if (boxSize in MP4_MIN_AVCC_BOX_SIZE..MP4_MAX_AVCC_BOX_SIZE &&
            payloadStart + payloadSize <= data.size &&
            data[payloadStart] == AVC_CONFIG_VERSION_BYTE
        ) {
            return data.copyOfRange(payloadStart, payloadStart + payloadSize)
        }
        searchFrom = fourccOffset + MP4_AVCC_FOURCC.size
    }
    return null
}

private fun ByteArray.indexOfBytes(pattern: ByteArray, fromIndex: Int): Int {
    val limit = size - pattern.size
    var index = fromIndex.coerceAtLeast(0)
    while (index <= limit) {
        if (matchesPatternAt(index, pattern)) return index
        index++
    }
    return -1
}

private fun ByteArray.matchesPatternAt(offset: Int, pattern: ByteArray): Boolean {
    for (index in pattern.indices) {
        if (this[offset + index] != pattern[index]) return false
    }
    return true
}

private fun ByteArray.readBigEndianInt(offset: Int): Int =
    ((this[offset].toInt() and BYTE_MASK) shl SHIFT_24) or
        ((this[offset + 1].toInt() and BYTE_MASK) shl SHIFT_16) or
        ((this[offset + BYTE_OFFSET_2].toInt() and BYTE_MASK) shl SHIFT_8) or
        (this[offset + BYTE_OFFSET_3].toInt() and BYTE_MASK)
