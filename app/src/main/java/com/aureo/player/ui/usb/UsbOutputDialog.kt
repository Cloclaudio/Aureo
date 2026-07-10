package com.aureo.player.ui.usb

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aureo.player.usb.UacVersion
import com.aureo.player.usb.UsbAudioCapabilities
import com.aureo.player.usb.UsbAudioState
import com.aureo.player.usb.UsbProbeResult
import java.util.Locale

@Composable
fun UsbOutputDialog(
    state: UsbAudioState,
    nativeAvailable: Boolean,
    probing: Boolean,
    probeResult: UsbProbeResult?,
    onRequestPermission: () -> Unit,
    onProbe: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        icon = { Icon(Icons.Filled.Usb, contentDescription = null) },
        title = { Text("Sortie USB") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    is UsbAudioState.NoDevice ->
                        Text("Aucun DAC USB détecté. Branchez un DAC en USB-C.")

                    is UsbAudioState.PermissionRequired -> {
                        Text("DAC détecté : ${state.deviceName}")
                        OutlinedButton(onClick = onRequestPermission) { Text("Autoriser l'accès") }
                    }

                    is UsbAudioState.Ready -> {
                        Text(state.deviceName, style = MaterialTheme.typography.titleSmall)
                        Capabilities(state.capabilities)
                        NativeTest(nativeAvailable, probing, probeResult, onProbe)
                    }
                }
            }
        },
    )
}

@Composable
private fun Capabilities(caps: UsbAudioCapabilities) {
    val version = when (caps.version) {
        UacVersion.UAC1 -> "UAC 1.0"
        UacVersion.UAC2 -> "UAC 2.0"
        UacVersion.UNKNOWN -> "UAC ?"
    }
    val rate = caps.maxSampleRate.takeIf { it > 0 }
        ?.let { String.format(Locale.ROOT, "%.1f kHz", it / 1000f) } ?: "— (via clock UAC2)"
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Line("Classe", version)
        Line("Interfaces audio", caps.altSettings.size.toString())
        Line("Profondeur max", caps.maxBitDepth.takeIf { it > 0 }?.let { "$it bit" } ?: "—")
        Line("Fréquence max", rate)
        Line("DoP DSD64", if (caps.supportsDopDsd64) "oui" else "non détecté")
    }
}

@Composable
private fun NativeTest(
    nativeAvailable: Boolean,
    probing: Boolean,
    probeResult: UsbProbeResult?,
    onProbe: () -> Unit,
) {
    if (!nativeAvailable) {
        Text(
            "Moteur natif non compilé. Activez-le avec -PenableNativeUsb pour tester la sortie isochrone.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        return
    }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        OutlinedButton(onClick = onProbe, enabled = !probing) { Text("Tester la sortie native") }
        if (probing) {
            CircularProgressIndicator(
                Modifier.padding(start = 12.dp).size(18.dp),
                strokeWidth = 2.dp,
            )
        }
    }
    if (probeResult != null) {
        val color = if (probeResult.success) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.error
        Surface(
            color = color.copy(alpha = 0.12f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = probeResult.message,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = color,
                modifier = Modifier.padding(10.dp),
            )
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        Text(value, style = MaterialTheme.typography.labelMedium)
    }
}
