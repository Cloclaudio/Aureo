package com.aureo.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.aureo.player.BuildConfig
import com.aureo.player.data.BrowserEntry
import com.aureo.player.data.RootConfig
import com.aureo.player.data.SortOrder
import com.aureo.player.playback.FormatReader
import com.aureo.player.playback.MediaItemFactory
import com.aureo.player.playback.OutputRoute
import com.aureo.player.playback.bitperfect.BitPerfectStatus
import com.aureo.player.playback.eq.EqualizerController
import com.aureo.player.ui.about.AboutScreen
import com.aureo.player.ui.browser.BrowserScreen
import com.aureo.player.ui.browser.BrowserViewModel
import com.aureo.player.ui.components.MiniPlayer
import com.aureo.player.ui.components.rememberPlayerUiState
import com.aureo.player.ui.eq.EqualizerScreen
import com.aureo.player.ui.nowplaying.NowPlayingScreen
import com.aureo.player.ui.queue.QueueScreen
import com.aureo.player.ui.queue.rememberQueueState
import com.aureo.player.ui.usb.UsbOutputDialog
import com.aureo.player.usb.UsbAudioState
import com.aureo.player.usb.UsbProbeResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    root: RootConfig,
    controller: MediaController?,
    bitPerfectStatus: BitPerfectStatus,
    usbState: UsbAudioState,
    usbNativeAvailable: Boolean,
    outputRoute: OutputRoute,
    onSetOutputRoute: (OutputRoute) -> Unit,
    onRequestUsbPermission: () -> Unit,
    onProbeUsb: suspend () -> UsbProbeResult,
    equalizer: EqualizerController,
    onChangeRoot: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browserVm: BrowserViewModel = viewModel()
    LaunchedEffect(root) { browserVm.setRoot(root.uri, root.direct) }

    val playerState by rememberPlayerUiState(controller)
    val queueState by rememberQueueState(controller)
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }

    var showUsb by rememberSaveable { mutableStateOf(false) }
    var usbProbing by remember { mutableStateOf(false) }
    var usbProbeResult by remember { mutableStateOf<UsbProbeResult?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val eqState by equalizer.state.collectAsStateWithLifecycle()

    // Format badge (sample rate / bit depth) for the current track.
    var formatLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(playerState.mediaId) {
        val uri = playerState.playbackUri
        formatLabel = if (uri == null) {
            null
        } else {
            val ext = uri.lastPathSegment?.substringAfterLast('.', "").orEmpty()
            FormatReader.read(context, uri, ext).label().ifEmpty { null }
        }
    }

    // Seek-bar position: refresh once on track/intent changes, and poll only while playing
    // (paused position is stable — seeks update it directly below).
    var positionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(controller, playerState.mediaId, playerState.playWhenReady) {
        positionMs = controller?.currentPosition ?: 0L
        if (playerState.playWhenReady) {
            while (true) {
                delay(500)
                positionMs = controller?.currentPosition ?: 0L
            }
        }
    }

    fun playFrom(entry: BrowserEntry) {
        val c = controller ?: return
        // DSD is played via the DoP extractor, so include it in the queue alongside PCM formats.
        val playable = browserVm.state.entries.filter { it.isAudio }
        if (playable.isEmpty()) return
        val startIndex = playable.indexOfFirst { it.uri == entry.uri }.coerceAtLeast(0)
        val items = playable.map { MediaItemFactory.from(it, browserVm.state.coverUri) }
        c.setMediaItems(items, startIndex, 0L)
        c.prepare()
        c.play()
    }

    BackHandler(enabled = !showNowPlaying && browserVm.state.canGoUp) { browserVm.goUp() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Aureo") },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(Icons.Filled.SwapVert, contentDescription = "Trier")
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    onClick = {
                                        browserVm.setSortOrder(order)
                                        sortMenuOpen = false
                                    },
                                    trailingIcon = {
                                        if (order == browserVm.state.sortOrder) {
                                            Icon(Icons.Filled.Check, contentDescription = null)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showUsb = true }) {
                        Icon(Icons.Filled.Usb, contentDescription = "Sortie USB")
                    }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Plus")
                        }
                        DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Égaliseur") },
                                onClick = { overflowOpen = false; showEqualizer = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Changer de dossier") },
                                onClick = { overflowOpen = false; onChangeRoot() },
                            )
                            DropdownMenuItem(
                                text = { Text("À propos") },
                                onClick = { overflowOpen = false; showAbout = true },
                            )
                        }
                    }
                },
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
            state = browserVm.state,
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
            onSeek = { target ->
                controller?.seekTo(target)
                positionMs = target // keep the bar in place when paused (no polling then)
            },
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
            state = usbState,
            nativeAvailable = usbNativeAvailable,
            route = outputRoute,
            probing = usbProbing,
            probeResult = usbProbeResult,
            onSetRoute = onSetOutputRoute,
            onRequestPermission = onRequestUsbPermission,
            onProbe = {
                scope.launch {
                    usbProbing = true
                    usbProbeResult = try {
                        onProbeUsb()
                    } finally {
                        usbProbing = false
                    }
                }
            },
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
