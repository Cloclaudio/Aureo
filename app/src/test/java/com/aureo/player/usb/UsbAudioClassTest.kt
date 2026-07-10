package com.aureo.player.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbAudioClassTest {

    /** A minimal UAC1 device: AudioControl + AudioStreaming (alt0 zero-bandwidth, alt1 with EP). */
    private fun uac1Descriptors(): ByteArray {
        val bytes = mutableListOf<Int>()
        fun add(vararg v: Int) = v.forEach { bytes += it and 0xFF }

        // AudioControl interface (class 1, subclass 1, protocol 0 = UAC1)
        add(0x09, 0x04, 0, 0, 0, 0x01, 0x01, 0x00, 0)
        // AudioStreaming interface, alt 0 (no endpoint)
        add(0x09, 0x04, 1, 0, 0, 0x01, 0x02, 0x00, 0)
        // AudioStreaming interface, alt 1 (1 endpoint)
        add(0x09, 0x04, 1, 1, 1, 0x01, 0x02, 0x00, 0)
        // CS_INTERFACE AS_GENERAL (subtype 1): terminalLink, delay, wFormatTag=PCM
        add(0x07, 0x24, 0x01, 0x01, 0x01, 0x01, 0x00)
        // CS_INTERFACE FORMAT_TYPE_I (subtype 2): 2ch, 3-byte subframe, 24-bit, 2 rates
        add(0x0E, 0x24, 0x02, 0x01, 0x02, 0x03, 24, 0x02)
        add(0x44, 0xAC, 0x00) // 44100
        add(0x00, 0x77, 0x01) // 96000
        // Isochronous OUT endpoint (audio class endpoint, 9 bytes): addr 0x01, wMaxPacketSize 288
        add(0x09, 0x05, 0x01, 0x09, 0x20, 0x01, 0x01, 0x00, 0x00)

        return ByteArray(bytes.size) { bytes[it].toByte() }
    }

    @Test
    fun `parses a UAC1 audio streaming alt setting with rates and endpoint`() {
        val caps = UsbAudioClass.parse(uac1Descriptors())

        assertEquals(UacVersion.UAC1, caps.version)
        assertEquals(1, caps.altSettings.size)

        val alt = caps.altSettings.single()
        assertEquals(1, alt.interfaceId)
        assertEquals(1, alt.altSetting)
        assertEquals(2, alt.channels)
        assertEquals(24, alt.bitResolution)
        assertEquals(3, alt.subframeBytes)
        assertEquals(listOf(44_100, 96_000), alt.sampleRates)
        assertEquals(0x01, alt.endpointAddress)
        assertEquals(288, alt.maxPacketSize)

        assertEquals(24, caps.maxBitDepth)
        assertEquals(96_000, caps.maxSampleRate)
        assertFalse(caps.supportsDopDsd64) // max 96 kHz < 176.4 kHz
    }

    @Test
    fun `bestMatch prefers an alt setting that supports the requested rate`() {
        val caps = UsbAudioClass.parse(uac1Descriptors())
        val match = requireNotNull(caps.bestMatch(rate = 96_000, bits = 24))
        assertTrue(match.sampleRates.contains(96_000))
    }

    @Test
    fun `empty descriptors yield no capabilities`() {
        val caps = UsbAudioClass.parse(ByteArray(0))
        assertEquals(UacVersion.UNKNOWN, caps.version)
        assertTrue(caps.altSettings.isEmpty())
    }
}
