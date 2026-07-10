package com.aureo.player.data

import android.net.Uri

/** A single row in the folder browser: either a sub-folder or an audio file. */
data class BrowserEntry(
    val name: String,
    val uri: Uri,
    val isDirectory: Boolean,
    val extension: String = "",
    val lastModified: Long = 0L,
) {
    val isAudio: Boolean get() = !isDirectory && AudioFormats.isAudio(extension)
    val isPlayable: Boolean get() = !isDirectory && AudioFormats.isPlayable(extension)
    val isDsd: Boolean get() = !isDirectory && AudioFormats.isDsd(extension)
}

/** Default order: folders first, then case-insensitive name. */
val browserEntryComparator: Comparator<BrowserEntry> = comparatorFor(SortOrder.NAME_ASC)

/** A comparator for [order]; folders are always listed before files. */
fun comparatorFor(order: SortOrder): Comparator<BrowserEntry> {
    val foldersFirst = compareByDescending<BrowserEntry> { it.isDirectory }
    val byName = compareBy(String.CASE_INSENSITIVE_ORDER) { entry: BrowserEntry -> entry.name }
    return when (order) {
        SortOrder.NAME_ASC -> foldersFirst.then(byName)
        SortOrder.NAME_DESC -> foldersFirst.then(byName.reversed())
        SortOrder.DATE_NEW -> foldersFirst.thenByDescending { it.lastModified }.then(byName)
        SortOrder.DATE_OLD -> foldersFirst.thenBy { it.lastModified }.then(byName)
    }
}
