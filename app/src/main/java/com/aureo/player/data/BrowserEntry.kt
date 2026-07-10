package com.aureo.player.data

import android.net.Uri

/** A single row in the folder browser: either a sub-folder or an audio file. */
data class BrowserEntry(
    val name: String,
    val uri: Uri,
    val isDirectory: Boolean,
    val extension: String = "",
) {
    val isAudio: Boolean get() = !isDirectory && AudioFormats.isAudio(extension)
    val isPlayable: Boolean get() = !isDirectory && AudioFormats.isPlayable(extension)
    val isDsd: Boolean get() = !isDirectory && AudioFormats.isDsd(extension)
}

/** Folders first, then case-insensitive name order. */
val browserEntryComparator: Comparator<BrowserEntry> =
    compareByDescending<BrowserEntry> { it.isDirectory }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
