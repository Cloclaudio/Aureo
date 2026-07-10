package com.aureo.player.dsd

/**
 * Parses DSF (little-endian) and DFF/DSDIFF (big-endian) headers into a [DsdInfo].
 * Operates on a byte prefix of the file so it is trivially unit-testable.
 *
 * Audio files are untrusted input: every size, offset and count read from the header is
 * validated against sanity bounds, and chunk walking uses 64-bit arithmetic with guaranteed
 * forward progress. A malformed or malicious header makes [parse] return null instead of
 * triggering huge allocations, integer overflows or infinite loops.
 */
object DsdHeader {

    const val DSF_HEADER_SIZE = 92

    /** Bytes to read from the start of the file to reliably parse either container. */
    const val PREFIX_SIZE = 8192

    private const val DFF_BLOCK_PER_CHANNEL = 4096

    // Sanity bounds for untrusted header values.
    private const val MAX_CHANNELS = 8
    private const val MAX_BLOCK_SIZE = 1 shl 20 // 1 MiB per channel
    private const val MIN_DSD_RATE = 1_000_000 // well below DSD64 (2.8224 MHz)
    private const val MAX_DSD_RATE = 50_000_000 // well above DSD512
    private const val MAX_DATA_SIZE = 1L shl 38 // 256 GiB; also keeps duration math overflow-free
    private const val MAX_SAMPLE_COUNT = 1L shl 42

    fun sniff(prefix: ByteArray): Boolean = tag(prefix, 0, "DSD ") || tag(prefix, 0, "FRM8")

    fun parse(bytes: ByteArray): DsdInfo? = when {
        tag(bytes, 0, "DSD ") -> parseDsf(bytes)
        tag(bytes, 0, "FRM8") -> parseDff(bytes)
        else -> null
    }

    // --- DSF (little-endian) -------------------------------------------------

    private fun parseDsf(b: ByteArray): DsdInfo? {
        if (b.size < DSF_HEADER_SIZE) return null
        if (!tag(b, 28, "fmt ")) return null
        if (!tag(b, 80, "data")) return null

        val channelCount = leU32(b, 52).toInt()
        val sampleRate = leU32(b, 56).toInt()
        val sampleCount = leU64(b, 64) // 1-bit samples per channel
        val blockSize = leU32(b, 72).toInt()
        val dataSize = leU64(b, 84) - 12
        if (channelCount !in 1..MAX_CHANNELS) return null
        if (sampleRate !in MIN_DSD_RATE..MAX_DSD_RATE) return null
        if (blockSize !in 1..MAX_BLOCK_SIZE) return null
        if (sampleCount !in 0..MAX_SAMPLE_COUNT) return null
        if (dataSize !in 0..MAX_DATA_SIZE) return null

        return DsdInfo(
            container = DsdContainer.DSF,
            channelCount = channelCount,
            sampleRateDsd = sampleRate,
            dataOffset = DSF_HEADER_SIZE.toLong(),
            dataSizeBytes = dataSize,
            blockSizePerChannel = blockSize,
            blockInterleaved = true,
            durationUs = sampleCount * 1_000_000L / sampleRate,
        )
    }

    // --- DFF / DSDIFF (big-endian, FORM chunks) ------------------------------

    private fun parseDff(b: ByteArray): DsdInfo? {
        if (b.size < 16 || !tag(b, 12, "DSD ")) return null // FORM type must be "DSD "

        var sampleRate = -1
        var channelCount = -1
        var dataOffset = -1L
        var dataSize = -1L

        // 64-bit positions: chunk sizes from the file are never truncated to Int, a negative or
        // absurd size rejects the file, and each iteration advances by at least 12 bytes.
        var pos = 16L
        while (pos + 12 <= b.size) {
            val id = string4(b, pos.toInt())
            val size = beU64(b, pos.toInt() + 4)
            if (size < 0 || size > MAX_DATA_SIZE) return null
            val dataPos = pos + 12
            when (id) {
                "PROP" -> {
                    val propEnd = minOf(dataPos + size, b.size.toLong())
                    var p = dataPos + 4 // skip prop type ("SND ")
                    while (p + 12 <= propEnd) {
                        val sid = string4(b, p.toInt())
                        val ssize = beU64(b, p.toInt() + 4)
                        if (ssize < 0 || ssize > MAX_DATA_SIZE) return null
                        val sdata = p + 12
                        when (sid) {
                            "FS  " -> if (sdata + 4 <= b.size) sampleRate = beU32(b, sdata.toInt()).toInt()
                            "CHNL" -> if (sdata + 2 <= b.size) channelCount = beU16(b, sdata.toInt())
                        }
                        p = sdata + ssize + (ssize and 1L)
                    }
                }
                "DSD " -> {
                    dataOffset = dataPos
                    dataSize = size
                }
            }
            if (id == "DSD ") break
            pos = dataPos + size + (size and 1L)
        }

        if (sampleRate !in MIN_DSD_RATE..MAX_DSD_RATE) return null
        if (channelCount !in 1..MAX_CHANNELS) return null
        // dataOffset comes from within the prefix, so the extractor's Int seek is safe.
        if (dataOffset !in 0..PREFIX_SIZE.toLong()) return null
        if (dataSize !in 0..MAX_DATA_SIZE) return null

        val bytesPerChannel = dataSize / channelCount
        return DsdInfo(
            container = DsdContainer.DFF,
            channelCount = channelCount,
            sampleRateDsd = sampleRate,
            dataOffset = dataOffset,
            dataSizeBytes = dataSize,
            blockSizePerChannel = DFF_BLOCK_PER_CHANNEL,
            blockInterleaved = false,
            durationUs = bytesPerChannel * 8L * 1_000_000L / sampleRate,
        )
    }

    // --- byte helpers --------------------------------------------------------

    private fun tag(b: ByteArray, offset: Int, text: String): Boolean {
        if (offset + text.length > b.size) return false
        return text.indices.all { b[offset + it].toInt() and 0xFF == text[it].code }
    }

    private fun string4(b: ByteArray, offset: Int): String =
        buildString { for (i in 0 until 4) append((b[offset + i].toInt() and 0xFF).toChar()) }

    private fun leU32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or
            ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or
            ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun leU64(b: ByteArray, o: Int): Long {
        var result = 0L
        for (i in 0 until 8) result = result or ((b[o + i].toLong() and 0xFF) shl (8 * i))
        return result
    }

    private fun beU16(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun beU32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or
            ((b[o + 1].toLong() and 0xFF) shl 16) or
            ((b[o + 2].toLong() and 0xFF) shl 8) or
            (b[o + 3].toLong() and 0xFF)

    private fun beU64(b: ByteArray, o: Int): Long {
        var result = 0L
        for (i in 0 until 8) result = (result shl 8) or (b[o + i].toLong() and 0xFF)
        return result
    }
}
