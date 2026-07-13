package com.aureo.player.playback.eq

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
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
    val minLevelMb: Int = EqBands.MIN_LEVEL_MB,
    val maxLevelMb: Int = EqBands.MAX_LEVEL_MB,
    val bands: List<EqBand> = emptyList(),
    val presets: List<EqPreset> = emptyList(),
    val selectedPreset: Int = -1,
)

/**
 * Ten-band graphic equalizer (31 Hz → 16 kHz, ISO octave centers) built on the system
 * [DynamicsProcessing] effect (Android 9+), whose band count and frequencies are freely
 * configurable — unlike the legacy Equalizer effect whose bands are vendor-defined.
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
class EqualizerController(private val prefs: AppPreferences) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    private var sessionId: Int? = null
    private var effect: DynamicsProcessing? = null
    private var effectBroken = false

    private val levels = IntArray(EqBands.COUNT)
    private var selectedPreset = -1

    private val supported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !effectBroken

    /** Bind to the player's audio session and restore saved settings. */
    fun attach(audioSessionId: Int) {
        sessionId = audioSessionId
        if (!supported) {
            _state.value = EqualizerState(available = false)
            return
        }
        scope.launch { loadPersisted() }
    }

    /** Releases the audio effect but keeps the controller re-attachable (see class doc). */
    fun detach() {
        releaseEffect()
        sessionId = null
    }

    fun setEnabled(enabled: Boolean) {
        if (!supported) return
        if (enabled) {
            applyEnabled()
        } else {
            releaseEffect()
            publish(enabled = false)
        }
        scope.launch { prefs.setEqEnabled(enabled) }
    }

    /** Applies a band level live (no persistence — call [commitBandLevels] when the drag ends). */
    fun setBandLevel(index: Int, millibels: Int) {
        if (!supported || index !in 0 until EqBands.COUNT) return
        levels[index] = millibels.coerceIn(EqBands.MIN_LEVEL_MB, EqBands.MAX_LEVEL_MB)
        selectedPreset = -1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { effect?.setPreEqBandAllChannelsTo(index, dpBand(index)) }
                .onFailure { Log.w(TAG, "setBandLevel($index) failed", it) }
        }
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
        val preset = EqPreset.entries.getOrNull(index) ?: return
        if (!supported) return
        preset.levelsMb.copyInto(levels)
        selectedPreset = index
        applyEnabled()
        scope.launch {
            prefs.setEqEnabled(true)
            prefs.setEqPreset(index)
            prefs.setEqLevels(levels.toList())
        }
    }

    private suspend fun loadPersisted() {
        val enabled = prefs.eqEnabled.first()
        val saved = prefs.eqLevels.first()
        if (saved.size == EqBands.COUNT) {
            saved.forEachIndexed { i, mb ->
                levels[i] = mb.coerceIn(EqBands.MIN_LEVEL_MB, EqBands.MAX_LEVEL_MB)
            }
        }
        selectedPreset = prefs.eqPreset.first().takeIf { it in EqPreset.entries.indices } ?: -1
        if (enabled) applyEnabled() else publish(enabled = false)
    }

    private fun applyEnabled() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = ensureEffect()
        if (dp == null) {
            publish(enabled = false)
            return
        }
        runCatching {
            for (i in 0 until EqBands.COUNT) dp.setPreEqBandAllChannelsTo(i, dpBand(i))
            dp.setEnabled(true)
        }.onFailure { Log.w(TAG, "Enabling equalizer failed", it) }
        publish(enabled = true)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun ensureEffect(): DynamicsProcessing? {
        val sid = sessionId ?: return null
        if (effect == null) {
            effect = runCatching {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    CHANNELS,
                    /* preEqInUse = */ true,
                    /* preEqBandCount = */ EqBands.COUNT,
                    /* mbcInUse = */ false,
                    /* mbcBandCount = */ 0,
                    /* postEqInUse = */ false,
                    /* postEqBandCount = */ 0,
                    /* limiterInUse = */ false,
                ).build()
                DynamicsProcessing(PRIORITY, sid, config)
            }.onFailure {
                Log.w(TAG, "DynamicsProcessing unavailable on this device", it)
                effectBroken = true
            }.getOrNull()
        }
        return effect
    }

    /** DynamicsProcessing gains are in dB; our levels are stored in millibels. */
    @RequiresApi(Build.VERSION_CODES.P)
    private fun dpBand(index: Int): DynamicsProcessing.EqBand =
        DynamicsProcessing.EqBand(true, EqBands.CUTOFF_FREQUENCIES_HZ[index], levels[index] / 100f)

    private fun releaseEffect() {
        runCatching { effect?.release() }
        effect = null
    }

    private fun publish(enabled: Boolean) {
        _state.value = EqualizerState(
            available = supported,
            enabled = enabled,
            minLevelMb = EqBands.MIN_LEVEL_MB,
            maxLevelMb = EqBands.MAX_LEVEL_MB,
            bands = EqBands.CENTER_FREQUENCIES_HZ.mapIndexed { i, freq -> EqBand(freq, levels[i]) },
            presets = EqPreset.entries,
            selectedPreset = selectedPreset,
        )
    }

    private companion object {
        const val PRIORITY = 0
        const val CHANNELS = 2
        const val TAG = "AureoEq"
    }
}
