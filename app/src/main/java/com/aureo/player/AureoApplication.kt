package com.aureo.player

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import com.aureo.player.data.AppPreferences
import com.aureo.player.playback.OutputRoute
import com.aureo.player.playback.PlaybackConnection
import com.aureo.player.playback.bitperfect.BitPerfectController
import com.aureo.player.playback.eq.EqualizerController
import com.aureo.player.usb.UsbAudioEngine
import com.aureo.player.usb.UsbAudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-wide singletons shared between the playback service and the UI:
 * the [PlaybackConnection], the [BitPerfectController] (Phase 2) and the USB audio
 * layer (Phase 3 step 2: discovery + native engine).
 */
class AureoApplication : Application() {

    lateinit var playbackConnection: PlaybackConnection
        private set

    lateinit var bitPerfectController: BitPerfectController
        private set

    lateinit var usbAudioManager: UsbAudioManager
        private set

    lateinit var usbAudioEngine: UsbAudioEngine
        private set

    lateinit var equalizerController: EqualizerController
        private set

    /** Single [AppPreferences] instance for the whole process — inject, don't re-create. */
    lateinit var preferences: AppPreferences
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _outputRoute = MutableStateFlow(OutputRoute.AUTO)
    /** Currently selected output route, read synchronously by the audio sink. */
    val outputRoute: StateFlow<OutputRoute> = _outputRoute.asStateFlow()

    fun setOutputRoute(route: OutputRoute) {
        appScope.launch { preferences.setOutputRoute(route) }
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED,
                -> usbAudioManager.refresh()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        bitPerfectController = BitPerfectController(this)
        equalizerController = EqualizerController(preferences)
        usbAudioManager = UsbAudioManager(this)
        usbAudioEngine = UsbAudioEngine(usbAudioManager)
        registerUsbReceiver()
        usbAudioManager.refresh()

        appScope.launch { preferences.outputRoute.collect { _outputRoute.value = it } }

        playbackConnection = PlaybackConnection(this)
        playbackConnection.connect()
    }

    private fun registerUsbReceiver() {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(usbReceiver, filter)
        }
    }
}
