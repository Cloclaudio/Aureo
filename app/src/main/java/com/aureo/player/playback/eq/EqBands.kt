package com.aureo.player.playback.eq

import androidx.annotation.StringRes
import com.aureo.player.R

/** The ten ISO octave bands of the graphic equalizer (31 Hz → 16 kHz). */
object EqBands {

    val CENTER_FREQUENCIES_HZ = intArrayOf(31, 63, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

    /**
     * Upper band edges handed to DynamicsProcessing — geometric midpoints between adjacent
     * centers, the last band extending to the top of the audible range.
     */
    val CUTOFF_FREQUENCIES_HZ = floatArrayOf(44f, 89f, 177f, 354f, 707f, 1_414f, 2_828f, 5_657f, 11_314f, 20_000f)

    val COUNT = CENTER_FREQUENCIES_HZ.size

    const val MIN_LEVEL_MB = -1500
    const val MAX_LEVEL_MB = 1500
}

/** Built-in presets; one level (in millibels) per band of [EqBands]. */
enum class EqPreset(@StringRes val labelRes: Int, val levelsMb: IntArray) {
    FLAT(R.string.eq_preset_flat, intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    BASS_BOOST(R.string.eq_preset_bass, intArrayOf(900, 700, 500, 300, 100, 0, 0, 0, 0, 0)),
    TREBLE_BOOST(R.string.eq_preset_treble, intArrayOf(0, 0, 0, 0, 0, 100, 300, 500, 700, 900)),
    ROCK(R.string.eq_preset_rock, intArrayOf(500, 400, 300, 100, -100, -100, 100, 300, 500, 600)),
    POP(R.string.eq_preset_pop, intArrayOf(-100, 100, 300, 400, 300, 0, -100, -100, 100, 200)),
    JAZZ(R.string.eq_preset_jazz, intArrayOf(400, 300, 100, 200, -200, -200, 0, 100, 300, 400)),
    CLASSICAL(R.string.eq_preset_classical, intArrayOf(300, 200, 100, 0, 0, 0, -100, 100, 300, 400)),
    VOCAL(R.string.eq_preset_vocal, intArrayOf(-200, -100, 0, 200, 400, 400, 300, 100, 0, -100)),
}
