package com.aureo.player.usb

import android.hardware.usb.UsbDeviceConnection
import android.util.Log

/**
 * USB Audio Class control requests. Currently: telling the DAC which sample rate to clock at —
 * essential for bit-perfect output (the device must run at the file's native rate).
 *
 * - UAC1: SET_CUR of the endpoint's SAMPLING_FREQ_CONTROL, 3-byte little-endian rate.
 * - UAC2: SET_CUR of the clock source's CS_SAM_FREQ_CONTROL, 4-byte little-endian rate.
 *
 * The wValue/wIndex/data encoding is pure and unit-tested via [sampleRateRequest].
 */
object UsbControl {

    private const val SET_CUR = 0x01
    private const val FREQ_CONTROL_SELECTOR = 0x01 // SAMPLING_FREQ_CONTROL / CS_SAM_FREQ_CONTROL
    private const val TIMEOUT_MS = 1000

    // bmRequestType: host→device (0), class (0x20), recipient endpoint (0x02) / interface (0x01).
    private const val RT_CLASS_ENDPOINT = 0x22
    private const val RT_CLASS_INTERFACE = 0x21

    /** The wire parameters of a SET_CUR sample-rate request, independent of Android. */
    data class SampleRateRequest(
        val requestType: Int,
        val request: Int,
        val value: Int,
        val index: Int,
        val data: ByteArray,
    )

    fun sampleRateRequest(caps: UsbAudioCapabilities, alt: UsbAltSetting, rate: Int): SampleRateRequest =
        if (caps.version == UacVersion.UAC2) {
            SampleRateRequest(
                requestType = RT_CLASS_INTERFACE,
                request = SET_CUR,
                value = FREQ_CONTROL_SELECTOR shl 8,
                index = (caps.clockSourceId shl 8) or (caps.controlInterface and 0xFF),
                data = le(rate, 4),
            )
        } else {
            SampleRateRequest(
                requestType = RT_CLASS_ENDPOINT,
                request = SET_CUR,
                value = FREQ_CONTROL_SELECTOR shl 8,
                index = alt.endpointAddress and 0xFF,
                data = le(rate, 3),
            )
        }

    /** Issues the request; returns true on success. No-op-safe on any transfer error. */
    fun setSampleRate(
        connection: UsbDeviceConnection,
        caps: UsbAudioCapabilities,
        alt: UsbAltSetting,
        rate: Int,
    ): Boolean {
        val r = sampleRateRequest(caps, alt, rate)
        val sent = runCatching {
            connection.controlTransfer(r.requestType, r.request, r.value, r.index, r.data, r.data.size, TIMEOUT_MS)
        }.onFailure { Log.w(TAG, "SET_CUR controlTransfer threw", it) }.getOrDefault(-1)
        if (sent < 0) {
            Log.w(TAG, "SET_CUR sampling frequency $rate Hz rejected (${caps.version}, wIndex=0x${r.index.toString(16)})")
        }
        return sent >= 0
    }

    private const val TAG = "AureoUsb"

    /** Little-endian encoding of [value] into [bytes] bytes. */
    fun le(value: Int, bytes: Int): ByteArray =
        ByteArray(bytes) { i -> ((value ushr (8 * i)) and 0xFF).toByte() }
}
