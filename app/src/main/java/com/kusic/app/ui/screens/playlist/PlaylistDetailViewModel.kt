package com.kusic.app.ui.screens.playlist
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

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
    val favoriteList: Boolean = false,
    val heartLoading: Boolean = false,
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

    private var favoriteList = false
    private var original = emptyList<Track>()
    private val undoEvents = kotlinx.coroutines.flow.MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val undo: kotlinx.coroutines.flow.SharedFlow<Long> = undoEvents

    private fun visibleTracks() = if (!favoriteList) original else {
        val hidden = container.favorites.hidden.value
        if (hidden.isEmpty()) original else original.filterNot { it.id in hidden }
    }

    private var playlistId: Long = 0L
    private var filterJob: Job? = null
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            container.favorites.hidden.collect {
                if (favoriteList) {
                    val rows = visibleTracks()
                    _state.update { it.copy(tracks = rows, displayedTracks = filterTracks(rows, it.query)) }
                }
            }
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
            favoriteList = meta?.favorites == true
            original = musicRepository.loadCachedPlaylistTracks(id)
            val cachedTracks = visibleTracks()
            _state.update {
                it.copy(
                    favoriteList = favoriteList,
                    name = if (meta?.favorites == true) "我喜欢的音乐" else meta?.name?.takeIf { n -> n.isNotBlank() } ?: name,
                    coverUrl = meta?.coverUrl.orEmpty(),
                    creatorName = meta?.creatorName.orEmpty(),
                    description = meta?.description.orEmpty(),
                    tracks = cachedTracks,
                    displayedTracks = filterTracks(cachedTracks, it.query),
                )
            }
            val fresh = musicRepository.refreshPlaylistTracks(id)
            if (fresh.isNotEmpty()) {
                val retained = if (favoriteList) original.withIndex().filter { it.value.id in container.favorites.hidden.value }
                    else emptyList()
                original = if (retained.isEmpty()) fresh else fresh.toMutableList().apply {
                    for ((pos, t) in retained) if (none { it.id == t.id }) add(pos.coerceAtMost(size), t)
                }
                val freshTracks = visibleTracks()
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
        playbackController.playFromRow(track, tracks, playlistId)
    }

    suspend fun startHeart(): Boolean {
        val ui = _state.value
        if (!favoriteList || ui.heartLoading || ui.tracks.isEmpty()) return false
        val seed = ui.tracks.firstOrNull { it.id == ui.currentTrackId } ?: ui.tracks.first()
        _state.update { it.copy(heartLoading=true,errorMessage=null) }
        try {
            val ok = playbackController.startHeart(seed.id,playlistId)
            if (!ok) _state.update { it.copy(errorMessage="心动推荐暂不可用，原队列未变") }
            return ok
        } finally { _state.update { it.copy(heartLoading=false) } }
    }

    fun playAll() {
        val tracks = _state.value.tracks
        val first = tracks.firstOrNull() ?: return
        playbackController.playTrack(first, tracks, playlistId)
    }

    fun restore(id: Long) {
        if (favoriteList && id in container.favorites.hidden.value && id !in container.favorites.ids.value) {
            container.favorites.toggle(id) { msg -> _state.update { it.copy(errorMessage = msg) } }
        }
    }

    fun toggleLike(track: Track) {
        val removing = favoriteList && track.id in container.favorites.ids.value
        container.favorites.toggle(track.id) { reason ->
            _state.update { it.copy(errorMessage = reason) }
        }
        if (removing) viewModelScope.launch {
            delay(200)
            if (track.id in container.favorites.hidden.value) undoEvents.emit(track.id)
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
