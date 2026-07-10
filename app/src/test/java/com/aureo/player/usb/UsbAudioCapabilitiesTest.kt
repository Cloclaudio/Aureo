package com.aureo.player.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbAudioCapabilitiesTest {

    private fun alt(bits: Int, rates: List<Int>, id: Int = 1) = UsbAltSetting(
        interfaceId = id,
        altSetting = 1,
        channels = 2,
        bitResolution = bits,
        subframeBytes = bits / 8,
        sampleRates = rates,
        endpointAddress = 0x01,
        maxPacketSize = 288,
    )

    @Test
    fun `max depth and rate are taken across alt settings`() {
        val caps = UsbAudioCapabilities(
            UacVersion.UAC1,
            listOf(alt(16, listOf(44_100, 48_000)), alt(24, listOf(96_000, 192_000))),
        )
        assertEquals(24, caps.maxBitDepth)
        assertEquals(192_000, caps.maxSampleRate)
    }

    @Test
    fun `DoP DSD64 needs 24-bit and at least 176_4 kHz`() {
        assertTrue(
            UsbAudioCapabilities(UacVersion.UAC1, listOf(alt(24, listOf(176_400)))).supportsDopDsd64,
        )
        assertFalse(
            UsbAudioCapabilities(UacVersion.UAC1, listOf(alt(24, listOf(96_000)))).supportsDopDsd64,
        )
        assertFalse(
            UsbAudioCapabilities(UacVersion.UAC1, listOf(alt(16, listOf(192_000)))).supportsDopDsd64,
        )
    }

    @Test
    fun `UAC2 alt setting with no listed rates is treated as DoP-capable at 24-bit`() {
        // UAC2 rates come from the clock source, so an empty list must not disqualify it.
        val caps = UsbAudioCapabilities(UacVersion.UAC2, listOf(alt(32, emptyList())))
        assertTrue(caps.supportsDopDsd64)
    }

    @Test
    fun `bestMatch prefers an exact rate then falls back to any sufficient depth`() {
        val caps = UsbAudioCapabilities(
            UacVersion.UAC1,
            listOf(alt(16, listOf(44_100), id = 1), alt(24, listOf(96_000, 192_000), id = 2)),
        )
        assertEquals(2, caps.bestMatch(96_000, 24)?.interfaceId)     // exact rate + depth
        assertEquals(24, caps.bestMatch(999_999, 24)?.bitResolution) // no rate match -> first with depth
        assertNull(caps.bestMatch(44_100, 32))                        // no alt has >= 32-bit
    }
}
