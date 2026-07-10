package com.aureo.player.dsd

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput

/**
 * Media3 extractor for `.dsf` / `.dff` files. Streams the DSD data out as 24-bit PCM DoP
 * (DSD-over-PCM) so a DoP-capable DAC — reached through the Phase 2 bit-perfect path — plays
 * the original DSD. Emits raw PCM at the DoP sample rate (DSD rate / 16).
 */
@UnstableApi
class DsdExtractor : Extractor {

    private var extractorOutput: ExtractorOutput? = null
    private var trackOutput: TrackOutput? = null

    private var info: DsdInfo? = null
    private var positionedAtData = false

    private var bytesConsumed = 0L
    private var timeUs = 0L
    private var markerA = true

    private var block = ByteArray(0)

    override fun sniff(input: ExtractorInput): Boolean {
        val id = ByteArray(4)
        input.peekFully(id, 0, 4)
        return DsdHeader.sniff(id)
    }

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
        trackOutput = output.track(0, C.TRACK_TYPE_AUDIO)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val currentInfo = info ?: parseHeader(input)?.also { info = it }
            ?: throw ParserException.createForMalformedContainer("Malformed or unsupported DSD file", null)

        val track = trackOutput ?: return Extractor.RESULT_END_OF_INPUT

        if (!positionedAtData) {
            // DsdHeader guarantees dataOffset lies within the sniffed prefix, so the Int cast is safe.
            input.skipFully(currentInfo.dataOffset.toInt())
            positionedAtData = true
        }

        val remaining = currentInfo.dataSizeBytes - bytesConsumed
        if (remaining <= 0) return Extractor.RESULT_END_OF_INPUT

        val toRead = minOf(currentInfo.superBlockBytes.toLong(), remaining).toInt()
        val read = fill(input, toRead)
        if (read <= 0) return Extractor.RESULT_END_OF_INPUT

        val channels = DsdData.channels(currentInfo, block, read)
        val packed = DopPacker.pack(channels, markerA)
        markerA = packed.nextMarkerA
        bytesConsumed += read

        if (packed.pcm.isNotEmpty()) {
            val data = ParsableByteArray(packed.pcm)
            track.sampleData(data, packed.pcm.size)
            track.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, packed.pcm.size, 0, null)
            timeUs += packed.frames.toLong() * 1_000_000L / currentInfo.dopSampleRate
        }
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        // SeekMap is unseekable; the only seek is back to the start.
        positionedAtData = false
        bytesConsumed = 0L
        this.timeUs = 0L
        markerA = true
    }

    override fun release() {
        info = null
        trackOutput = null
        extractorOutput = null
    }

    private fun parseHeader(input: ExtractorInput): DsdInfo? {
        val length = input.length
        val peekLen = when {
            length in 1 until DsdHeader.PREFIX_SIZE.toLong() -> length.toInt()
            else -> DsdHeader.PREFIX_SIZE
        }
        val prefix = ByteArray(peekLen)
        input.peekFully(prefix, 0, peekLen)
        val parsed = DsdHeader.parse(prefix) ?: return null

        val output = extractorOutput ?: return null
        block = ByteArray(parsed.superBlockBytes)
        trackOutput?.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(C.ENCODING_PCM_24BIT)
                .setChannelCount(parsed.channelCount)
                .setSampleRate(parsed.dopSampleRate)
                .build(),
        )
        output.seekMap(SeekMap.Unseekable(parsed.durationUs))
        output.endTracks()
        return parsed
    }

    /** Reads up to [length] bytes into [block], returning the number actually read. */
    private fun fill(input: ExtractorInput, length: Int): Int {
        var offset = 0
        while (offset < length) {
            val result = input.read(block, offset, length - offset)
            if (result == C.RESULT_END_OF_INPUT) break
            offset += result
        }
        return offset
    }
}
