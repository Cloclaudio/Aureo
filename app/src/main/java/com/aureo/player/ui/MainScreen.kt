package com.aureo.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.aureo.player.AureoApplication
import com.aureo.player.BuildConfig
import com.aureo.player.data.BrowserEntry
import com.aureo.player.data.DirectFolderRepository
import com.aureo.player.data.RootConfig
import com.aureo.player.data.SafFolderRepository
import com.aureo.player.playback.MediaItemFactory
import com.aureo.player.playback.bitperfect.BitPerfectStatus
import com.aureo.player.playback.eq.EqualizerController
import com.aureo.player.ui.about.AboutScreen
import com.aureo.player.ui.browser.BrowserScreen
import com.aureo.player.ui.browser.BrowserViewModel
import com.aureo.player.ui.components.AureoTopBar
import com.aureo.player.ui.components.MiniPlayer
import com.aureo.player.ui.components.rememberPlayerUiState
import com.aureo.player.ui.eq.EqualizerScreen
import com.aureo.player.ui.nowplaying.NowPlayingScreen
import com.aureo.player.ui.queue.QueueScreen
import com.aureo.player.ui.queue.rememberQueueState
import com.aureo.player.ui.usb.UsbActions
import com.aureo.player.ui.usb.UsbOutputDialog
import com.aureo.player.ui.usb.UsbUiState

@Composable
fun MainScreen(
    root: RootConfig,
    controller: MediaController?,
    bitPerfectStatus: BitPerfectStatus,
    usb: UsbUiState,
    usbActions: UsbActions,
    equalizer: EqualizerController,
    onChangeRoot: () -> Unit,
) {
    val browserVm: BrowserViewModel = viewModel {
        val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) as AureoApplication
        BrowserViewModel(
            saf = SafFolderRepository(app),
            direct = DirectFolderRepository(app),
            prefs = app.preferences,
        )
    }
    val playerVm: PlayerViewModel = viewModel()
    LaunchedEffect(root) { browserVm.setRoot(root.uri, root.direct) }

    val browserState by browserVm.state.collectAsStateWithLifecycle()
    val playerState by rememberPlayerUiState(controller)
    val queueState by rememberQueueState(controller)
    val formatLabel by playerVm.formatLabel.collectAsStateWithLifecycle()
    val positionMs by playerVm.positionMs.collectAsStateWithLifecycle()
    val usbProbe by playerVm.usbProbe.collectAsStateWithLifecycle()
    val eqState by equalizer.state.collectAsStateWithLifecycle()

    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showUsb by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(playerState.mediaId) { playerVm.onTrackChanged(playerState.playbackUri) }
    LaunchedEffect(controller, playerState.mediaId, playerState.playWhenReady) {
        playerVm.trackPosition(controller, playerState.playWhenReady)
    }

    fun playFrom(entry: BrowserEntry) {
        val c = controller ?: return
        // DSD is played via the DoP extractor, so include it in the queue alongside PCM formats.
        val playable = browserState.entries.filter { it.isAudio }
        if (playable.isEmpty()) return
        val startIndex = playable.indexOfFirst { it.uri == entry.uri }.coerceAtLeast(0)
        val items = playable.map { MediaItemFactory.from(it, browserState.coverUri) }
        c.setMediaItems(items, startIndex, 0L)
        c.prepare()
        c.play()
    }

    BackHandler(enabled = !showNowPlaying && browserState.canGoUp) { browserVm.goUp() }

    Scaffold(
        topBar = {
            AureoTopBar(
                sortOrder = browserState.sortOrder,
                onSetSortOrder = browserVm::setSortOrder,
                onShowUsb = { showUsb = true },
                onShowEqualizer = { showEqualizer = true },
                onShowAbout = { showAbout = true },
                onChangeRoot = onChangeRoot,
            )
        },
        bottomBar = {
            if (playerState.hasMedia) {
                MiniPlayer(
                    ui = playerState,
                    onPlayPause = { controller?.togglePlay() },
                    onNext = { controller?.seekToNextMediaItem() },
                    onClick = { showNowPlaying = true },
                )
            }
        },
    ) { innerPadding ->
        BrowserScreen(
            state = browserState,
            onEntryClick = { entry ->
                when {
                    entry.isDirectory -> browserVm.enter(entry)
                    entry.isAudio -> playFrom(entry)
                }
            },
            onCrumbClick = { browserVm.navigateTo(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }

    if (showNowPlaying && playerState.hasMedia) {
        NowPlayingScreen(
            ui = playerState,
            formatLabel = formatLabel,
            bitPerfectStatus = bitPerfectStatus,
            positionMs = positionMs,
            onSeek = { playerVm.seekTo(controller, it) },
            onPlayPause = { controller?.togglePlay() },
            onNext = { controller?.seekToNextMediaItem() },
            onPrevious = { controller?.seekToPreviousMediaItem() },
            onToggleShuffle = { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } },
            onToggleRepeat = { controller?.let { it.repeatMode = nextRepeatMode(it.repeatMode) } },
            onShowQueue = { showQueue = true },
            onCollapse = { showNowPlaying = false },
        )
    }

    if (showQueue) {
        QueueScreen(
            queue = queueState,
            onPlay = { index -> controller?.seekTo(index, 0L) },
            onRemove = { index -> controller?.removeMediaItem(index) },
            onMoveUp = { index -> if (index > 0) controller?.moveMediaItem(index, index - 1) },
            onMoveDown = { index ->
                controller?.let { if (index < it.mediaItemCount - 1) it.moveMediaItem(index, index + 1) }
            },
            onClear = { controller?.clearMediaItems() },
            onDismiss = { showQueue = false },
        )
    }

    if (showEqualizer) {
        EqualizerScreen(
            state = eqState,
            onSetEnabled = equalizer::setEnabled,
            onSetBand = equalizer::setBandLevel,
            onCommitBands = equalizer::commitBandLevels,
            onUsePreset = equalizer::usePreset,
            onDismiss = { showEqualizer = false },
        )
    }

    if (showAbout) {
        AboutScreen(version = BuildConfig.VERSION_NAME, onDismiss = { showAbout = false })
    }

    if (showUsb) {
        UsbOutputDialog(
            usb = usb,
            probe = usbProbe,
            actions = usbActions,
            onProbe = playerVm::probeUsb,
            onDismiss = { showUsb = false },
        )
    }
}

private fun MediaController.togglePlay() {
    // Toggle on the play intent, not isPlaying, so it works before the session confirms READY.
    if (playWhenReady) {
        pause()
    } else {
        if (playbackState == Player.STATE_ENDED) seekTo(0)
        play()
    }
}

/** Cycle OFF → ALL → ONE → OFF. */
private fun nextRepeatMode(current: Int): Int = when (current) {
    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
    else -> Player.REPEAT_MODE_OFF
}
