package com.kusic.app.player

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.kusic.app.KusicApp

@UnstableApi
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true) // 拔出耳机自动暂停
            .build()

        val forwardingPlayer = object : ForwardingPlayer(player) {
            override fun hasNextMediaItem(): Boolean {
                return controllerOrNull()?.state?.value?.queue?.isNotEmpty() == true
            }

            override fun hasPreviousMediaItem(): Boolean {
                return controllerOrNull()?.state?.value?.queue?.isNotEmpty() == true
            }

            override fun seekToNext() {
                val controller = controllerOrNull()
                if (controller != null) {
                    controller.playNext()
                } else {
                    super.seekToNext()
                }
            }

            override fun seekToPrevious() {
                val controller = controllerOrNull()
                if (controller != null) {
                    controller.playPrevious()
                } else {
                    super.seekToPrevious()
                }
            }
        }

        mediaSession = MediaSession.Builder(this, forwardingPlayer).build()
    }

    private fun controllerOrNull(): PlaybackController? =
        (application as? KusicApp)?.container?.playbackController

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
