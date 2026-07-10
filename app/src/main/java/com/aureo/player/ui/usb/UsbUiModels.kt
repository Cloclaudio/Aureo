package com.aureo.player.ui.usb

import com.aureo.player.playback.OutputRoute
import com.aureo.player.usb.UsbAudioState
import com.aureo.player.usb.UsbProbeResult

/** Everything the USB output dialog renders (except the probe, see [UsbProbeUiState]). */
data class UsbUiState(
    val state: UsbAudioState,
    val nativeAvailable: Boolean,
    val route: OutputRoute,
)

/** User intents of the USB output dialog that are handled outside the screen. */
data class UsbActions(
    val onSetRoute: (OutputRoute) -> Unit,
    val onRequestPermission: () -> Unit,
)

/** State of the native bring-up test (owned by the PlayerViewModel). */
data class UsbProbeUiState(
    val probing: Boolean = false,
    val result: UsbProbeResult? = null,
)
