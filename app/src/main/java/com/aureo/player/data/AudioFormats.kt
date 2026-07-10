package com.aureo.player.data

/**
 * Known audio extensions and cover-art file names.
 *
 * [PLAYABLE] formats are decoded natively by Media3/ExoPlayer in the MVP.
 * [DSD] files are listed and recognised but their playback is deferred to the
 * bit-perfect / USB phase (a DoP or native-DSD output path is required).
 */
object AudioFormats {

    val PLAYABLE = setOf("mp3", "flac", "wav", "ogg", "oga", "opus", "m4a", "aac")
    val DSD = setOf("dsf", "dff")
    val ALL = PLAYABLE + DSD

    val COVER_NAMES = listOf(
        "cover.jpg", "cover.png", "cover.jpeg",
        "folder.jpg", "folder.png",
        "front.jpg", "front.png",
        "album.jpg", "albumart.jpg",
    )

    fun isAudio(extension: String): Boolean = extension.lowercase() in ALL
    fun isPlayable(extension: String): Boolean = extension.lowercase() in PLAYABLE
    fun isDsd(extension: String): Boolean = extension.lowercase() in DSD
}
