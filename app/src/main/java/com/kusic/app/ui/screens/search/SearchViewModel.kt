package com.kusic.app.ui.screens.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import com.kusic.app.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val results: List<Track> = emptyList(),
    val history: List<String> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val likedSongIds: Set<Long> = emptySet(),
    val currentTrackId: Long? = null,
    val isPlaying: Boolean = false,
    val errorMessage: String? = null,
)

class SearchViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    private val musicRepository = container.musicRepository
    private val authRepository = container.authRepository
    private val playbackController = container.playbackController

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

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

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
    }

    fun search(keyword: String = _state.value.query) {
        val query = keyword.trim()
        if (query.isEmpty()) return
        _state.update {
            it.copy(
                query = query,
                isSearching = true,
                hasSearched = true,
                errorMessage = null,
                history = (listOf(query) + it.history.filter { old -> old != query }).take(10),
            )
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val results = musicRepository.searchSongs(query)
            _state.update {
                it.copy(
                    results = results,
                    isSearching = false,
                    errorMessage = if (results.isEmpty()) "未找到相关歌曲" else null,
                )
            }
        }
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
    }

    fun playTrack(track: Track) {
        playbackController.playTrack(track, _state.value.results, 0L)
    }

    fun toggleLike(track: Track) {
        container.favorites.toggle(track.id) { reason ->
            _state.update { it.copy(errorMessage = reason) }
        }
    }
}
