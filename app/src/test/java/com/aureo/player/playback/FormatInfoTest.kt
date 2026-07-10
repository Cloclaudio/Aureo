package com.aureo.player.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatInfoTest {

    @Test
    fun `PCM label lists extension, rate and bit depth`() {
        val info = FormatInfo(sampleRateHz = 96_000, bitsPerSample = 24, bitrateBps = null, mime = null, extension = "flac")
        assertEquals("FLAC · 96.0 kHz · 24 bit", info.label())
    }

    @Test
    fun `lossy label falls back to bitrate when no sample rate`() {
        val info = FormatInfo(sampleRateHz = null, bitsPerSample = null, bitrateBps = 320_000, mime = null, extension = "mp3")
        assertEquals("MP3 · 320 kbps", info.label())
    }

    @Test
    fun `DSD label includes the DoP note`() {
        val info = FormatInfo(
            sampleRateHz = 176_400,
            bitsPerSample = 24,
            bitrateBps = null,
            mime = "audio/dsd",
            extension = "dsf",
            note = "DSD64 · DoP",
        )
        assertEquals("DSF · DSD64 · DoP · 176.4 kHz · 24 bit", info.label())
    }
}
