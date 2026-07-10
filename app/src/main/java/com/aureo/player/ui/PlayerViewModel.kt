package com.aureo.player.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import com.aureo.player.AureoApplication
import com.aureo.player.playback.FormatReader
import com.aureo.player.ui.usb.UsbProbeUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Player-adjacent UI state that is not part of the player snapshot: the format badge of the
 * current track, the polled seek-bar position and the USB probe state. Lives in a ViewModel so it
 * survives configuration changes and keeps I/O out of composables.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val _formatLabel = MutableStateFlow<String?>(null)
    val formatLabel = _formatLabel.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs = _positionMs.asStateFlow()

    private val _usbProbe = MutableStateFlow(UsbProbeUiState())
    val usbProbe = _usbProbe.asStateFlow()

    private var formatJob: Job? = null
    private var positionJob: Job? = null

    /** Reads the container characteristics of [uri] for the now-playing format badge. */
    fun onTrackChanged(uri: Uri?) {
        formatJob?.cancel()
        if (uri == null) {
            _formatLabel.value = null
            return
        }
        formatJob = viewModelScope.launch {
            val extension = uri.lastPathSegment?.substringAfterLast('.', "").orEmpty()
            _formatLabel.value =
                FormatReader.read(getApplication(), uri, extension).label().ifEmpty { null }
        }
    }

    /** Refreshes the position once, then polls only while [playWhenReady]. */
    fun trackPosition(controller: MediaController?, playWhenReady: Boolean) {
        positionJob?.cancel()
        _positionMs.value = controller?.currentPosition ?: 0L
        if (controller == null || !playWhenReady) return
        positionJob = viewModelScope.launch {
            while (true) {
                delay(POSITION_POLL_MS)
                _positionMs.value = controller.currentPosition
            }
        }
    }

    /** Seeks and updates the bar immediately (there is no polling while paused). */
    fun seekTo(controller: MediaController?, positionMs: Long) {
        controller?.seekTo(positionMs)
        _positionMs.value = positionMs
    }

    /** Runs the native USB bring-up test; the result lands in [usbProbe]. */
    fun probeUsb() {
        if (_usbProbe.value.probing) return
        viewModelScope.launch {
            _usbProbe.value = UsbProbeUiState(probing = true)
            val engine = getApplication<AureoApplication>().usbAudioEngine
            _usbProbe.value = UsbProbeUiState(probing = false, result = engine.probe())
        }
    }

    private companion object {
        const val POSITION_POLL_MS = 500L
    }
}
