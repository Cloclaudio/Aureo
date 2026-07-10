package com.aureo.player.ui.components

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.Player

/** Snapshot of the bits of the player the UI renders. */
data class PlayerUiState(
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkData: ByteArray? = null,
    val artworkUri: Uri? = null,
    val durationMs: Long = 0L,
    val mediaId: String? = null,
    val playbackUri: Uri? = null,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffle: Boolean = false,
) {
    /**
     * Whether the transport button should show "pause". Driven by the play *intent*
     * ([playWhenReady]) rather than [isPlaying], so the button is responsive and correct even before
     * the session confirms the READY state to the controller.
     */
    val showPause: Boolean
        get() = playWhenReady && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED

    // ByteArray in a data class needs value-based equals/hashCode to avoid churn.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PlayerUiState) return false
        return hasMedia == other.hasMedia &&
            isPlaying == other.isPlaying &&
            playWhenReady == other.playWhenReady &&
            playbackState == other.playbackState &&
            title == other.title &&
            artist == other.artist &&
            album == other.album &&
            durationMs == other.durationMs &&
            mediaId == other.mediaId &&
            repeatMode == other.repeatMode &&
            shuffle == other.shuffle &&
            artworkUri == other.artworkUri &&
            artworkData.contentEquals(other.artworkData)
    }

    override fun hashCode(): Int {
        var result = hasMedia.hashCode()
        result = 31 * result + isPlaying.hashCode()
        result = 31 * result + (title?.hashCode() ?: 0)
        result = 31 * result + (mediaId?.hashCode() ?: 0)
        result = 31 * result + (artworkData?.contentHashCode() ?: 0)
        return result
    }
}

/** Observes [player] and returns a recomposing [PlayerUiState]. */
@Composable
fun rememberPlayerUiState(player: Player?): State<PlayerUiState> {
    val state = remember(player) { mutableStateOf(PlayerUiState()) }

    DisposableEffect(player) {
        if (player == null) {
            state.value = PlayerUiState()
            return@DisposableEffect onDispose {}
        }

        fun snapshot(): PlayerUiState {
            val metadata = player.mediaMetadata
            return PlayerUiState(
                hasMedia = player.currentMediaItem != null,
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                playbackState = player.playbackState,
                title = metadata.title?.toString(),
                artist = metadata.artist?.toString(),
                album = metadata.albumTitle?.toString(),
                artworkData = metadata.artworkData,
                artworkUri = metadata.artworkUri,
                durationMs = player.duration.takeIf { it > 0 } ?: 0L,
                mediaId = player.currentMediaItem?.mediaId,
                playbackUri = player.currentMediaItem?.localConfiguration?.uri,
                repeatMode = player.repeatMode,
                shuffle = player.shuffleModeEnabled,
            )
        }

        state.value = snapshot()
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                state.value = snapshot()
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    return state
}
