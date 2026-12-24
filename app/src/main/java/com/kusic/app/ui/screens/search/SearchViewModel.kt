package com.kusic.app.ui.screens.search
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import com.kusic.app.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val category: Category = Category.SONG,
    val page: CatalogPage = CatalogPage(),
    val loadingMore: Boolean = false,
    val history: List<String> = emptyList(),
    val suggestion: SearchSuggestion = SearchSuggestion(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val likedSongIds: Set<Long> = emptySet(),
    val currentTrackId: Long? = null,
    val isPlaying: Boolean = false,
    val errorMessage: String? = null,
)

class SearchViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    private val pages = mutableMapOf<Category, CatalogPage>()
    private val history = container.searchHistory
    private val playbackController = container.playbackController

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var suggestJob: Job? = null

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
        suggestJob?.cancel()
        pages.clear()
        val trimmed = query.trim()
        _state.update {
            it.copy(
                query = query,
                isSearching = false,
                hasSearched = false,
                loadingMore = false,
                page = CatalogPage(),
                suggestion = if (trimmed.isEmpty()) SearchSuggestion() else it.suggestion,
                errorMessage = null,
            )
        }
        if (trimmed.isEmpty()) return
        suggestJob = viewModelScope.launch {
            delay(220)
            val fresh = try {
                container.catalog.suggest(trimmed)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            ensureActive()
            if (state.value.query.trim() == trimmed && !state.value.hasSearched) {
                _state.update { it.copy(suggestion = fresh) }
            }
        }
    }

    fun search(keyword: String = state.value.query) {
        val word = keyword.trim()
        if (word.isEmpty()) return
        suggestJob?.cancel()
        pages.clear()
        history.submit(word)
        _state.update { it.copy(query = word, hasSearched = true, suggestion = SearchSuggestion()) }
        select(Category.SONG)
    }

    fun select(kind: Category, append: Boolean = false) {
        val word = state.value.query
        val cached = pages[kind]
        if (append && (cached?.next == null || state.value.loadingMore)) return
        searchJob?.cancel()
        _state.update { it.copy(category=kind, page=cached ?: CatalogPage(), errorMessage=null,
            isSearching=cached==null, loadingMore=append) }
        if (!append && cached!=null) return
        searchJob = viewModelScope.launch {
            try {
                val fresh = container.catalog.search(word,kind,cached?.next ?: 0)
                ensureActive()
                val merged = if (cached==null) fresh else {
                    val songs = (cached.songs + fresh.songs).distinctBy { it.id }
                    val cards = (cached.cards + fresh.cards).distinctBy { it.id }
                    CatalogPage(songs,cards,fresh.next?.takeIf { songs.size>cached.songs.size || cards.size>cached.cards.size })
                }
                pages[kind]=merged
                _state.update { it.copy(page=merged, isSearching=false, loadingMore=false) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_:Exception) { _state.update { it.copy(isSearching=false,loadingMore=false,errorMessage="加载失败，请重试") } }
        }
    }

    fun clearHistory() {
        history.clear()
    }

    fun removeHistory(word: String) = history.remove(word)

    fun playTrack(track: Track) {
        playbackController.playFromRow(track, _state.value.page.songs, 0L)
    }

    fun playSuggestedTrack(track: Track) {
        val list = _state.value.suggestion.songs.ifEmpty { listOf(track) }
        playbackController.playFromRow(track, list, 0L)
    }

    fun toggleLike(track: Track) {
        container.favorites.toggle(track.id) { reason ->
            _state.update { it.copy(errorMessage = reason) }
        }
    }
}
