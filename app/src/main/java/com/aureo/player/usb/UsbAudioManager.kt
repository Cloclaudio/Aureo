package com.aureo.player.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of USB DAC discovery, surfaced to the UI (foundation for the native driver). */
sealed interface UsbAudioState {
    data object NoDevice : UsbAudioState
    data class PermissionRequired(val deviceName: String) : UsbAudioState
    data class Ready(val deviceName: String, val capabilities: UsbAudioCapabilities) : UsbAudioState
}

/** A claimed connection ready to hand to the native isochronous driver. */
data class OpenUsbInterface(
    val connection: UsbDeviceConnection,
    val fileDescriptor: Int,
    val altSetting: UsbAltSetting,
    val sampleRate: Int,
    /** Isochronous service intervals per second (drives packet sizing in the native driver). */
    val intervalsPerSecond: Int,
)

/**
 * Discovers a connected USB DAC via [UsbManager], handles the runtime permission prompt, parses its
 * UAC capabilities and can claim its streaming interface for the native driver.
 *
 * Phase 3 step-2 groundwork: not yet wired into playback — the isochronous output path lives in the
 * native module (see `src/main/cpp`) and requires on-device development.
 */
class UsbAudioManager(context: Context) {

    private val appContext = context.applicationContext
    private val usbManager: UsbManager? = appContext.getSystemService(UsbManager::class.java)

    private val _state = MutableStateFlow<UsbAudioState>(UsbAudioState.NoDevice)
    val state: StateFlow<UsbAudioState> = _state.asStateFlow()

    private var permissionReceiver: BroadcastReceiver? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Scans for a USB audio device and updates [state]. Descriptor I/O runs off the main thread. */
    fun refresh() {
        val manager = usbManager ?: return
        scope.launch {
            val device = manager.deviceList.values.firstOrNull(::hasAudioInterface)
            _state.value = when {
                device == null -> UsbAudioState.NoDevice
                !manager.hasPermission(device) -> UsbAudioState.PermissionRequired(device.deviceLabel())
                else -> UsbAudioState.Ready(device.deviceLabel(), readCapabilities(manager, device))
            }
        }
    }

    /** Requests USB permission; the result broadcast triggers a [refresh]. */
    fun requestPermission() {
        val manager = usbManager ?: return
        val device = manager.deviceList.values.firstOrNull(::hasAudioInterface) ?: return
        registerReceiverOnce()
        // Must be MUTABLE: the system fills in EXTRA_DEVICE / EXTRA_PERMISSION_GRANTED when it
        // sends the result. The intent stays safe because it is explicit (setPackage).
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = PendingIntent.getBroadcast(
            appContext,
            0,
            Intent(ACTION_PERMISSION).setPackage(appContext.packageName),
            flags,
        )
        manager.requestPermission(device, intent)
    }

    /**
     * Claims the streaming interface whose format matches [rate]/[bits], selects the alt setting,
     * tells the DAC to clock at [rate], and returns a handle for the native driver.
     */
    fun openForOutput(rate: Int, bits: Int): OpenUsbInterface? {
        val manager = usbManager ?: return null
        val device = manager.deviceList.values.firstOrNull(::hasAudioInterface) ?: return null
        if (!manager.hasPermission(device)) {
            Log.w(TAG, "openForOutput: no USB permission for ${device.deviceLabel()}")
            return null
        }
        val caps = readCapabilities(manager, device)
        val alt = caps.bestMatch(rate, bits)
        if (alt == null) {
            Log.w(TAG, "openForOutput: no alt setting matches $rate Hz / $bits-bit (caps: ${caps.altSettings.size} alt)")
            return null
        }

        val usbInterface = (0 until device.interfaceCount)
            .map(device::getInterface)
            .firstOrNull { it.id == alt.interfaceId && it.alternateSetting == alt.altSetting }
        if (usbInterface == null) {
            Log.w(TAG, "openForOutput: interface ${alt.interfaceId}/alt ${alt.altSetting} not found on device")
            return null
        }

        val connection = manager.openDevice(device) ?: return null
        if (!connection.claimInterface(usbInterface, true)) {
            Log.w(TAG, "openForOutput: claimInterface(${alt.interfaceId}) failed")
            connection.close()
            return null
        }
        if (!connection.setInterface(usbInterface)) { // activate the streaming alt setting
            Log.w(TAG, "openForOutput: setInterface(alt ${alt.altSetting}) failed — native SETINTERFACE will retry")
        }
        if (!UsbControl.setSampleRate(connection, caps, alt, rate)) {
            Log.w(TAG, "openForOutput: SET_CUR $rate Hz failed — device may clock at a wrong rate (pitch)")
        }

        return OpenUsbInterface(
            connection = connection,
            fileDescriptor = connection.fileDescriptor,
            altSetting = alt,
            sampleRate = rate,
            intervalsPerSecond = intervalsPerSecond(caps.version, alt.bInterval),
        )
    }

    /**
     * Isochronous service intervals per second. `UsbDevice.getSpeed()` is not public SDK, so we use
     * the UAC version as a proxy for the bus speed: UAC1 devices enumerate at full speed (1 ms
     * frames), UAC2 devices at high speed (125 µs micro-frames).
     */
    private fun intervalsPerSecond(version: UacVersion, bInterval: Int): Int {
        val interval = bInterval.coerceAtLeast(1)
        return if (version == UacVersion.UAC2) {
            // 8000 micro-frames/s; service interval = 2^(bInterval-1) micro-frames.
            (8000 / (1 shl (interval - 1))).coerceAtLeast(1)
        } else {
            // Full speed: 1 ms frames; service interval = bInterval ms.
            (1000 / interval).coerceAtLeast(1)
        }
    }

    fun release() {
        permissionReceiver?.let { runCatching { appContext.unregisterReceiver(it) } }
        permissionReceiver = null
        scope.cancel()
    }

    private fun readCapabilities(manager: UsbManager, device: UsbDevice): UsbAudioCapabilities {
        val connection = manager.openDevice(device) ?: return UsbAudioCapabilities(UacVersion.UNKNOWN, emptyList())
        return try {
            UsbAudioClass.parse(connection.rawDescriptors ?: ByteArray(0))
        } finally {
            connection.close()
        }
    }

    private fun hasAudioInterface(device: UsbDevice): Boolean =
        (0 until device.interfaceCount).any { device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO }

    private fun registerReceiverOnce() {
        if (permissionReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != ACTION_PERMISSION) return
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                Log.i(TAG, "USB permission ${if (granted) "granted" else "denied"}")
                refresh()
            }
        }
        permissionReceiver = receiver
        val filter = IntentFilter(ACTION_PERMISSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(receiver, filter)
        }
    }

    private fun UsbDevice.deviceLabel(): String =
        productName?.takeIf { it.isNotBlank() } ?: "DAC USB"

    private companion object {
        const val ACTION_PERMISSION = "com.aureo.player.USB_PERMISSION"
        const val TAG = "AureoUsb"
    }
}
