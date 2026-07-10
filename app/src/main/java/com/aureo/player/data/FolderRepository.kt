package com.aureo.player.data

import android.net.Uri

/**
 * Abstraction over folder browsing so the SAF (content://) and direct-file (file://)
 * backends are interchangeable behind the same UI.
 */
interface FolderRepository {

    /** Sub-folders and audio files directly under [folder], already sorted. */
    suspend fun list(folder: Uri): List<BrowserEntry>

    /** A cover-art image ([AudioFormats.COVER_NAMES]) inside [folder], or null. */
    suspend fun findCover(folder: Uri): Uri?

    /** Human-readable name of [folder] for the breadcrumb. */
    fun displayName(folder: Uri): String
}
