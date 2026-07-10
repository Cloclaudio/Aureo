package com.aureo.player.playback.eq

import android.content.Context
import android.media.audiofx.Equalizer
import android.util.Log
import com.aureo.player.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class EqBand(val centerFreqHz: Int, val levelMb: Int)

data class EqualizerState(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val selectedPreset: Int = -1,
)

/**
 * Graphic equalizer over the system [Equalizer] AudioEffect.
 *
 * Deliberately **lazy**: the effect is created only while the EQ is enabled and released when it is
 * turned off. With no effect attached (the default), the audio path stays untouched — so bit-perfect
 * output is preserved. The EQ therefore affects only the standard Android output; it does not (and
 * must not) apply to the bit-perfect or native-USB paths.
 *
 * Lifecycle: this controller is an Application-scoped singleton. The playback service calls
 * [attach] in onCreate and [detach] in onDestroy; the controller (and its coroutine scope) must
 * survive service restarts, so [detach] only releases the audio effect and stays re-attachable.
 */
class EqualizerController(context: Context) {

    private val prefs = AppPreferences(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    private var sessionId: Int? = null
    private var equalizer: Equalizer? = null

    private var bandCount = 0
    private var centerFreqs: List<Int> = emptyList()
    private var minMb = -1500
    private var maxMb = 1500
    private var presetNames: List<String> = emptyList()
    private var levels = IntArray(0)
    private var selectedPreset = -1

    /** Bind to the player's audio session, read capabilities, and restore saved settings. */
    fun attach(audioSessionId: Int) {
        sessionId = audioSessionId
        val ok = runCatching {
            val probe = Equalizer(PRIORITY, audioSessionId)
            readCapabilities(probe)
            probe.release()
        }.onFailure { Log.w(TAG, "Equalizer probe failed for session $audioSessionId", it) }.isSuccess
        if (!ok || bandCount == 0) {
            _state.value = EqualizerState(available = false)
            return
        }
        scope.launch { loadPersisted() }
    }

    /** Releases the audio effect but keeps the controller re-attachable (see class doc). */
    fun detach() {
        releaseEqualizer()
        sessionId = null
    }

    fun setEnabled(enabled: Boolean) {
        if (bandCount == 0) return
        if (enabled) applyEnabled() else releaseEqualizer().also { publish(false) }
        scope.launch { prefs.setEqEnabled(enabled) }
    }

    /** Applies a band level live (no persistence — call [commitBandLevels] when the drag ends). */
    fun setBandLevel(index: Int, millibels: Int) {
        if (index !in 0 until bandCount) return
        levels[index] = millibels.coerceIn(minMb, maxMb)
        selectedPreset = -1
        runCatching { equalizer?.setBandLevel(index.toShort(), levels[index].toShort()) }
            .onFailure { Log.w(TAG, "setBandLevel($index) failed", it) }
        publish(_state.value.enabled)
    }

    /** Persists the current custom band levels — called once per slider gesture, not per tick. */
    fun commitBandLevels() {
        scope.launch {
            prefs.setEqLevels(levels.toList())
            prefs.setEqPreset(-1)
        }
    }

    fun usePreset(index: Int) {
        if (index !in presetNames.indices) return
        selectedPreset = index
        val eq = ensureEqualizer()
        runCatching {
            eq?.usePreset(index.toShort())
            eq?.let { for (i in 0 until bandCount) levels[i] = it.getBandLevel(i.toShort()).toInt() }
            eq?.setEnabled(true)
        }.onFailure { Log.w(TAG, "Applying preset $index failed", it) }
        publish(enabled = true)
        scope.launch {
            prefs.setEqEnabled(true)
            prefs.setEqPreset(index)
            prefs.setEqLevels(levels.toList())
        }
    }

    private suspend fun loadPersisted() {
        val enabled = prefs.eqEnabled.first()
        val savedLevels = prefs.eqLevels.first()
        val preset = prefs.eqPreset.first()
        if (savedLevels.size == bandCount) {
            savedLevels.forEachIndexed { i, mb -> levels[i] = mb.coerceIn(minMb, maxMb) }
        }
        selectedPreset = preset
        if (enabled) applyEnabled() else publish(enabled = false)
    }

    private fun applyEnabled() {
        val eq = ensureEqualizer() ?: return
        runCatching {
            if (selectedPreset in presetNames.indices) {
                eq.usePreset(selectedPreset.toShort())
                for (i in 0 until bandCount) levels[i] = eq.getBandLevel(i.toShort()).toInt()
            } else {
                for (i in 0 until bandCount) eq.setBandLevel(i.toShort(), levels[i].toShort())
            }
            eq.setEnabled(true)
        }.onFailure { Log.w(TAG, "Enabling equalizer failed", it) }
        publish(enabled = true)
    }

    private fun ensureEqualizer(): Equalizer? {
        val sid = sessionId ?: return null
        if (equalizer == null) {
            equalizer = runCatching { Equalizer(PRIORITY, sid) }
                .onFailure { Log.w(TAG, "Creating equalizer effect failed", it) }
                .getOrNull()
        }
        return equalizer
    }

    private fun releaseEqualizer() {
        runCatching { equalizer?.release() }
        equalizer = null
    }

    private fun readCapabilities(eq: Equalizer) {
        bandCount = eq.numberOfBands.toInt()
        val range = eq.bandLevelRange
        minMb = range[0].toInt()
        maxMb = range[1].toInt()
        centerFreqs = (0 until bandCount).map { eq.getCenterFreq(it.toShort()) / 1000 } // mHz → Hz
        presetNames = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
        levels = IntArray(bandCount)
    }

    private fun publish(enabled: Boolean) {
        _state.value = EqualizerState(
            available = bandCount > 0,
            enabled = enabled,
            minLevelMb = minMb,
            maxLevelMb = maxMb,
            bands = (0 until bandCount).map { EqBand(centerFreqs.getOrElse(it) { 0 }, levels[it]) },
            presets = presetNames,
            selectedPreset = selectedPreset,
        )
    }

    private companion object {
        const val PRIORITY = 0
        const val TAG = "AureoEq"
    }
}
