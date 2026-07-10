package com.aureo.player.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Storage Access Framework browser. Works entirely through the persisted tree URI
 * granted by [android.content.Intent.ACTION_OPEN_DOCUMENT_TREE] — no storage runtime
 * permission required. Child folder URIs are themselves valid document URIs, so
 * [DocumentFile.fromTreeUri] re-derives a listable folder from any of them.
 */
class SafFolderRepository(private val context: Context) : FolderRepository {

    override suspend fun list(folder: Uri): List<BrowserEntry> = withContext(Dispatchers.IO) {
        val dir = DocumentFile.fromTreeUri(context, folder) ?: return@withContext emptyList()
        dir.listFiles()
            .mapNotNull { it.toEntry() }
            .sortedWith(browserEntryComparator)
    }

    override suspend fun findCover(folder: Uri): Uri? = withContext(Dispatchers.IO) {
        val dir = DocumentFile.fromTreeUri(context, folder) ?: return@withContext null
        val files = dir.listFiles()
        AudioFormats.COVER_NAMES.firstNotNullOfOrNull { coverName ->
            files.firstOrNull { it.isFile && it.name.equals(coverName, ignoreCase = true) }?.uri
        }
    }

    override fun displayName(folder: Uri): String =
        DocumentFile.fromTreeUri(context, folder)?.name ?: folder.lastPathSegment ?: "?"

    private fun DocumentFile.toEntry(): BrowserEntry? {
        val entryName = name ?: return null
        return when {
            isDirectory -> BrowserEntry(entryName, uri, isDirectory = true, lastModified = lastModified())
            isFile -> {
                val ext = entryName.substringAfterLast('.', "")
                if (AudioFormats.isAudio(ext)) {
                    BrowserEntry(entryName, uri, false, ext, lastModified())
                } else {
                    null
                }
            }
            else -> null
        }
    }
}
