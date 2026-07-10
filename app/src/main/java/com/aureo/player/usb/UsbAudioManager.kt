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

    /** Requests USB permission; call [refresh] again once granted. */
    fun requestPermission() {
        val manager = usbManager ?: return
        val device = manager.deviceList.values.firstOrNull(::hasAudioInterface) ?: return
        registerReceiverOnce()
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_IMMUTABLE else 0
        val intent = PendingIntent.getBroadcast(appContext, 0, Intent(ACTION_PERMISSION).setPackage(appContext.packageName), flags)
        manager.requestPermission(device, intent)
    }

    /** Claims the streaming interface matching [rate]/[bits] and returns a handle for the driver. */
    fun openForOutput(rate: Int, bits: Int): OpenUsbInterface? {
        val manager = usbManager ?: return null
        val device = manager.deviceList.values.firstOrNull(::hasAudioInterface) ?: return null
        if (!manager.hasPermission(device)) return null
        val caps = readCapabilities(manager, device)
        val alt = caps.bestMatch(rate, bits) ?: return null
        val connection = manager.openDevice(device) ?: return null
        val usbInterface = (0 until device.interfaceCount)
            .map(device::getInterface)
            .firstOrNull { it.id == alt.interfaceId }
        if (usbInterface == null || !connection.claimInterface(usbInterface, true)) {
            connection.close()
            return null
        }
        return OpenUsbInterface(connection, connection.fileDescriptor, alt)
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
                if (intent.action == ACTION_PERMISSION) refresh()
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
    }
}
