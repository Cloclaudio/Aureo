package com.aureo.player

import android.app.Application
import com.aureo.player.playback.PlaybackConnection
import com.aureo.player.playback.bitperfect.BitPerfectController

/**
 * Process-wide singletons: the [PlaybackConnection] (binds to the playback service) and the
 * [BitPerfectController] (Phase 2 native bit-perfect state), both shared between the service and UI.
 */
class AureoApplication : Application() {

    lateinit var playbackConnection: PlaybackConnection
        private set

    lateinit var bitPerfectController: BitPerfectController
        private set

    override fun onCreate() {
        super.onCreate()
        bitPerfectController = BitPerfectController(this)
        playbackConnection = PlaybackConnection(this)
        playbackConnection.connect()
    }
}
