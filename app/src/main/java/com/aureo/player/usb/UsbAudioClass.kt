package com.aureo.player.usb

/**
 * Parses raw USB descriptors (as returned by `UsbDeviceConnection.getRawDescriptors()`) into
 * audio streaming capabilities. Pure and unit-testable — no Android USB objects involved.
 *
 * Handles the common cases: it walks the descriptor list, tracks the current interface, and for
 * each AudioStreaming alternate setting collects the format (bit depth / channels / rates) and the
 * isochronous data endpoint. UAC1 sample-rate lists are read directly; UAC2 rates come from the
 * clock source via control requests (left to the driver) so [UsbAltSetting.sampleRates] is empty.
 */
object UsbAudioClass {

    const val CLASS_AUDIO = 0x01
    const val SUBCLASS_AUDIOCONTROL = 0x01
    const val SUBCLASS_AUDIOSTREAMING = 0x02
    const val PROTOCOL_UAC2 = 0x20

    private const val DT_INTERFACE = 0x04
    private const val DT_ENDPOINT = 0x05
    private const val DT_CS_INTERFACE = 0x24

    private const val AS_FORMAT_TYPE = 0x02

    fun parse(raw: ByteArray): UsbAudioCapabilities {
        var version = UacVersion.UNKNOWN
        val altSettings = mutableListOf<UsbAltSetting>()

        // Mutable state for the AudioStreaming alt setting currently being read.
        var interfaceId = -1
        var altSetting = -1
        var isAudioStreaming = false
        var channels = 0
        var bitResolution = 0
        var subframeBytes = 0
        var rates = emptyList<Int>()
        var endpointAddress = -1
        var maxPacketSize = 0
        var pending = false

        fun flush() {
            if (pending && isAudioStreaming && endpointAddress >= 0) {
                altSettings += UsbAltSetting(
                    interfaceId, altSetting, channels, bitResolution,
                    subframeBytes, rates, endpointAddress, maxPacketSize,
                )
            }
            channels = 0; bitResolution = 0; subframeBytes = 0
            rates = emptyList(); endpointAddress = -1; maxPacketSize = 0; pending = false
        }

        var i = 0
        while (i + 2 <= raw.size) {
            val length = u8(raw, i)
            if (length < 2 || i + length > raw.size) break
            when (u8(raw, i + 1)) {
                DT_INTERFACE -> {
                    flush()
                    val cls = u8(raw, i + 5)
                    val subClass = u8(raw, i + 6)
                    val protocol = u8(raw, i + 7)
                    interfaceId = u8(raw, i + 2)
                    altSetting = u8(raw, i + 3)
                    isAudioStreaming = cls == CLASS_AUDIO && subClass == SUBCLASS_AUDIOSTREAMING
                    if (cls == CLASS_AUDIO && subClass == SUBCLASS_AUDIOCONTROL) {
                        version = if (protocol == PROTOCOL_UAC2) UacVersion.UAC2 else UacVersion.UAC1
                    }
                    pending = isAudioStreaming
                }

                DT_CS_INTERFACE -> if (isAudioStreaming && u8(raw, i + 2) == AS_FORMAT_TYPE) {
                    if (version == UacVersion.UAC2) {
                        subframeBytes = u8(raw, i + 4)
                        bitResolution = u8(raw, i + 5)
                    } else {
                        channels = u8(raw, i + 4)
                        subframeBytes = u8(raw, i + 5)
                        bitResolution = u8(raw, i + 6)
                        rates = parseRates(raw, i + 8, u8(raw, i + 7))
                    }
                }

                DT_ENDPOINT -> if (isAudioStreaming) {
                    endpointAddress = u8(raw, i + 2)
                    maxPacketSize = u16le(raw, i + 4)
                }
            }
            i += length
        }
        flush()
        return UsbAudioCapabilities(version, altSettings)
    }

    /** UAC1 Type-I sample rates: [freqType]==0 → continuous [min,max]; else that many discrete rates. */
    private fun parseRates(raw: ByteArray, offset: Int, freqType: Int): List<Int> =
        if (freqType == 0) {
            if (offset + 6 <= raw.size) listOf(u24le(raw, offset), u24le(raw, offset + 3)) else emptyList()
        } else {
            (0 until freqType).mapNotNull { k ->
                val o = offset + k * 3
                if (o + 3 <= raw.size) u24le(raw, o) else null
            }
        }

    private fun u8(b: ByteArray, o: Int): Int = b[o].toInt() and 0xFF
    private fun u16le(b: ByteArray, o: Int): Int = u8(b, o) or (u8(b, o + 1) shl 8)
    private fun u24le(b: ByteArray, o: Int): Int = u8(b, o) or (u8(b, o + 1) shl 8) or (u8(b, o + 2) shl 16)
}
