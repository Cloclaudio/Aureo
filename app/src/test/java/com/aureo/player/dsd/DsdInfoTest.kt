package com.aureo.player.dsd

import org.junit.Assert.assertEquals
import org.junit.Test

class DsdInfoTest {

    private fun info(rate: Int, channels: Int, block: Int) = DsdInfo(
        container = DsdContainer.DSF,
        channelCount = channels,
        sampleRateDsd = rate,
        dataOffset = 92,
        dataSizeBytes = 0,
        blockSizePerChannel = block,
        blockInterleaved = true,
        durationUs = 0,
    )

    @Test
    fun `dopSampleRate is DSD rate divided by 16`() {
        assertEquals(176_400, info(2_822_400, 2, 4096).dopSampleRate)
        assertEquals(352_800, info(5_644_800, 2, 4096).dopSampleRate)
    }

    @Test
    fun `superBlockBytes is block size times channels`() {
        assertEquals(8192, info(2_822_400, 2, 4096).superBlockBytes)
        assertEquals(4096, info(2_822_400, 1, 4096).superBlockBytes)
    }

    @Test
    fun `dsdName reflects the 44_1 kHz family multiple`() {
        assertEquals("DSD64", info(2_822_400, 2, 4096).dsdName)
        assertEquals("DSD128", info(5_644_800, 2, 4096).dsdName)
        assertEquals("DSD256", info(11_289_600, 2, 4096).dsdName)
    }
}
