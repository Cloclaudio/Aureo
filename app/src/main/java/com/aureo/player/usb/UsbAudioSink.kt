package com.aureo.player.usb

import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.aureo.player.playback.OutputRoute

/**
 * Audio sink that, when the user selects the USB-native route and a stream can be opened, redirects
 * the decoded PCM (or DoP) straight to the native USB Audio Class driver instead of the Android
 * AudioTrack — the "switch the engine behind the MediaSession" integration point.
 *
 * Fully contained: if the route is [OutputRoute.AUTO], the native library is absent, or no USB
 * stream can be opened, it transparently forwards to the wrapped sink (standard / bit-perfect path),
 * so default playback is unaffected.
 *
 * The native isochronous write is synchronous and therefore paces at real time, which lets a simple
 * byte-based clock drive playback position. Timing precision is a follow-up for on-device tuning.
 */
@UnstableApi
class UsbAudioSink(
    sink: AudioSink,
    private val engine: UsbAudioEngine,
    private val route: () -> OutputRoute,
) : ForwardingAudioSink(sink) {

    private var stream: UsbStream? = null
    private var sampleRate = 0
    private var baselineFrames = 0L
    private var endOfStream = false
    private var scratch = ByteArray(0)

    @Throws(AudioSink.ConfigurationException::class)
    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        closeStream()
        if (route() == OutputRoute.USB_NATIVE && MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType) {
            val frameSize = Util.getPcmFrameSize(inputFormat.pcmEncoding, inputFormat.channelCount)
            val bits = Util.getPcmFrameSize(inputFormat.pcmEncoding, 1) * 8
            val opened = engine.openStream(inputFormat.sampleRate, bits)
            if (opened != null && frameSize > 0) {
                stream = opened
                sampleRate = inputFormat.sampleRate
                baselineFrames = 0L
                endOfStream = false
                return // bypass the wrapped (AudioTrack) sink
            }
            opened?.close()
            Log.w(TAG, "USB-native route selected but no stream for ${inputFormat.sampleRate} Hz — falling back to Android output")
        }
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: java.nio.ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val active = stream ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val remaining = buffer.remaining()
        if (remaining <= 0) return true
        if (scratch.size < remaining) scratch = ByteArray(remaining)
        buffer.get(scratch, 0, remaining)
        active.write(scratch, remaining) // blocks when the native ring is full (real-time pacing)
        return true
    }

    /** Position comes from frames actually transferred to the DAC, minus the last flush baseline. */
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val active = stream ?: return super.getCurrentPositionUs(sourceEnded)
        if (sampleRate <= 0) return 0L
        val played = (active.framesPlayed() - baselineFrames).coerceAtLeast(0L)
        return played * 1_000_000L / sampleRate
    }

    override fun isEnded(): Boolean = if (stream != null) endOfStream else super.isEnded()

    override fun hasPendingData(): Boolean = if (stream != null) false else super.hasPendingData()

    override fun playToEndOfStream() {
        if (stream != null) endOfStream = true else super.playToEndOfStream()
    }

    override fun flush() {
        val active = stream
        if (active != null) {
            baselineFrames = active.framesPlayed()
            endOfStream = false
        } else {
            super.flush()
        }
    }

    override fun reset() {
        closeStream()
        super.reset()
    }

    private fun closeStream() {
        stream?.close()
        stream = null
        sampleRate = 0
        baselineFrames = 0L
        endOfStream = false
    }

    private companion object {
        const val TAG = "AureoUsb"
    }
}
