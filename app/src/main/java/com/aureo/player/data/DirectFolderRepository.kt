package com.aureo.player.data

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.aureo.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Direct filesystem browser (file:// URIs) for the "full access" mode. Requires
 * MANAGE_EXTERNAL_STORAGE at runtime; natural for large local libraries on sideloaded builds.
 */
class DirectFolderRepository(private val context: Context) : FolderRepository {

    override suspend fun list(folder: Uri): List<BrowserEntry> = withContext(Dispatchers.IO) {
        val dir = folder.toFileOrNull() ?: return@withContext emptyList()
        val children = dir.listFiles() ?: return@withContext emptyList()
        children.mapNotNull { file ->
            when {
                file.isDirectory ->
                    BrowserEntry(file.name, file.toUri(), isDirectory = true, lastModified = file.lastModified())
                file.isFile && AudioFormats.isAudio(file.extension) ->
                    BrowserEntry(file.name, file.toUri(), false, file.extension, file.lastModified())
                else -> null
            }
        }.sortedWith(browserEntryComparator)
    }

    override suspend fun findCover(folder: Uri): Uri? = withContext(Dispatchers.IO) {
        val dir = folder.toFileOrNull() ?: return@withContext null
        val files = dir.listFiles() ?: return@withContext null
        AudioFormats.COVER_NAMES.firstNotNullOfOrNull { coverName ->
            files.firstOrNull { it.isFile && it.name.equals(coverName, ignoreCase = true) }?.toUri()
        }
    }

    override fun displayName(folder: Uri): String =
        folder.toFileOrNull()?.name?.takeIf { it.isNotEmpty() } ?: context.getString(R.string.storage_root)

    private fun Uri.toFileOrNull(): File? = path?.let(::File)
}
