package com.aureo.player.usb

import android.hardware.usb.UsbDeviceConnection
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Result of a native USB output bring-up check. */
data class UsbProbeResult(val success: Boolean, val message: String)

/** An open native isochronous output stream. Not thread-safe; used from the audio sink thread. */
class UsbStream internal constructor(
    private val handle: Long,
    private val connection: UsbDeviceConnection,
) {
    fun write(data: ByteArray, length: Int): Int = NativeUsbAudio.nativeWrite(handle, data, length)

    /** Frames actually transferred to the DAC so far. */
    fun framesPlayed(): Long = NativeUsbAudio.nativeFramesPlayed(handle)

    fun close() {
        NativeUsbAudio.nativeStop(handle)
        NativeUsbAudio.nativeClose(handle)
        connection.close()
    }
}

/**
 * Lifecycle wrapper tying [UsbAudioManager] (claim the interface) to [NativeUsbAudio] (isochronous
 * transfers). This is the integration point for the native USB output engine.
 *
 * [probe] exercises the whole native chain (claim → SETINTERFACE → submit a short silent buffer) so
 * the driver can be brought up and validated on a real DAC before it is wired into playback.
 */
class UsbAudioEngine(private val manager: UsbAudioManager) {

    val nativeAvailable: Boolean get() = NativeUsbAudio.isAvailable

    /**
     * Claims the USB interface for [rate]/[bits] and starts a native isochronous stream, or returns
     * null if unavailable (no native lib, no permission, no claimable interface) so the caller can
     * fall back to the Android output path.
     */
    fun openStream(rate: Int, bits: Int): UsbStream? {
        if (!NativeUsbAudio.isAvailable) return null
        val open = manager.openForOutput(rate, bits) ?: return null
        val alt = open.altSetting
        val handle = NativeUsbAudio.nativeOpen(
            open.fileDescriptor,
            alt.interfaceId,
            alt.altSetting,
            alt.endpointAddress,
            alt.maxPacketSize,
            alt.bInterval,
            open.sampleRate,
            alt.bytesPerFrame,
            open.intervalsPerSecond,
        )
        if (handle == 0L || !NativeUsbAudio.nativeStart(handle)) {
            Log.w(TAG, "Native stream open/start failed (if ${alt.interfaceId}/alt ${alt.altSetting}, ep 0x${alt.endpointAddress.toString(16)})")
            if (handle != 0L) NativeUsbAudio.nativeClose(handle)
            open.connection.close()
            return null
        }
        Log.i(TAG, "Native USB stream started: ${open.sampleRate} Hz, ${alt.bitResolution}-bit, ${alt.channels} ch")
        return UsbStream(handle, open.connection)
    }

    suspend fun probe(rate: Int = 44_100, bits: Int = 16): UsbProbeResult = withContext(Dispatchers.IO) {
        if (!NativeUsbAudio.isAvailable) {
            return@withContext UsbProbeResult(false, "Lib native absente (compilez avec -PenableNativeUsb).")
        }
        val open = manager.openForOutput(rate, bits)
            ?: return@withContext UsbProbeResult(false, "Aucune interface audio USB réclamable.")

        try {
            val alt = open.altSetting
            val handle = NativeUsbAudio.nativeOpen(
                open.fileDescriptor,
                alt.interfaceId,
                alt.altSetting,
                alt.endpointAddress,
                alt.maxPacketSize,
                alt.bInterval,
                open.sampleRate,
                alt.bytesPerFrame,
                open.intervalsPerSecond,
            )
            if (handle == 0L) {
                return@withContext UsbProbeResult(false, "nativeOpen a échoué (SETINTERFACE).")
            }
            try {
                if (!NativeUsbAudio.nativeStart(handle)) {
                    return@withContext UsbProbeResult(false, "nativeStart a échoué.")
                }
                val silence = ByteArray(alt.maxPacketSize.coerceAtLeast(1) * 8)
                val written = NativeUsbAudio.nativeWrite(handle, silence, silence.size)
                NativeUsbAudio.nativeStop(handle)
                if (written >= 0) {
                    UsbProbeResult(true, "OK — if ${alt.interfaceId}/alt ${alt.altSetting}, $written octets transférés.")
                } else {
                    UsbProbeResult(false, "Transfert isochrone KO (write=$written).")
                }
            } finally {
                NativeUsbAudio.nativeClose(handle)
            }
        } finally {
            open.connection.close()
        }
    }

    private companion object {
        const val TAG = "AureoUsb"
    }
}
