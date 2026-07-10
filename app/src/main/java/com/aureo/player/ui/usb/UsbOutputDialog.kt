package com.aureo.player.ui.usb

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aureo.player.R
import com.aureo.player.playback.OutputRoute
import com.aureo.player.usb.UacVersion
import com.aureo.player.usb.UsbAudioCapabilities
import com.aureo.player.usb.UsbAudioState
import java.util.Locale

@Composable
fun UsbOutputDialog(
    usb: UsbUiState,
    probe: UsbProbeUiState,
    actions: UsbActions,
    onProbe: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
        icon = { Icon(Icons.Filled.Usb, contentDescription = null) },
        title = { Text(stringResource(R.string.action_usb_output)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RouteSelector(usb.route, usb.nativeAvailable, actions.onSetRoute)
                when (val state = usb.state) {
                    is UsbAudioState.NoDevice ->
                        Text(stringResource(R.string.usb_no_device))

                    is UsbAudioState.PermissionRequired -> {
                        Text(stringResource(R.string.usb_detected, state.deviceName))
                        OutlinedButton(onClick = actions.onRequestPermission) {
                            Text(stringResource(R.string.usb_grant_access))
                        }
                    }

                    is UsbAudioState.Ready -> {
                        Text(state.deviceName, style = MaterialTheme.typography.titleSmall)
                        Capabilities(state.capabilities)
                        NativeTest(usb.nativeAvailable, probe, onProbe)
                    }
                }
            }
        },
    )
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
            title = stringResource(R.string.route_auto),
            enabled = true,
            onClick = { onSetRoute(OutputRoute.AUTO) },
        )
        RouteOption(
            selected = route == OutputRoute.USB_NATIVE,
            title = stringResource(R.string.route_usb_native),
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
private fun Capabilities(caps: UsbAudioCapabilities) {
    val version = when (caps.version) {
        UacVersion.UAC1 -> "UAC 1.0"
        UacVersion.UAC2 -> "UAC 2.0"
        UacVersion.UNKNOWN -> "UAC ?"
    }
    val rate = caps.maxSampleRate.takeIf { it > 0 }
        ?.let { String.format(Locale.ROOT, "%.1f kHz", it / 1000f) }
        ?: stringResource(R.string.usb_rate_via_clock)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Line(stringResource(R.string.usb_class), version)
        Line(stringResource(R.string.usb_interfaces), caps.altSettings.size.toString())
        Line(stringResource(R.string.usb_max_depth), caps.maxBitDepth.takeIf { it > 0 }?.let { "$it bit" } ?: "—")
        Line(stringResource(R.string.usb_max_rate), rate)
        Line(
            stringResource(R.string.usb_dop_dsd64),
            stringResource(if (caps.supportsDopDsd64) R.string.usb_yes else R.string.usb_not_detected),
        )
    }
}

@Composable
private fun NativeTest(
    nativeAvailable: Boolean,
    probe: UsbProbeUiState,
    onProbe: () -> Unit,
) {
    if (!nativeAvailable) {
        Text(
            stringResource(R.string.usb_native_missing),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onProbe, enabled = !probe.probing) {
            Text(stringResource(R.string.usb_test_native))
        }
        if (probe.probing) {
            CircularProgressIndicator(
                Modifier.padding(start = 12.dp).size(18.dp),
                strokeWidth = 2.dp,
            )
        }
    }
    val result = probe.result
    if (result != null) {
        val color = if (result.success) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.error
        Surface(
            color = color.copy(alpha = 0.12f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = result.message,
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
