package com.aureo.player.dsd

/** De-interleaves a raw DSD super-block into per-channel, MSB-first byte streams. */
object DsdData {

    /**
     * @param raw a super-block read from the file ([DsdInfo.superBlockBytes] bytes at most).
     * @param length the number of valid bytes in [raw] (may be smaller at end-of-stream).
     */
    fun channels(info: DsdInfo, raw: ByteArray, length: Int): Array<ByteArray> =
        if (info.blockInterleaved) deblockDsf(info, raw, length) else deinterleaveDff(info, raw, length)

    /** DSF: `[ch0 block][ch1 block]…`, each byte LSB-first → reverse to MSB-first. */
    private fun deblockDsf(info: DsdInfo, raw: ByteArray, length: Int): Array<ByteArray> {
        val blockSize = info.blockSizePerChannel
        return Array(info.channelCount) { channel ->
            val start = channel * blockSize
            val end = minOf(start + blockSize, length)
            if (start >= end) {
                ByteArray(0)
            } else {
                ByteArray(end - start) { i -> DopPacker.reverseByte(raw[start + i].toInt()).toByte() }
            }
        }
    }

    /** DFF: bytes interleaved per channel (`ch0 ch1 ch0 ch1 …`), already MSB-first. */
    private fun deinterleaveDff(info: DsdInfo, raw: ByteArray, length: Int): Array<ByteArray> {
        val channelCount = info.channelCount
        val perChannel = length / channelCount
        return Array(channelCount) { channel ->
            ByteArray(perChannel) { i -> raw[i * channelCount + channel] }
        }
    }
}
