package com.kusic.app.data

import com.kusic.app.core.network.NeteaseApiClient
import com.kusic.app.core.network.ResolvedSongUrl
import com.kusic.app.core.network.SongUrlResult
import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.model.AudioQuality
import com.kusic.app.model.LyricLine
import com.kusic.app.model.Playlist
import com.kusic.app.model.StartupCache
import com.kusic.app.model.Track

class MusicRepository(
    private val api: NeteaseApiClient,
    private val localStorage: LocalStorage,
) {
    suspend fun loadStartupCache(): StartupCache = localStorage.loadStartupCache()

    suspend fun saveStartupCache(cache: StartupCache, currentIndex: Int? = null) {
        localStorage.saveStartupCache(cache, currentIndex)
    }

    suspend fun getUserPlaylists(uid: Long): List<Playlist> = api.getUserPlaylists(uid)

    suspend fun getPersonalizedPlaylists(limit: Int = 12): List<Playlist> =
        api.getPersonalizedPlaylists(limit)

    suspend fun loadCachedPlaylistTracks(playlistId: Long): List<Track> =
        localStorage.loadPlaylistTracks(playlistId)

    suspend fun refreshPlaylistTracks(playlistId: Long): List<Track> {
        val tracks = api.getPlaylistTracks(playlistId)
        if (tracks.isNotEmpty()) {
            localStorage.savePlaylistTracks(playlistId, tracks)
        }
        return tracks
    }

    suspend fun getLikedSongIds(uid: Long): Set<Long> = api.getLikedSongIds(uid)

    suspend fun toggleLikeSong(trackId: Long, like: Boolean): Boolean =
        api.toggleLikeSong(trackId, like)

    suspend fun searchSongs(keyword: String, limit: Int = 30): List<Track> =
        api.searchSongs(keyword, limit)

    suspend fun getLyrics(songId: Long): List<LyricLine> = api.getLyrics(songId)

    fun expireUrl(id: Long, quality: AudioQuality) = api.invalidateSongUrl(id, quality)

    suspend fun resolveSongUrl(songId: Long, quality: AudioQuality): ResolvedSongUrl? =
        api.getSongUrl(songId, quality)

    suspend fun resolveSongUrlDetailed(songId: Long, quality: AudioQuality): SongUrlResult =
        api.getSongUrlDetailed(songId, quality)
}
