package com.aureo.player.dsd

/**
 * Parses DSF (little-endian) and DFF/DSDIFF (big-endian) headers into a [DsdInfo].
 * Operates on a byte prefix of the file so it is trivially unit-testable.
 */
object DsdHeader {

    const val DSF_HEADER_SIZE = 92

    /** Bytes to read from the start of the file to reliably parse either container. */
    const val PREFIX_SIZE = 8192

    private const val DFF_BLOCK_PER_CHANNEL = 4096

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
        val dataChunkSize = leU64(b, 84)
        val dataSize = (dataChunkSize - 12).coerceAtLeast(0)
        if (channelCount <= 0 || sampleRate <= 0 || blockSize <= 0) return null

        val durationUs = if (sampleCount > 0) sampleCount * 1_000_000L / sampleRate else 0L
        return DsdInfo(
            container = DsdContainer.DSF,
            channelCount = channelCount,
            sampleRateDsd = sampleRate,
            dataOffset = DSF_HEADER_SIZE.toLong(),
            dataSizeBytes = dataSize,
            blockSizePerChannel = blockSize,
            blockInterleaved = true,
            durationUs = durationUs,
        )
    }

    // --- DFF / DSDIFF (big-endian, FORM chunks) ------------------------------

    private fun parseDff(b: ByteArray): DsdInfo? {
        if (b.size < 16 || !tag(b, 12, "DSD ")) return null // FORM type must be "DSD "

        var sampleRate = -1
        var channelCount = -1
        var dataOffset = -1L
        var dataSize = -1L

        var pos = 16
        while (pos + 12 <= b.size) {
            val id = string4(b, pos)
            val size = beU64(b, pos + 4)
            val dataPos = pos + 12
            when (id) {
                "PROP" -> {
                    val propEnd = minOf(dataPos + size, b.size.toLong()).toInt()
                    var p = dataPos + 4 // skip prop type ("SND ")
                    while (p + 12 <= propEnd) {
                        val sid = string4(b, p)
                        val ssize = beU64(b, p + 4)
                        val sdata = p + 12
                        when (sid) {
                            "FS  " -> if (sdata + 4 <= b.size) sampleRate = beU32(b, sdata).toInt()
                            "CHNL" -> if (sdata + 2 <= b.size) channelCount = beU16(b, sdata)
                        }
                        p = sdata + ssize.toInt() + (ssize.toInt() and 1)
                    }
                }
                "DSD " -> {
                    dataOffset = dataPos.toLong()
                    dataSize = size
                }
            }
            if (id == "DSD ") break
            pos = dataPos + size.toInt() + (size.toInt() and 1)
        }

        if (sampleRate <= 0 || channelCount <= 0 || dataOffset < 0 || dataSize < 0) return null
        val bytesPerChannel = dataSize / channelCount
        val durationUs = if (sampleRate > 0) bytesPerChannel * 8L * 1_000_000L / sampleRate else 0L
        return DsdInfo(
            container = DsdContainer.DFF,
            channelCount = channelCount,
            sampleRateDsd = sampleRate,
            dataOffset = dataOffset,
            dataSizeBytes = dataSize,
            blockSizePerChannel = DFF_BLOCK_PER_CHANNEL,
            blockInterleaved = false,
            durationUs = durationUs,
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
