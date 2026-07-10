package com.aureo.player.playback

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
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
) {
    /** e.g. "FLAC · 96.0 kHz · 24 bit". */
    fun label(): String {
        val parts = mutableListOf<String>()
        extension.takeIf { it.isNotEmpty() }?.let { parts += it.uppercase(Locale.ROOT) }
        sampleRateHz?.let { parts += String.format(Locale.ROOT, "%.1f kHz", it / 1000f) }
        bitsPerSample?.let { parts += "$it bit" }
        if (bitrateBps != null && sampleRateHz == null) parts += "${bitrateBps / 1000} kbps"
        return parts.joinToString(" · ")
    }
}

object FormatReader {

    suspend fun read(context: Context, uri: Uri, extension: String): FormatInfo =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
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
}
