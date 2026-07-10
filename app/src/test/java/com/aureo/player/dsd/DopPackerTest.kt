package com.aureo.player.dsd

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DopPackerTest {

    @Test
    fun `reverseByte reverses bit order`() {
        assertEquals(0x80, DopPacker.reverseByte(0x01))
        assertEquals(0x01, DopPacker.reverseByte(0x80))
        assertEquals(0x0F, DopPacker.reverseByte(0xF0))
        assertEquals(0xFF, DopPacker.reverseByte(0xFF))
        assertEquals(0x00, DopPacker.reverseByte(0x00))
    }

    @Test
    fun `mono packs two DSD bytes per 24-bit sample with alternating markers`() {
        // Arrange: one channel, 4 DSD bytes -> 2 DoP frames.
        val channels = arrayOf(byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte()))

        // Act
        val packed = DopPacker.pack(channels, startMarkerA = true)

        // Assert: little-endian [lsb=later, msb=earlier, marker]; markers 0x05 then 0xFA.
        val expected = byteArrayOf(
            0xBB.toByte(), 0xAA.toByte(), 0x05,
            0xDD.toByte(), 0xCC.toByte(), 0xFA.toByte(),
        )
        assertArrayEquals(expected, packed.pcm)
        assertEquals(2, packed.frames)
        assertTrue(packed.nextMarkerA) // two frames consumed -> parity unchanged
    }

    @Test
    fun `stereo interleaves channels within each frame`() {
        val channels = arrayOf(
            byteArrayOf(0x11, 0x22),
            byteArrayOf(0x33, 0x44),
        )

        val packed = DopPacker.pack(channels, startMarkerA = true)

        val expected = byteArrayOf(
            0x22, 0x11, 0x05, // channel 0, frame 0
            0x44, 0x33, 0x05, // channel 1, frame 0
        )
        assertArrayEquals(expected, packed.pcm)
        assertEquals(1, packed.frames)
        assertFalse(packed.nextMarkerA) // odd number of frames flips parity
    }

    @Test
    fun `marker parity is continuous across successive packs`() {
        val first = DopPacker.pack(arrayOf(byteArrayOf(0x01, 0x02)), startMarkerA = true)
        assertFalse(first.nextMarkerA)
        val second = DopPacker.pack(arrayOf(byteArrayOf(0x03, 0x04)), startMarkerA = first.nextMarkerA)
        // Second frame must start with marker 0xFA because parity carried over.
        assertEquals(0xFA.toByte(), second.pcm[2])
    }

    @Test
    fun `odd trailing byte is dropped (frames use byte pairs)`() {
        val packed = DopPacker.pack(arrayOf(byteArrayOf(0x01, 0x02, 0x03)), startMarkerA = true)
        assertEquals(1, packed.frames)
        assertEquals(3, packed.pcm.size)
    }
}
