package com.aureo.player.playback.bitperfect

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.aureo.player.playback.OutputRoute
import com.aureo.player.usb.UsbAudioEngine
import com.aureo.player.usb.UsbAudioSink

/**
 * Builds the app's audio sink chain around Media3's default sink:
 *
 *   UsbAudioSink (native USB redirect) → BitPerfectAudioSink (Android 14+ mixer attrs) → DefaultAudioSink
 *
 * The outer [UsbAudioSink] only diverts audio when the USB-native route is selected and a stream can
 * be opened; otherwise everything flows through the bit-perfect / standard Android path.
 */
@UnstableApi
class BitPerfectRenderersFactory(
    context: Context,
    private val controller: BitPerfectController,
    private val usbEngine: UsbAudioEngine,
    private val route: () -> OutputRoute,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val base = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
        val bitPerfect = BitPerfectAudioSink(base, controller)
        return UsbAudioSink(bitPerfect, usbEngine, route)
    }
}
