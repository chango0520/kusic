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
            val cache = musicRepository.loadStartupCache()
            likedSongIds = cache.likedSongIds
            updateLikedFlag()
            val cachedUser = cache.user
            if (cachedUser != null && cachedUser.isLoggedIn) {
                val fresh = musicRepository.getLikedSongIds(cachedUser.userId)
                if (fresh.isNotEmpty()) {
                    likedSongIds = fresh
                    updateLikedFlag()
                    val latest = musicRepository.loadStartupCache()
                    musicRepository.saveStartupCache(latest.copy(likedSongIds = fresh))
                }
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

    fun toggleLike() {
        val track = _state.value.playback.currentTrack ?: return
        viewModelScope.launch {
            val user = authRepository.user.value ?: authRepository.refreshProfile()
            if (user == null) {
                _state.update { it.copy(message = "登录后才能收藏歌曲") }
                return@launch
            }
            val targetLiked = track.id !in likedSongIds
            val ok = musicRepository.toggleLikeSong(track.id, targetLiked)
            if (!ok) {
                _state.update { it.copy(message = "操作失败，请稍后重试") }
                return@launch
            }
            likedSongIds = if (targetLiked) likedSongIds + track.id else likedSongIds - track.id
            updateLikedFlag()
            val cache = musicRepository.loadStartupCache()
            musicRepository.saveStartupCache(cache.copy(likedSongIds = likedSongIds))
        }
    }
}
