package com.kusic.app.ui.screens.search
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import com.kusic.app.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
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
    private val history = container.searchHistory
    private val playbackController = container.playbackController

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            history.words.collect { words -> _state.update { it.copy(history = words) } }
        }
        viewModelScope.launch {
            container.favorites.ids.collect { ids -> _state.update { it.copy(likedSongIds = ids) } }
        }
        viewModelScope.launch {
            playbackController.state
                .map { it.currentTrack?.id to it.isPlaying }
                .distinctUntilChanged()
                .collect { (id, playing) ->
                    _state.update { it.copy(currentTrackId = id, isPlaying = playing) }
                }
        }
    }

    fun onQueryChange(query: String) {
        searchJob?.cancel()
        _state.update { it.copy(query = query, isSearching = false, hasSearched = false,
            results = emptyList(), errorMessage = null) }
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
            )
        }
        searchJob?.cancel()
        history.submit(query)
        searchJob = viewModelScope.launch {
            val results = musicRepository.searchSongs(query)
            ensureActive()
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
        history.clear()
    }

    fun removeHistory(word: String) = history.remove(word)

    fun playTrack(track: Track) {
        playbackController.playFromRow(track, _state.value.results, 0L)
    }

    fun toggleLike(track: Track) {
        container.favorites.toggle(track.id) { reason ->
            _state.update { it.copy(errorMessage = reason) }
        }
    }
}
