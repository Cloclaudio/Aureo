package com.aureo.player.ui.eq

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aureo.player.R
import com.aureo.player.playback.eq.EqualizerState
import java.util.Locale

@Composable
fun EqualizerScreen(
    state: EqualizerState,
    onSetEnabled: (Boolean) -> Unit,
    onSetBand: (Int, Int) -> Unit,
    onCommitBands: () -> Unit,
    onUsePreset: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.action_close))
                    }
                    Text(
                        stringResource(R.string.menu_equalizer),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.available) {
                        Switch(checked = state.enabled, onCheckedChange = onSetEnabled)
                    }
                }

                if (!state.available) {
                    Text(
                        stringResource(R.string.eq_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                    return@Column
                }

                PresetPicker(state, onUsePreset)

                state.bands.forEachIndexed { index, band ->
                    BandRow(
                        label = freqLabel(band.centerFreqHz),
                        levelMb = band.levelMb,
                        minMb = state.minLevelMb,
                        maxMb = state.maxLevelMb,
                        onLevel = { onSetBand(index, it) },
                        onLevelFinished = onCommitBands,
                    )
                }

                Text(
                    text = stringResource(R.string.eq_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 16.dp, bottom = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun PresetPicker(state: EqualizerState, onUsePreset: (Int) -> Unit) {
    if (state.presets.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val label = state.presets.getOrNull(state.selectedPreset)?.let { stringResource(it.labelRes) }
        ?: stringResource(R.string.eq_custom)
    Box(Modifier.padding(vertical = 8.dp)) {
        OutlinedButton(onClick = { open = true }) {
            Text(stringResource(R.string.eq_preset, label))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.presets.forEachIndexed { index, preset ->
                DropdownMenuItem(
                    text = { Text(stringResource(preset.labelRes)) },
                    onClick = {
                        onUsePreset(index)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun BandRow(
    label: String,
    levelMb: Int,
    minMb: Int,
    maxMb: Int,
    onLevel: (Int) -> Unit,
    onLevelFinished: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
        Slider(
            value = levelMb.toFloat(),
            onValueChange = { onLevel(it.toInt()) },
            onValueChangeFinished = onLevelFinished,
            valueRange = minMb.toFloat()..maxMb.toFloat(),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = String.format(Locale.ROOT, "%+d dB", levelMb / 100),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(52.dp),
        )
    }
}

private fun freqLabel(hz: Int): String =
    if (hz >= 1000) String.format(Locale.ROOT, "%.1f kHz", hz / 1000f) else "$hz Hz"
