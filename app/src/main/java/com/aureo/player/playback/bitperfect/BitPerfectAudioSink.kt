package com.aureo.player.playback.bitperfect

import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/**
 * Wraps the real [AudioSink] and, right before each AudioTrack (re)configuration, tells the
 * [BitPerfectController] the exact sample rate / channel count about to be played — the correct
 * moment to install the preferred bit-perfect mixer attributes.
 */
@UnstableApi
class BitPerfectAudioSink(
    sink: AudioSink,
    private val controller: BitPerfectController,
) : ForwardingAudioSink(sink) {

    @Throws(AudioSink.ConfigurationException::class)
    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        if (inputFormat.sampleRate != Format.NO_VALUE) {
            controller.onConfigure(inputFormat.sampleRate, inputFormat.channelCount)
        }
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }
}
