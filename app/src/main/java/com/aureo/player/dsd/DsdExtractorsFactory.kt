package com.aureo.player.dsd

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.DefaultExtractorsFactory

/** Prepends the DSD extractor to Media3's default set (mp3/flac/wav/ogg…). */
@UnstableApi
class DsdExtractorsFactory : ExtractorsFactory {

    private val default = DefaultExtractorsFactory()

    override fun createExtractors(): Array<Extractor> =
        (listOf<Extractor>(DsdExtractor()) + default.createExtractors()).toTypedArray()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> =
        (listOf<Extractor>(DsdExtractor()) + default.createExtractors(uri, responseHeaders)).toTypedArray()
}
