package com.aureo.player.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DsdHeaderTest {

    @Test
    fun `sniff recognises DSF and DFF and rejects others`() {
        assertTrue(DsdHeader.sniff("DSD ".toByteArray()))
        assertTrue(DsdHeader.sniff("FRM8".toByteArray()))
        assertFalse(DsdHeader.sniff("RIFF".toByteArray()))
    }

    @Test
    fun `parses a DSF header`() {
        val header = ByteArray(DsdHeader.DSF_HEADER_SIZE)
        putAscii(header, 0, "DSD ")
        putAscii(header, 28, "fmt ")
        putLeU32(header, 52, 2)             // channel count
        putLeU32(header, 56, 2_822_400)     // DSD sample rate (DSD64)
        putLeU32(header, 60, 1)             // bits per sample
        putLeU64(header, 64, 28_224_000)    // 10 s of 1-bit samples per channel
        putLeU32(header, 72, 4096)          // block size per channel
        putAscii(header, 80, "data")
        putLeU64(header, 84, 1_000L + 12)   // data chunk size (data + 12-byte header)

        val info = DsdHeader.parse(header)

        assertNotNull(info)
        requireNotNull(info)
        assertEquals(DsdContainer.DSF, info.container)
        assertEquals(2, info.channelCount)
        assertEquals(2_822_400, info.sampleRateDsd)
        assertEquals(176_400, info.dopSampleRate)
        assertEquals(92L, info.dataOffset)
        assertEquals(1_000L, info.dataSizeBytes)
        assertEquals(4096, info.blockSizePerChannel)
        assertTrue(info.blockInterleaved)
        assertEquals("DSD64", info.dsdName)
        assertEquals(10_000_000L, info.durationUs)
    }

    @Test
    fun `parses a DFF header`() {
        val h = ByteArray(82)
        putAscii(h, 0, "FRM8")
        putBeU64(h, 4, 70)
        putAscii(h, 12, "DSD ")   // FORM type
        // PROP chunk
        putAscii(h, 16, "PROP")
        putBeU64(h, 20, 34)
        putAscii(h, 28, "SND ")
        putAscii(h, 32, "FS  ")
        putBeU64(h, 36, 4)
        putBeU32(h, 44, 2_822_400)
        putAscii(h, 48, "CHNL")
        putBeU64(h, 52, 2)
        putBeU16(h, 60, 2)
        // DSD sound-data chunk
        putAscii(h, 62, "DSD ")
        putBeU64(h, 66, 8)

        val info = DsdHeader.parse(h)

        assertNotNull(info)
        requireNotNull(info)
        assertEquals(DsdContainer.DFF, info.container)
        assertEquals(2, info.channelCount)
        assertEquals(2_822_400, info.sampleRateDsd)
        assertEquals(74L, info.dataOffset)
        assertEquals(8L, info.dataSizeBytes)
        assertFalse(info.blockInterleaved)
    }

    @Test
    fun `returns null for non-DSD data`() {
        assertNull(DsdHeader.parse("RIFFxxxxWAVE".toByteArray()))
    }

    // --- hardening against malicious / corrupt headers -----------------------

    private fun dsfHeader(
        channels: Int = 2,
        rate: Int = 2_822_400,
        blockSize: Int = 4096,
        sampleCount: Long = 28_224_000,
        dataChunkSize: Long = 1_000L + 12,
    ): ByteArray {
        val header = ByteArray(DsdHeader.DSF_HEADER_SIZE)
        putAscii(header, 0, "DSD ")
        putAscii(header, 28, "fmt ")
        putLeU32(header, 52, channels)
        putLeU32(header, 56, rate)
        putLeU32(header, 60, 1)
        putLeU64(header, 64, sampleCount)
        putLeU32(header, 72, blockSize)
        putAscii(header, 80, "data")
        putLeU64(header, 84, dataChunkSize)
        return header
    }

    @Test
    fun `rejects DSF with absurd channel counts`() {
        assertNull(DsdHeader.parse(dsfHeader(channels = 0)))
        assertNull(DsdHeader.parse(dsfHeader(channels = 64)))
    }

    @Test
    fun `rejects DSF with a huge block size (allocation bomb)`() {
        assertNull(DsdHeader.parse(dsfHeader(blockSize = 0x7FFFFFFF)))
    }

    @Test
    fun `rejects DSF with an implausible sample rate`() {
        assertNull(DsdHeader.parse(dsfHeader(rate = 100)))
        assertNull(DsdHeader.parse(dsfHeader(rate = 500_000_000)))
    }

    @Test
    fun `rejects DSF with an absurd data size or sample count (overflow guards)`() {
        assertNull(DsdHeader.parse(dsfHeader(dataChunkSize = Long.MAX_VALUE)))
        assertNull(DsdHeader.parse(dsfHeader(sampleCount = Long.MAX_VALUE)))
    }

    @Test
    fun `rejects DFF with a forged negative chunk size without hanging`() {
        val h = ByteArray(64)
        putAscii(h, 0, "FRM8")
        putBeU64(h, 4, 52)
        putAscii(h, 12, "DSD ") // FORM type
        putAscii(h, 16, "PROP")
        for (i in 20 until 28) h[i] = 0xFF.toByte() // chunk size = -1 as signed 64-bit

        assertNull(DsdHeader.parse(h))
    }

    @Test
    fun `rejects DFF whose chunks never yield audio data`() {
        val h = ByteArray(40)
        putAscii(h, 0, "FRM8")
        putBeU64(h, 4, 28)
        putAscii(h, 12, "DSD ")
        putAscii(h, 16, "JUNK") // unknown chunk that spans past the prefix
        putBeU64(h, 20, 1L shl 30)

        assertNull(DsdHeader.parse(h))
    }

    private fun putAscii(b: ByteArray, o: Int, s: String) {
        for (i in s.indices) b[o + i] = s[i].code.toByte()
    }

    private fun putLeU32(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 4) b[o + i] = ((v shr (8 * i)) and 0xFF).toByte()
    }

    private fun putLeU32(b: ByteArray, o: Int, v: Int) = putLeU32(b, o, v.toLong())

    private fun putLeU64(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 8) b[o + i] = ((v shr (8 * i)) and 0xFF).toByte()
    }

    private fun putBeU16(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v shr 8) and 0xFF).toByte()
        b[o + 1] = (v and 0xFF).toByte()
    }

    private fun putBeU32(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 4) b[o + i] = ((v shr (8 * (3 - i))) and 0xFF).toByte()
    }

    private fun putBeU64(b: ByteArray, o: Int, v: Long) {
        for (i in 0 until 8) b[o + i] = ((v shr (8 * (7 - i))) and 0xFF).toByte()
    }
}
