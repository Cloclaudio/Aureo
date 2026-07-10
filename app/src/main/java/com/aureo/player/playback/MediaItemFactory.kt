package com.aureo.player.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.aureo.player.data.BrowserEntry

/** Builds Media3 [MediaItem]s from browser entries, seeding metadata + a fallback cover. */
object MediaItemFactory {

    fun from(entry: BrowserEntry, folderCover: Uri?): MediaItem {
        val title = entry.name.substringBeforeLast('.', entry.name)
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .apply { if (folderCover != null) setArtworkUri(folderCover) }
            .build()

        return MediaItem.Builder()
            .setUri(entry.uri)
            .setMediaId(entry.uri.toString())
            .setMediaMetadata(metadata)
            .build()
    }
}
