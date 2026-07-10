package com.aureo.player.ui.queue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.media3.common.Player

data class QueueItem(val index: Int, val mediaId: String, val title: String)

data class QueueUiState(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
)

/** Observes the player's timeline and returns a recomposing queue snapshot. */
@Composable
fun rememberQueueState(player: Player?): State<QueueUiState> {
    val state = remember(player) { mutableStateOf(QueueUiState()) }

    DisposableEffect(player) {
        if (player == null) {
            state.value = QueueUiState()
            return@DisposableEffect onDispose {}
        }

        fun snapshot(): QueueUiState {
            val items = (0 until player.mediaItemCount).map { i ->
                val item = player.getMediaItemAt(i)
                val title = item.mediaMetadata.title?.toString()
                    ?: item.mediaId.substringAfterLast('/').substringBeforeLast('.')
                QueueItem(index = i, mediaId = item.mediaId, title = title)
            }
            return QueueUiState(items = items, currentIndex = player.currentMediaItemIndex)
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
