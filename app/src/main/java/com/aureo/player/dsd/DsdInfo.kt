package com.aureo.player.dsd

/** DSD container type. */
enum class DsdContainer { DSF, DFF }

/**
 * Parsed characteristics of a DSD file, enough to stream it out as DoP (DSD-over-PCM).
 *
 * @param blockInterleaved DSF stores data in per-channel blocks; DFF interleaves per byte.
 */
data class DsdInfo(
    val container: DsdContainer,
    val channelCount: Int,
    val sampleRateDsd: Int,
    val dataOffset: Long,
    val dataSizeBytes: Long,
    val blockSizePerChannel: Int,
    val blockInterleaved: Boolean,
    val durationUs: Long,
) {
    /** DoP carries 16 DSD bits per 24-bit PCM sample, so the PCM rate is DSD/16. */
    val dopSampleRate: Int get() = sampleRateDsd / 16

    /** Total bytes of one full super-block across all channels (unit of streaming). */
    val superBlockBytes: Int get() = blockSizePerChannel * channelCount

    /** Human label such as "DSD64" / "DSD128" (relative to the 44.1 kHz family). */
    val dsdName: String get() = "DSD" + (sampleRateDsd / 44_100)
}
