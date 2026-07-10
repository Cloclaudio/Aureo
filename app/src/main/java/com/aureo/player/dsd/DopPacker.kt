package com.aureo.player.dsd

/**
 * Packs DSD (1-bit) data into DoP (DSD-over-PCM) 24-bit little-endian PCM frames.
 *
 * Each 24-bit sample carries an 8-bit marker (alternating 0x05 / 0xFA) in the most significant
 * byte followed by two DSD bytes (16 DSD bits, earliest byte = most significant). A DoP-capable
 * DAC recognises the marker and extracts the original DSD stream. Input DSD bytes must be
 * MSB-first (bit order is normalised by [DsdData] before packing).
 */
object DopPacker {

    const val MARKER_A = 0x05
    const val MARKER_B = 0xFA

    private val REVERSE = IntArray(256) { value ->
        var b = value
        var r = 0
        repeat(8) {
            r = (r shl 1) or (b and 1)
            b = b shr 1
        }
        r
    }

    /** Reverses the bit order of a byte (DSF is LSB-first; DoP needs MSB-first). */
    fun reverseByte(value: Int): Int = REVERSE[value and 0xFF]

    data class Packed(val pcm: ByteArray, val frames: Int, val nextMarkerA: Boolean) {
        override fun equals(other: Any?): Boolean =
            other is Packed && frames == other.frames &&
                nextMarkerA == other.nextMarkerA && pcm.contentEquals(other.pcm)

        override fun hashCode(): Int = 31 * (31 * pcm.contentHashCode() + frames) + nextMarkerA.hashCode()
    }

    /**
     * @param channels per-channel MSB-first DSD bytes (packed two bytes per DoP sample).
     * @param startMarkerA marker parity for the first frame (kept continuous across calls).
     */
    fun pack(channels: Array<ByteArray>, startMarkerA: Boolean): Packed {
        val channelCount = channels.size
        if (channelCount == 0) return Packed(ByteArray(0), 0, startMarkerA)

        val frames = (channels.minOf { it.size }) / 2
        val pcm = ByteArray(frames * channelCount * 3)
        var out = 0
        for (frame in 0 until frames) {
            val markerA = startMarkerA xor (frame % 2 == 1)
            val marker = if (markerA) MARKER_A else MARKER_B
            for (channel in channels) {
                val msb = channel[2 * frame].toInt() and 0xFF     // earlier byte
                val lsb = channel[2 * frame + 1].toInt() and 0xFF // later byte
                pcm[out++] = lsb.toByte()
                pcm[out++] = msb.toByte()
                pcm[out++] = marker.toByte()
            }
        }
        val nextMarkerA = startMarkerA xor (frames % 2 == 1)
        return Packed(pcm, frames, nextMarkerA)
    }
}
