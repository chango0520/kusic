package com.kusic.app.player
import android.app.PendingIntent
import android.content.Intent
import com.kusic.app.MainActivity

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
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
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true) // 拔出耳机自动暂停
            .build()

        val forwardingPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                if (!hasControllerQueue()) return base
                return Player.Commands.Builder()
                    .addAll(base)
                    .addAll(
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    )
                    .build()
            }

            override fun hasNextMediaItem(): Boolean = hasControllerQueue()

            override fun hasPreviousMediaItem(): Boolean = hasControllerQueue()

            override fun seekToNext() {
                if (!playNextFromController()) {
                    super.seekToNext()
                }
            }

            override fun seekToNextMediaItem() {
                if (!playNextFromController()) {
                    super.seekToNextMediaItem()
                }
            }

            override fun seekToPrevious() {
                if (!playPreviousFromController()) {
                    super.seekToPrevious()
                }
            }

            override fun seekToPreviousMediaItem() {
                if (!playPreviousFromController()) {
                    super.seekToPreviousMediaItem()
                }
            }
        }

        val openPlayer = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_PLAYER
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setSessionActivity(openPlayer)
            .build()
    }

    private fun controllerOrNull(): PlaybackController? =
        (application as? KusicApp)?.container?.playbackController

    private fun hasControllerQueue(): Boolean =
        controllerOrNull()?.state?.value?.queue?.isNotEmpty() == true

    private fun playNextFromController(): Boolean {
        val controller = controllerOrNull() ?: return false
        controller.playNext()
        return true
    }

    private fun playPreviousFromController(): Boolean {
        val controller = controllerOrNull() ?: return false
        controller.playPrevious()
        return true
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        controllerOrNull()?.finishListening()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
