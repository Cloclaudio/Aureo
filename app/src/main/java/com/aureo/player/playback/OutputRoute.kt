package com.aureo.player.playback

/** User-selectable audio output route. */
enum class OutputRoute {
    /** Android output: bit-perfect to a USB DAC on Android 14+, otherwise standard. */
    AUTO,

    /** Native USB Audio Class driver (isochronous, bypasses AudioFlinger). Requires the native
     *  library (`-PenableNativeUsb`) and a claimable USB DAC; falls back to [AUTO] otherwise. */
    USB_NATIVE,
}
