package com.aureo.player.dsd

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class DsdDataTest {

    private fun info(container: DsdContainer, channels: Int, blockSize: Int) = DsdInfo(
        container = container,
        channelCount = channels,
        sampleRateDsd = 2_822_400,
        dataOffset = 0,
        dataSizeBytes = 0,
        blockSizePerChannel = blockSize,
        blockInterleaved = container == DsdContainer.DSF,
        durationUs = 0,
    )

    @Test
    fun `DSF de-blocks per channel and reverses bit order`() {
        // raw: [ch0 block (2 bytes)][ch1 block (2 bytes)], each byte LSB-first.
        val raw = byteArrayOf(0x01, 0x80.toByte(), 0xF0.toByte(), 0x0F)

        val channels = DsdData.channels(info(DsdContainer.DSF, channels = 2, blockSize = 2), raw, raw.size)

        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x01), channels[0]) // reversed
        assertArrayEquals(byteArrayOf(0x0F, 0xF0.toByte()), channels[1])
    }

    @Test
    fun `DFF de-interleaves per byte without reversing`() {
        // raw: interleaved a0,b0,a1,b1
        val raw = byteArrayOf(0x11, 0x22, 0x33, 0x44)

        val channels = DsdData.channels(info(DsdContainer.DFF, channels = 2, blockSize = 4), raw, raw.size)

        assertArrayEquals(byteArrayOf(0x11, 0x33), channels[0])
        assertArrayEquals(byteArrayOf(0x22, 0x44), channels[1])
    }
}
