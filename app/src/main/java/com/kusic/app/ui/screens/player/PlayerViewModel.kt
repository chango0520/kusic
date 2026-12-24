package com.kusic.app.ui.screens.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import com.kusic.app.model.AudioQuality
import com.kusic.app.model.Track
import com.kusic.app.player.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val isLiked: Boolean = false,
    val message: String? = null,
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    private val playbackController = container.playbackController
    private val musicRepository = container.musicRepository
    private val authRepository = container.authRepository

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var likedSongIds: Set<Long> = emptySet()

    init {
        viewModelScope.launch {
            playbackController.state.collect { playback ->
                val trackId = playback.currentTrack?.id
                _state.update {
                    it.copy(
                        playback = playback,
                        isLiked = trackId != null && trackId in likedSongIds,
                    )
                }
            }
        }
        viewModelScope.launch {
            container.favorites.ids.collect {
                likedSongIds = it
                updateLikedFlag()
            }
        }
    }

    private fun updateLikedFlag() {
        val trackId = _state.value.playback.currentTrack?.id
        _state.update {
            it.copy(isLiked = trackId != null && trackId in likedSongIds)
        }
    }

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun playNext() = playbackController.playNext()

    fun playPrevious() = playbackController.playPrevious()

    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

    fun cyclePlayMode() = playbackController.cyclePlayMode()

    fun switchQuality(quality: AudioQuality) = playbackController.switchQuality(quality)

    fun toggleTranslation() = playbackController.toggleTranslation()

    fun selectTrack(track: Track) = playbackController.selectTrack(track)

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun clearError() = playbackController.clearError()

    fun toggleLike() {
        val track = _state.value.playback.currentTrack ?: return
        container.favorites.toggle(track.id) { reason ->
            _state.update { it.copy(message = reason) }
        }
    }
}
