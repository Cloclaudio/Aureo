package com.aureo.player.usb

/** USB Audio Class version, taken from the AudioControl interface protocol byte. */
enum class UacVersion { UAC1, UAC2, UNKNOWN }

/**
 * One alternate setting of an AudioStreaming interface together with its isochronous data
 * endpoint — the unit the native driver claims and streams to.
 *
 * @param sampleRates discrete/continuous rates from the format descriptor. Populated for UAC1;
 *   empty for UAC2 where rates are read from the clock source via control requests.
 * @param bInterval endpoint polling interval; drives the isochronous service interval.
 */
data class UsbAltSetting(
    val interfaceId: Int,
    val altSetting: Int,
    val channels: Int,
    val bitResolution: Int,
    val subframeBytes: Int,
    val sampleRates: List<Int>,
    val endpointAddress: Int,
    val maxPacketSize: Int,
    val bInterval: Int = 1,
) {
    /** Bytes per audio frame (all channels): the isochronous transfer granularity. */
    val bytesPerFrame: Int get() = subframeBytes * channels
}

/** Parsed audio capabilities of a connected USB DAC. */
data class UsbAudioCapabilities(
    val version: UacVersion,
    val altSettings: List<UsbAltSetting>,
    /** AudioControl interface number (wIndex low byte for UAC2 class requests). */
    val controlInterface: Int = 0,
    /** UAC2 clock-source entity id (wIndex high byte for the sample-rate request); 0 if none/UAC1. */
    val clockSourceId: Int = 0,
) {
    val maxBitDepth: Int get() = altSettings.maxOfOrNull { it.bitResolution } ?: 0

    val maxSampleRate: Int get() = altSettings.flatMap { it.sampleRates }.maxOrNull() ?: 0

    /** DoP for DSD64 needs a 24-bit / ≥176.4 kHz PCM path. */
    val supportsDopDsd64: Boolean
        get() = altSettings.any { alt ->
            alt.bitResolution >= 24 &&
                (alt.sampleRates.isEmpty() || alt.sampleRates.any { it >= 176_400 })
        }

    /** The alt setting matching [rate]/[bits], preferring an exact sample-rate match. */
    fun bestMatch(rate: Int, bits: Int): UsbAltSetting? =
        altSettings.filter { it.bitResolution >= bits }
            .let { candidates ->
                candidates.firstOrNull { rate in it.sampleRates } ?: candidates.firstOrNull()
            }
}
