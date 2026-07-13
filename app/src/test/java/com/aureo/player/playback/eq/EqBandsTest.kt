package com.aureo.player.playback.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqBandsTest {

    @Test
    fun `exposes the ten ISO octave centers from 31 Hz to 16 kHz`() {
        assertEquals(
            listOf(31, 63, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000),
            EqBands.CENTER_FREQUENCIES_HZ.toList(),
        )
        assertEquals(10, EqBands.COUNT)
    }

    @Test
    fun `cutoffs are one per band, strictly increasing and above their center`() {
        assertEquals(EqBands.COUNT, EqBands.CUTOFF_FREQUENCIES_HZ.size)
        EqBands.CUTOFF_FREQUENCIES_HZ.toList().zipWithNext { lower, upper ->
            assertTrue("cutoffs must increase ($lower >= $upper)", lower < upper)
        }
        for (i in 0 until EqBands.COUNT) {
            assertTrue(
                "cutoff ${EqBands.CUTOFF_FREQUENCIES_HZ[i]} must sit above its center ${EqBands.CENTER_FREQUENCIES_HZ[i]}",
                EqBands.CUTOFF_FREQUENCIES_HZ[i] > EqBands.CENTER_FREQUENCIES_HZ[i],
            )
        }
    }

    @Test
    fun `every preset defines one level per band, within the allowed range`() {
        EqPreset.entries.forEach { preset ->
            assertEquals("${preset.name} band count", EqBands.COUNT, preset.levelsMb.size)
            preset.levelsMb.forEach { mb ->
                assertTrue(
                    "${preset.name} level $mb out of range",
                    mb in EqBands.MIN_LEVEL_MB..EqBands.MAX_LEVEL_MB,
                )
            }
        }
    }

    @Test
    fun `the flat preset is all zeros`() {
        assertTrue(EqPreset.FLAT.levelsMb.all { it == 0 })
    }
}
