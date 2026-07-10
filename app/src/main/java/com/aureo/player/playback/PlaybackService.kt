package com.aureo.player.playback

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Process
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.aureo.player.AureoApplication
import com.aureo.player.dsd.DsdExtractorsFactory
import com.aureo.player.playback.bitperfect.BitPerfectRenderersFactory

/**
 * Background playback service. Owns the ExoPlayer + MediaSession and drives the media-style
 * notification, lockscreen controls, audio focus and "becoming noisy" handling via Media3 defaults.
 *
 * The renderers factory installs the Phase 2 bit-perfect audio sink; on Android 14+ with a USB DAC,
 * media is routed to the DAC and played at the file's native sample rate (no Android SRC). Everything
 * degrades silently to standard output when bit-perfect is unavailable.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val app = application as AureoApplication
        val renderersFactory = BitPerfectRenderersFactory(
            this,
            app.bitPerfectController,
            app.usbAudioEngine,
        ) { app.outputRoute.value }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, DsdExtractorsFactory()))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        // Stable audio session id so the equalizer effect can bind to it.
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sessionId = audioManager.generateAudioSessionId()
        player.setAudioSessionId(sessionId)
        app.equalizerController.attach(sessionId)

        app.bitPerfectController.attach { device -> player.setPreferredAudioDevice(device) }
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(TrustedControllerCallback())
            .build()
    }

    /**
     * Media3's default accepts every controller, letting any installed app pilot playback. Restrict
     * connections to the surfaces a music player actually serves: this app, the system (lockscreen,
     * Bluetooth AVRCP, media notification) and Android Auto / Automotive.
     */
    private inner class TrustedControllerCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val trusted = controller.packageName == packageName ||
                controller.uid == Process.myUid() ||
                controller.uid == Process.SYSTEM_UID ||
                session.isMediaNotificationController(controller) ||
                session.isAutomotiveController(controller) ||
                session.isAutoCompanionController(controller)
            if (!trusted) {
                Log.w(TAG, "Rejected MediaSession connection from ${controller.packageName} (uid ${controller.uid})")
                return MediaSession.ConnectionResult.reject()
            }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        // These are Application-scoped singletons: only detach what this service attached in
        // onCreate — both stay re-attachable for the next service instance.
        (application as AureoApplication).run {
            bitPerfectController.release()
            equalizerController.detach()
        }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private companion object {
        const val TAG = "AureoSession"
    }
}
