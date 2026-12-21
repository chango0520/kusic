package com.kusic.app.ui.screens.home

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
    val user: UserProfile? = null,
    val myPlaylists: List<Playlist> = emptyList(),
    val discoverPlaylists: List<Playlist> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as KusicApp).container
    val favoriteCount = container.favorites.total
    private val authRepository = container.authRepository
    private val musicRepository = container.musicRepository

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.user.collect { user ->
                _state.update { it.copy(user = user) }
            }
        }
    }

    fun loadAndRefresh() {
        viewModelScope.launch {
            val cache = musicRepository.loadStartupCache()
            container.favorites.bind(cache.user?.userId, cache.likedSongIds)
            _state.update {
                it.copy(
                    user = cache.user,
                    myPlaylists = cache.userPlaylists,
                    discoverPlaylists = cache.discoverPlaylists,
                )
            }
            refresh()
        }
    }

    fun logout() {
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
        container.favorites.bind(user?.userId, emptySet())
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
