package com.aureo.player.ui.components

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import java.nio.ByteBuffer

/** Coil accepts a [ByteBuffer] (embedded art) or a [Uri] (folder cover) as its model. */
fun artworkModel(data: ByteArray?, uri: Uri?): Any? =
    when {
        data != null && data.isNotEmpty() -> ByteBuffer.wrap(data)
        uri != null -> uri
        else -> null
    }

/** Album artwork with a graceful placeholder when nothing is available. */
@Composable
fun Artwork(
    data: ByteArray?,
    uri: Uri?,
    modifier: Modifier = Modifier,
) {
    val model = artworkModel(data, uri)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Album,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxSize(fraction = 0.5f),
            )
        }
    }
}
