package com.aureo.player.playback

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.aureo.player.dsd.DsdHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Container / stream characteristics shown in the "now playing" screen. Useful now for
 * confirming what the file actually is, and later for verifying bit-perfect output at the
 * file's native sample rate.
 */
data class FormatInfo(
    val sampleRateHz: Int?,
    val bitsPerSample: Int?,
    val bitrateBps: Int?,
    val mime: String?,
    val extension: String,
    val note: String? = null,
) {
    /** e.g. "FLAC · 96.0 kHz · 24 bit" or "DSF · DSD64 · DoP · 176.4 kHz · 24 bit". */
    fun label(): String {
        val parts = mutableListOf<String>()
        extension.takeIf { it.isNotEmpty() }?.let { parts += it.uppercase(Locale.ROOT) }
        note?.let { parts += it }
        sampleRateHz?.let { parts += String.format(Locale.ROOT, "%.1f kHz", it / 1000f) }
        bitsPerSample?.let { parts += "$it bit" }
        if (bitrateBps != null && sampleRateHz == null) parts += "${bitrateBps / 1000} kbps"
        return parts.joinToString(" · ")
    }
}

object FormatReader {

    private val DSD_EXTENSIONS = setOf("dsf", "dff")

    suspend fun read(context: Context, uri: Uri, extension: String): FormatInfo =
        withContext(Dispatchers.IO) {
            if (extension.lowercase(Locale.ROOT) in DSD_EXTENSIONS) {
                readDsd(context, uri, extension) ?: FormatInfo(null, null, null, null, extension)
            } else {
                readWithRetriever(context, uri, extension)
            }
        }

    private fun readDsd(context: Context, uri: Uri, extension: String): FormatInfo? {
        val prefix = ByteArray(DsdHeader.PREFIX_SIZE)
        val read = try {
            context.contentResolver.openInputStream(uri)?.use { input -> fill(input, prefix) } ?: return null
        } catch (_: Exception) {
            return null
        }
        val info = DsdHeader.parse(prefix.copyOf(read)) ?: return null
        return FormatInfo(
            sampleRateHz = info.dopSampleRate,
            bitsPerSample = 24,
            bitrateBps = null,
            mime = "audio/dsd",
            extension = extension,
            note = "${info.dsdName} · DoP",
        )
    }

    private fun readWithRetriever(context: Context, uri: Uri, extension: String): FormatInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)

            fun intKey(key: Int): Int? = retriever.extractMetadata(key)?.trim()?.toIntOrNull()

            val apiSupportsPcmKeys = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            FormatInfo(
                sampleRateHz = if (apiSupportsPcmKeys) {
                    intKey(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                } else null,
                bitsPerSample = if (apiSupportsPcmKeys) {
                    intKey(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                } else null,
                bitrateBps = intKey(MediaMetadataRetriever.METADATA_KEY_BITRATE),
                mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                extension = extension,
            )
        } catch (_: Exception) {
            FormatInfo(null, null, null, null, extension)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Reads up to [buffer].size bytes, returning the count actually read. */
    private fun fill(input: java.io.InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val n = input.read(buffer, offset, buffer.size - offset)
            if (n < 0) break
            offset += n
        }
        return offset
    }
}
