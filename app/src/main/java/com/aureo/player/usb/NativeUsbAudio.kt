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
     * Opens the isochronous OUT endpoint on an already-claimed interface.
     * @param fd the USB file descriptor from [OpenUsbInterface.fileDescriptor].
     * @return an opaque handle, or 0 on failure.
     */
    external fun nativeOpen(
        fd: Int,
        interfaceId: Int,
        altSetting: Int,
        endpointAddress: Int,
        packetSize: Int,
    ): Long

    external fun nativeStart(handle: Long): Boolean

    /** Queues PCM/DoP/native-DSD frames for isochronous transfer. Returns bytes accepted. */
    external fun nativeWrite(handle: Long, data: ByteArray, length: Int): Int

    external fun nativeStop(handle: Long)

    external fun nativeClose(handle: Long)
}
