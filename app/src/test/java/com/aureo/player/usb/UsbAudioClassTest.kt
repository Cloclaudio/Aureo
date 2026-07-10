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

    /** UAC2: AudioControl with a clock source, streaming alt with UAC2 format descriptors. */
    private fun uac2Descriptors(): ByteArray {
        val bytes = mutableListOf<Int>()
        fun add(vararg v: Int) = v.forEach { bytes += it and 0xFF }

        // AudioControl interface (protocol 0x20 = UAC2)
        add(0x09, 0x04, 0, 0, 0, 0x01, 0x01, 0x20, 0)
        // CLOCK_SOURCE (subtype 0x0A), bClockID = 0x09
        add(0x08, 0x24, 0x0A, 0x09, 0x01, 0x07, 0x00, 0x00)
        // AudioStreaming interface, alt 1
        add(0x09, 0x04, 1, 1, 1, 0x01, 0x02, 0x20, 0)
        // AS_GENERAL (UAC2): bNrChannels = 2 at offset 10
        add(0x10, 0x24, 0x01, 0x01, 0x00, 0x01, 0x01, 0x00, 0x00, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00)
        // FORMAT_TYPE_I (UAC2): bSubslotSize = 4, bBitResolution = 32
        add(0x06, 0x24, 0x02, 0x01, 0x04, 32)
        // Isochronous OUT endpoint (7-byte): addr 0x01, wMaxPacketSize 384, bInterval 4
        add(0x07, 0x05, 0x01, 0x0D, 0x80, 0x01, 0x04)

        return ByteArray(bytes.size) { bytes[it].toByte() }
    }

    @Test
    fun `parses a UAC2 device with clock source and endpoint interval`() {
        val caps = UsbAudioClass.parse(uac2Descriptors())

        assertEquals(UacVersion.UAC2, caps.version)
        assertEquals(0, caps.controlInterface)
        assertEquals(0x09, caps.clockSourceId)

        val alt = caps.altSettings.single()
        assertEquals(2, alt.channels)         // from AS_GENERAL
        assertEquals(32, alt.bitResolution)   // from FORMAT_TYPE
        assertEquals(4, alt.subframeBytes)
        assertEquals(8, alt.bytesPerFrame)
        assertEquals(0x01, alt.endpointAddress)
        assertEquals(384, alt.maxPacketSize)
        assertEquals(4, alt.bInterval)
        assertTrue(alt.sampleRates.isEmpty())  // UAC2 rates come from the clock
    }
}
