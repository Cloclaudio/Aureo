package com.aureo.player.playback.bitperfect

/** State of the Android 14+ native bit-perfect output path, surfaced to the UI. */
enum class BitPerfectMode {
    /** OS < Android 14: the native bit-perfect API is unavailable. */
    UNSUPPORTED,

    /** No USB DAC connected — bit-perfect output requires an external USB DAC. */
    NO_DAC,

    /** A USB DAC is connected and advertises bit-perfect mixer attributes. */
    READY,

    /** Playing bit-perfect at the file's native rate (no Android SRC). */
    ACTIVE,

    /** USB DAC present but no bit-perfect path for the current rate — standard output. */
    FALLBACK,
}

data class BitPerfectStatus(
    val mode: BitPerfectMode,
    val deviceName: String? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
) {
    companion object {
        val Unsupported = BitPerfectStatus(BitPerfectMode.UNSUPPORTED)
        val NoDac = BitPerfectStatus(BitPerfectMode.NO_DAC)
    }
}
