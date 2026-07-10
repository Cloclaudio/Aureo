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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aureo.player.playback.OutputRoute
import com.aureo.player.usb.UacVersion
import com.aureo.player.usb.UsbAudioCapabilities
import com.aureo.player.usb.UsbAudioState
import com.aureo.player.usb.UsbProbeResult
import java.util.Locale

@Composable
fun UsbOutputDialog(
    state: UsbAudioState,
    nativeAvailable: Boolean,
    route: OutputRoute,
    probing: Boolean,
    probeResult: UsbProbeResult?,
    onSetRoute: (OutputRoute) -> Unit,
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
                RouteSelector(route, nativeAvailable, onSetRoute)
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
private fun RouteSelector(
    route: OutputRoute,
    nativeAvailable: Boolean,
    onSetRoute: (OutputRoute) -> Unit,
) {
    Column {
        RouteOption(
            selected = route == OutputRoute.AUTO,
            title = "Auto (Android / bit-perfect)",
            enabled = true,
            onClick = { onSetRoute(OutputRoute.AUTO) },
        )
        RouteOption(
            selected = route == OutputRoute.USB_NATIVE,
            title = "USB natif (driver isochrone)",
            enabled = nativeAvailable,
            onClick = { onSetRoute(OutputRoute.USB_NATIVE) },
        )
    }
}

@Composable
private fun RouteOption(
    selected: Boolean,
    title: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        Text(value, style = MaterialTheme.typography.labelMedium)
    }
}
