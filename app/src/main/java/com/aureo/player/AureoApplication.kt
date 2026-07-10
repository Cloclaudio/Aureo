package com.aureo.player

import android.app.Application
import com.aureo.player.playback.PlaybackConnection

/**
 * Holds the single [PlaybackConnection] for the whole process. The connection binds to
 * [com.aureo.player.playback.PlaybackService] and exposes the media controller to the UI.
 */
class AureoApplication : Application() {

    lateinit var playbackConnection: PlaybackConnection
        private set

    override fun onCreate() {
        super.onCreate()
        playbackConnection = PlaybackConnection(this)
        playbackConnection.connect()
    }
}
