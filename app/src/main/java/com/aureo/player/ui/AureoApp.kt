package com.aureo.player.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aureo.player.AureoApplication
import com.aureo.player.BuildConfig
import com.aureo.player.R
import com.aureo.player.data.AppPreferences
import com.aureo.player.data.RootConfig
import com.aureo.player.playback.PlaybackConnection
import com.aureo.player.ui.usb.UsbActions
import com.aureo.player.ui.usb.UsbUiState
import kotlinx.coroutines.launch

@Composable
fun AureoApp(connection: PlaybackConnection) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val scope = rememberCoroutineScope()
    val controller by connection.controller.collectAsStateWithLifecycle()

    val application = remember(context) { context.applicationContext as AureoApplication }
    val bitPerfectStatus by application.bitPerfectController.status.collectAsStateWithLifecycle()
    val usbState by application.usbAudioManager.state.collectAsStateWithLifecycle()
    val outputRoute by application.outputRoute.collectAsStateWithLifecycle()
    val usbActions = remember(application) {
        UsbActions(
            onSetRoute = application::setOutputRoute,
            onRequestPermission = { application.usbAudioManager.requestPermission() },
        )
    }
    LaunchedEffect(Unit) { application.usbAudioManager.refresh() }

    // Ask for the notification permission so the playback notification is visible (Android 13+).
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var loaded by remember { mutableStateOf(false) }
    var root by remember { mutableStateOf<RootConfig?>(null) }
    LaunchedEffect(prefs) {
        prefs.root.collect {
            root = it
            loaded = true
        }
    }

    val currentRoot = root
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            !loaded -> Box(Modifier.fillMaxSize())
            currentRoot == null -> SetupScreen(
                onPickTree = { uri ->
                    context.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    scope.launch { prefs.setRoot(uri, direct = false) }
                },
                onUseDirectRoot = {
                    val storage = Environment.getExternalStorageDirectory()
                    scope.launch { prefs.setRoot(Uri.fromFile(storage), direct = true) }
                },
            )
            else -> MainScreen(
                root = currentRoot,
                controller = controller,
                bitPerfectStatus = bitPerfectStatus,
                usb = UsbUiState(
                    state = usbState,
                    nativeAvailable = application.usbAudioEngine.nativeAvailable,
                    route = outputRoute,
                ),
                usbActions = usbActions,
                equalizer = application.equalizerController,
                onChangeRoot = { scope.launch { prefs.clearRoot() } },
            )
        }
    }
}

@Composable
private fun SetupScreen(
    onPickTree: (Uri) -> Unit,
    onUseDirectRoot: () -> Unit,
) {
    val context = LocalContext.current

    val treePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) onPickTree(uri) }

    val manageStorageSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            onUseDirectRoot()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.height(56.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.setup_tagline),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { treePicker.launch(null) },
            modifier = Modifier.widthIn(min = 220.dp),
        ) {
            Text(stringResource(R.string.setup_pick_folder))
        }
        // Direct file browsing needs MANAGE_EXTERNAL_STORAGE — absent from the "play" flavor.
        if (BuildConfig.ALLOW_ALL_FILES_ACCESS) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        if (Environment.isExternalStorageManager()) {
                            onUseDirectRoot()
                        } else {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:" + context.packageName),
                            )
                            manageStorageSettings.launch(intent)
                        }
                    }
                },
                modifier = Modifier.widthIn(min = 220.dp),
            ) {
                Text(stringResource(R.string.setup_all_files_access))
            }
        }
    }
}
