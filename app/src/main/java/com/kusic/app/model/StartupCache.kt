package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
data class StartupCache(
    val user: UserProfile? = null,
    val userPlaylists: List<Playlist> = emptyList(),
    val discoverPlaylists: List<Playlist> = emptyList(),
    val likedSongIds: Set<Long> = emptySet(),
    val lastPlayedTrack: Track? = null,
    val lastQueue: List<Track> = emptyList(),
    val lastQueueSourceId: Long = 0L,
    val lastQueueSourceName: String = "",
)
