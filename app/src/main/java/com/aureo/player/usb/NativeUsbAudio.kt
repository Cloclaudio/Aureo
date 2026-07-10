package com.aureo.player.usb

/**
 * JNI bridge to the native USB Audio Class driver (isochronous transfers over usbdevfs).
 *
 * The native library is optional: it is only built when the project is assembled with
 * `-PenableNativeUsb` (see app/build.gradle.kts). When it is absent, [isAvailable] is false and the
 * app keeps using the standard / bit-perfect output path. Always check [isAvailable] before calling
 * the `native*` functions.
 */
object NativeUsbAudio {

    val isAvailable: Boolean = runCatching { System.loadLibrary("aureo_usb") }.isSuccess

    /**
     * Opens the isochronous OUT endpoint on an already-claimed, alt-selected interface and allocates
     * the URB ring.
     *
     * @param fd USB file descriptor from [OpenUsbInterface.fileDescriptor].
     * @param frameBytes bytes per audio frame (channels × subframe size).
     * @param intervalsPerSecond isochronous service intervals per second (packet-rate clock).
     * @return an opaque handle, or 0 on failure.
     */
    external fun nativeOpen(
        fd: Int,
        interfaceId: Int,
        altSetting: Int,
        endpointAddress: Int,
        maxPacketSize: Int,
        bInterval: Int,
        sampleRate: Int,
        frameBytes: Int,
        intervalsPerSecond: Int,
    ): Long

    external fun nativeStart(handle: Long): Boolean

    /** Queues PCM/DoP frames; blocks when the ring is full (real-time back-pressure). */
    external fun nativeWrite(handle: Long, data: ByteArray, length: Int): Int

    /** Frames actually transferred to the DAC so far (for the playback clock). */
    external fun nativeFramesPlayed(handle: Long): Long

    external fun nativeStop(handle: Long)

    external fun nativeClose(handle: Long)
}
