package com.kusic.app.ui.screens.home
import com.kusic.app.model.CatalogCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kusic.app.KusicApp
import com.kusic.app.model.Playlist
import com.kusic.app.model.UserProfile
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val albums: List<CatalogCard> = emptyList(),
    val nextAlbum: Int? = null,
    val albumsLoading: Boolean = false,
    val albumsFailed: Boolean = false,
    val user: UserProfile? = null,
    val myPlaylists: List<Playlist> = emptyList(),
    val discoverPlaylists: List<Playlist> = emptyList(),
    val isLoading: Boolean = false,
    val fmLoading: Boolean = false,
    val errorMessage: String? = null,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    val recent = container.recent.songs
    fun clearRecent() = container.recent.clear()
    fun playRecent(track: com.kusic.app.model.Track) {
        container.playbackController.playFromRow(track, recent.value, 0L)
    }
    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }
    suspend fun startFm(): Boolean {
        if (_state.value.fmLoading) return false
        _state.update { it.copy(fmLoading = true, errorMessage = null) }
        return try {
            val ok = container.playbackController.startFm()
            if (!ok) _state.update { it.copy(errorMessage = "私人 FM 暂不可用，请稍后重试") }
            ok
        } finally {
            _state.update { it.copy(fmLoading = false) }
        }
    }
    val favoriteCount = container.favorites.total
    private val authRepository = container.authRepository
    private val musicRepository = container.musicRepository

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var albumJob: Job? = null
    private var refreshJob: Job? = null
    private var initialized = false

    fun loadAlbums(reset: Boolean = false) {
        val uid = authRepository.user.value?.userId ?: return
        if (!reset && albumJob?.isActive == true) return
        val offset = if (reset) 0 else state.value.nextAlbum ?: return
        albumJob?.cancel()
        albumJob = viewModelScope.launch {
            _state.update { it.copy(albumsLoading=true, albumsFailed=false) }
            try {
                val page = container.catalog.collected(offset)
                ensureActive()
                if (authRepository.user.value?.userId != uid) return@launch
                _state.update {
                    val previous = if (reset) emptyList() else it.albums
                    val all = (previous + page.cards).distinctBy { card -> card.id }
                    it.copy(albums=all, albumsLoading=false,
                        nextAlbum=page.next?.takeIf { all.size>previous.size })
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_:Exception) { _state.update { it.copy(albumsFailed=true, albumsLoading=false) } }
        }
    }

    init {
        viewModelScope.launch {
            authRepository.user.collect { user ->
                if (user?.userId != state.value.user?.userId) {
                    albumJob?.cancel()
                    initialized = false
                    _state.update { HomeUiState(user=user, discoverPlaylists=it.discoverPlaylists) }
                } else _state.update { it.copy(user = user) }
            }
        }
    }

    fun onVisible() {
        if (!initialized && refreshJob?.isActive != true) loadAndRefresh()
    }

    fun loadAndRefresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val cache = musicRepository.loadStartupCache()
            val sameUser = authRepository.user.value?.userId == cache.user?.userId
            if (sameUser) container.favorites.bind(cache.user?.userId, cache.likedSongIds)
            _state.update {
                it.copy(
                    user = authRepository.user.value,
                    myPlaylists = if (sameUser) cache.userPlaylists else emptyList(),
                    discoverPlaylists = cache.discoverPlaylists,
                )
            }
            refresh()
            initialized = true
        }
    }

    fun logout() {
        refreshJob?.cancel()
        albumJob?.cancel()
        viewModelScope.launch {
            container.favorites.bind(null, emptySet())
            authRepository.logout()
            _state.update {
                it.copy(
                    user = null,
                    myPlaylists = emptyList(),
                )
            }
            val latest = musicRepository.loadStartupCache()
            musicRepository.saveStartupCache(
                latest.copy(
                    user = null,
                    userPlaylists = emptyList(),
                    likedSongIds = emptySet(),
                )
            )
        }
    }

    private suspend fun refresh() = coroutineScope {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        val user = authRepository.refreshProfile()
        if (user != null) {
            val stored = musicRepository.loadStartupCache()
            container.favorites.bind(user.userId, if (stored.user?.userId == user.userId) stored.likedSongIds else emptySet())
        } else container.favorites.bind(null, emptySet())
        val discoverDeferred = async { musicRepository.getPersonalizedPlaylists(12) }
        val likedDeferred = if (user != null) {
            async { container.favorites.refresh(user.userId) }
        } else {
            null
        }
        val myPlaylists = if (user != null) {
            musicRepository.getUserPlaylists(user.userId)
        } else {
            emptyList()
        }
        val discover = discoverDeferred.await()
        likedDeferred?.await()
        val latest = musicRepository.loadStartupCache()
        val discoverToUse = discover.ifEmpty { latest.discoverPlaylists }
        _state.update {
            it.copy(
                user = user,
                myPlaylists = myPlaylists,
                discoverPlaylists = discoverToUse,
                isLoading = false,
                errorMessage = if (discover.isEmpty() && myPlaylists.isEmpty()) {
                    "加载失败，请检查网络"
                } else {
                    null
                },
            )
        }
        // Publish the liked-playlist anchor before albums, never insert it ahead of a visible album.
        if (user != null && authRepository.user.value?.userId == user.userId) loadAlbums(reset = true)
        musicRepository.saveStartupCache(
            latest.copy(
                user = user,
                userPlaylists = myPlaylists,
                discoverPlaylists = discoverToUse,
                likedSongIds = container.favorites.snapshot(),
            )
        )
    }
}
