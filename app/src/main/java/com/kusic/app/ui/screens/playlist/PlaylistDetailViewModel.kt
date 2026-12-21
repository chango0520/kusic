package com.kusic.app.ui.screens.playlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import com.kusic.app.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaylistDetailUiState(
    val name: String = "",
    val coverUrl: String = "",
    val creatorName: String = "",
    val description: String = "",
    val tracks: List<Track> = emptyList(),
    val displayedTracks: List<Track> = emptyList(),
    val query: String = "",
    val likedSongIds: Set<Long> = emptySet(),
    val currentTrackId: Long? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

class PlaylistDetailViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    private val musicRepository = container.musicRepository
    private val authRepository = container.authRepository
    private val playbackController = container.playbackController

    private val _state = MutableStateFlow(PlaylistDetailUiState())
    val state: StateFlow<PlaylistDetailUiState> = _state.asStateFlow()

    private var playlistId: Long = 0L
    private var filterJob: Job? = null
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            container.favorites.ids.collect { ids -> _state.update { it.copy(likedSongIds = ids) } }
        }
        viewModelScope.launch {
            playbackController.state.collect { playback ->
                _state.update {
                    it.copy(
                        currentTrackId = playback.currentTrack?.id,
                        isPlaying = playback.isPlaying,
                    )
                }
            }
        }
    }

    fun load(id: Long, name: String) {
        playlistId = id
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    name = name,
                    isLoading = true,
                    errorMessage = null,
                )
            }
            val cache = musicRepository.loadStartupCache()
            val meta = (cache.userPlaylists + cache.discoverPlaylists)
                .firstOrNull { it.id == id }
            val cachedTracks = musicRepository.loadCachedPlaylistTracks(id)
            _state.update {
                it.copy(
                    name = if (meta?.favorites == true) "我喜欢的音乐" else meta?.name?.takeIf { n -> n.isNotBlank() } ?: name,
                    coverUrl = meta?.coverUrl.orEmpty(),
                    creatorName = meta?.creatorName.orEmpty(),
                    description = meta?.description.orEmpty(),
                    tracks = cachedTracks,
                    displayedTracks = filterTracks(cachedTracks, it.query),
                )
            }
            val freshTracks = musicRepository.refreshPlaylistTracks(id)
            if (freshTracks.isNotEmpty()) {
                _state.update {
                    it.copy(
                        tracks = freshTracks,
                        displayedTracks = filterTracks(freshTracks, it.query),
                        isLoading = false,
                        errorMessage = null,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (cachedTracks.isEmpty()) {
                            "歌单加载失败，请检查网络"
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            delay(150)
            _state.update {
                it.copy(displayedTracks = filterTracks(it.tracks, it.query))
            }
        }
    }

    fun playTrack(track: Track) {
        val tracks = _state.value.tracks.ifEmpty { listOf(track) }
        playbackController.playTrack(track, tracks, playlistId)
    }

    fun playAll() {
        val tracks = _state.value.tracks
        val first = tracks.firstOrNull() ?: return
        playbackController.playTrack(first, tracks, playlistId)
    }

    fun toggleLike(track: Track) {
        container.favorites.toggle(track.id) { reason ->
            _state.update { it.copy(errorMessage = reason) }
        }
    }

    private fun filterTracks(tracks: List<Track>, query: String): List<Track> {
        val q = query.trim()
        if (q.isEmpty()) return tracks
        return tracks.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.artists.contains(q, ignoreCase = true)
        }
    }
}
