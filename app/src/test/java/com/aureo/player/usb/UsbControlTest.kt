package com.aureo.player.usb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class UsbControlTest {

    private fun alt(endpoint: Int) = UsbAltSetting(
        interfaceId = 1, altSetting = 1, channels = 2, bitResolution = 24,
        subframeBytes = 3, sampleRates = emptyList(), endpointAddress = endpoint, maxPacketSize = 288,
    )

    @Test
    fun `little-endian encoder writes low byte first`() {
        assertArrayEquals(byteArrayOf(0x03, 0x02, 0x01), UsbControl.le(0x010203, 3))
        assertArrayEquals(byteArrayOf(0x00, 0x77, 0x01, 0x00), UsbControl.le(96_000, 4))
    }

    @Test
    fun `UAC1 sample-rate request targets the endpoint with a 3-byte rate`() {
        val caps = UsbAudioCapabilities(UacVersion.UAC1, listOf(alt(0x03)))
        val r = UsbControl.sampleRateRequest(caps, alt(0x03), 44_100)

        assertEquals(0x22, r.requestType) // class, endpoint, host->device
        assertEquals(0x01, r.request)     // SET_CUR
        assertEquals(0x0100, r.value)     // SAMPLING_FREQ_CONTROL
        assertEquals(0x03, r.index)       // endpoint address
        assertArrayEquals(byteArrayOf(0x44, 0xAC.toByte(), 0x00), r.data) // 44100 LE
    }

    @Test
    fun `UAC2 sample-rate request targets the clock source with a 4-byte rate`() {
        val caps = UsbAudioCapabilities(
            UacVersion.UAC2, listOf(alt(0x01)), controlInterface = 0x02, clockSourceId = 0x09,
        )
        val r = UsbControl.sampleRateRequest(caps, alt(0x01), 96_000)

        assertEquals(0x21, r.requestType)         // class, interface, host->device
        assertEquals(0x01, r.request)             // SET_CUR
        assertEquals(0x0100, r.value)             // CS_SAM_FREQ_CONTROL
        assertEquals((0x09 shl 8) or 0x02, r.index) // clock id | control interface
        assertArrayEquals(byteArrayOf(0x00, 0x77, 0x01, 0x00), r.data) // 96000 LE
    }
}
