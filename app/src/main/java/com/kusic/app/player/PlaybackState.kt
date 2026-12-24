package com.kusic.app.player

import com.kusic.app.model.AudioQuality
import com.kusic.app.model.LyricLine
import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track

data class PlaybackState(
    val currentTrack: Track? = null,
    val heartMode: Boolean = false,
    val fmMode: Boolean = false,
    val adjacentArtwork: List<String> = emptyList(),
    val queue: List<Track> = emptyList(),
    val pendingPlay: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    val targetQuality: AudioQuality = AudioQuality.EXHIGH,
    val actualQuality: AudioQuality? = null,
    val trialEndSec: Int? = null,
    val loadingLyrics: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
    val showTranslation: Boolean = true,
    val errorMessage: String? = null,
)
