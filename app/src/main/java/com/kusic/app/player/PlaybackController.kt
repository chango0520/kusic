package com.kusic.app.player
import kotlinx.coroutines.ensureActive

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.data.AuthRepository
import com.kusic.app.data.MusicRepository
import com.kusic.app.model.AudioQuality
import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlin.math.abs

@UnstableApi
class PlaybackController(
    context: Context,
    private val musicRepository: MusicRepository,
    private val authRepository: AuthRepository,
    private val localStorage: LocalStorage,
) {
    private val appContext = context.applicationContext
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queueManager = QueueManager()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val controllerDeferred = CompletableDeferred<MediaController?>()
    private var controller: MediaController? = null

    private var playJob: Job? = null
    private var currentSourceId: Long = 0L
    private var clock = ListeningClock()
    private var reportSerial = 0L
    private val lastReport = MutableStateFlow("本次启动后暂无上报")
    val reportStatus = lastReport.asStateFlow()
    private var owner: Long? = null
    private var prefetchTriggeredForTrack: Boolean = false
    private var pendingSeekTargetMs: Long? = null
    private var seekHoldUntil: Long = 0L

    private var resolving = false
    private var qualityRevision = 0L
    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!resolving) _state.update { it.copy(pendingPlay = playWhenReady) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            sampleListening(isPlaying && !resolving)
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> {
                    val duration = controller?.duration?.takeIf { it > 0L }
                        ?: _state.value.durationMs
                    _state.update { it.copy(isBuffering = false, durationMs = duration) }
                }
                Player.STATE_ENDED -> {
                    _state.update { it.copy(isPlaying = false) }
                    onTrackEnded()
                }
            }
        }
    }

    init {
        mainScope.launch { connectController() }
        mainScope.launch { restoreFromStartupCache() }
        mainScope.launch { tickLoop() }
    }

    private suspend fun connectController() {
        val connected = runCatching {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, PlaybackService::class.java),
            )
            val future = MediaController.Builder(appContext, token).buildAsync()
            future.await()
        }.getOrNull()
        controller = connected
        connected?.addListener(playerListener)
        controllerDeferred.complete(connected)
    }

    private suspend fun restoreFromStartupCache() {
        val settings = localStorage.loadSettings()
        val cache = musicRepository.loadStartupCache()
        _state.update {
            it.copy(
                playMode = settings.playMode,
                targetQuality = settings.quality,
                showTranslation = settings.showLyricsTranslation,
            )
        }
        val lastTrack = cache.lastPlayedTrack ?: cache.lastQueue.firstOrNull() ?: return
        val queue = cache.lastQueue.ifEmpty { listOf(lastTrack) }
        queueManager.setQueue(queue, lastTrack.id, settings.playMode)
        currentSourceId = cache.lastQueueSourceId
        _state.update {
            it.copy(
                currentTrack = lastTrack,
                queue = queueManager.queue(),
                adjacentArtwork = queueManager.adjacentArtwork(),
                positionMs = 0L,
                durationMs = lastTrack.durationMs,
                isPlaying = false,
                isBuffering = false,
                trialEndSec = null,
            )
        }
        loadLyrics(lastTrack)
    }

    private fun loadLyrics(track: Track) {
        _state.update { it.copy(loadingLyrics = true) }
        mainScope.launch {
            val lyrics = musicRepository.getLyrics(track.id)
            _state.update {
                if (it.currentTrack?.id == track.id) it.copy(lyrics = lyrics, loadingLyrics = false) else it
            }
        }
    }

    // A row tap on the active song must not replace its queue or seek to zero.
    fun playFromRow(track: Track, tracks: List<Track>, sourceId: Long) {
        val current = _state.value
        if (current.currentTrack?.id != track.id) {
            playTrack(track, tracks, sourceId)
        } else if (!current.isPlaying && !current.pendingPlay) {
            togglePlayPause()
        }
    }

    fun playTrack(track: Track, queue: List<Track> = emptyList(), sourceId: Long = 0L) {
        playJob?.cancel()
        playJob = mainScope.launch {
            val mode = _state.value.playMode
            if (queue.isNotEmpty()) {
                queueManager.setQueue(queue, track.id, mode)
            } else if (queueManager.queue().none { it.id == track.id }) {
                queueManager.setQueue(listOf(track), track.id, mode)
            }
            startPlayback(track, sourceId)
        }
    }

    fun playNext() {
        playJob?.cancel()
        playJob = mainScope.launch {
            val next = queueManager.moveToNext(manual = true) ?: return@launch
            startPlayback(next)
        }
    }

    fun playPrevious() {
        playJob?.cancel()
        playJob = mainScope.launch {
            val previous = queueManager.moveToPrevious() ?: return@launch
            startPlayback(previous)
        }
    }

    fun selectTrack(track: Track) {
        playJob?.cancel()
        playJob = mainScope.launch {
            val selected = queueManager.moveToTrack(track.id) ?: run {
                queueManager.setQueue(listOf(track), track.id, _state.value.playMode)
                track
            }
            startPlayback(selected)
        }
    }

    private suspend fun startPlayback(track: Track, sourceId: Long = currentSourceId) {
        sampleListening(false)
        currentSourceId = sourceId
        resolving = true
        qualityRevision++
        controller?.pause()
        clock = ListeningClock()
        prefetchTriggeredForTrack = false
        pendingSeekTargetMs = null

        _state.update {
            it.copy(
                pendingPlay = true,
                currentTrack = track,
                queue = queueManager.queue(),
                adjacentArtwork = queueManager.adjacentArtwork(),
                isBuffering = true,
                isPlaying = false,
                positionMs = 0L,
                durationMs = track.durationMs,
                actualQuality = null,
                trialEndSec = null,
                lyrics = emptyList(),
                errorMessage = null,
            )
        }
        loadLyrics(track)

        val quality = _state.value.targetQuality
        val resolved = musicRepository.resolveSongUrl(track.id, quality)

        val player = controllerDeferred.await()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        resolving = false
        if (player == null) {
            _state.update {
                it.copy(
                    isBuffering = false, pendingPlay = false,
                    errorMessage = "播放器未连接",
                )
            }
            return
        }
        if (resolved == null) {
            _state.update {
                it.copy(
                    isBuffering = false, pendingPlay = false,
                    errorMessage = "当前歌曲暂无可播放音源（可能需要会员或无版权）",
                )
            }
            return
        }

        _state.update {
            it.copy(
                actualQuality = resolved.actualQuality,
                trialEndSec = resolved.trialEndSec?.takeIf { end -> end > 0 },
            )
        }
        player.setMediaItem(buildMediaItem(track, resolved.url))
        player.prepare()
        if (_state.value.pendingPlay) player.play()
        persistStartupCache()
    }

    private fun buildMediaItem(track: Track, url: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.name)
            .setArtist(track.artists)
            .setAlbumTitle(track.albumName)
            .setArtworkUri(track.largeCoverUrl.takeIf { it.isNotBlank() }?.toUri())
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(url)
            .setMediaMetadata(metadata)
            .build()
    }

    fun togglePlayPause() {
        mainScope.launch {
            val player = controllerDeferred.await() ?: return@launch
            if (resolving) {
                _state.update { it.copy(pendingPlay = !it.pendingPlay) }
                return@launch
            }
            if (player.mediaItemCount == 0 || player.currentMediaItem?.mediaId != _state.value.currentTrack?.id.toString()) {
                val track = _state.value.currentTrack ?: return@launch
                playJob?.cancel()
                playJob = mainScope.launch { startPlayback(track) }
                return@launch
            }
            if (player.playWhenReady) {
                player.pause()
                _state.update { it.copy(isPlaying = false) }
            } else {
                player.play()
                _state.update { it.copy(isPlaying = true) }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        mainScope.launch {
            val player = controllerDeferred.await() ?: return@launch
            val duration = _state.value.durationMs
            val target = if (duration > 0L) {
                positionMs.coerceIn(0L, duration)
            } else {
                positionMs.coerceAtLeast(0L)
            }
            pendingSeekTargetMs = target
            seekHoldUntil = SystemClock.elapsedRealtime() + SEEK_HOLD_MS
            player.seekTo(target)
            _state.update { it.copy(positionMs = target) }
        }
    }

    fun cyclePlayMode() {
        setPlayMode(_state.value.playMode.next())
    }

    fun setPlayMode(mode: PlayMode) {
        queueManager.setPlayMode(mode)
        _state.update { it.copy(playMode = mode, adjacentArtwork = queueManager.adjacentArtwork()) }
        mainScope.launch {
            val settings = localStorage.loadSettings().copy(playMode = mode)
            localStorage.saveSettings(settings)
        }
    }

    fun setShowTranslation(show: Boolean) {
        _state.update { it.copy(showTranslation = show) }
        mainScope.launch {
            val settings = localStorage.loadSettings().copy(showLyricsTranslation = show)
            localStorage.saveSettings(settings)
        }
    }

    fun toggleTranslation() {
        setShowTranslation(!_state.value.showTranslation)
    }

    fun switchQuality(newQuality: AudioQuality) {
        mainScope.launch {
            if (newQuality.requiresVip) {
                val user = authRepository.user.value ?: authRepository.refreshProfile()
                if (user?.isVip != true) {
                    _state.update { it.copy(errorMessage = "该音质需要网易云 VIP") }
                    return@launch
                }
            }
            val track = _state.value.currentTrack
            if (track == null) {
                _state.update { it.copy(targetQuality = newQuality) }
                saveQualitySetting(newQuality)
                return@launch
            }
            val player = controllerDeferred.await()
            if (resolving) return@launch
            val revision = ++qualityRevision
            val resolved = musicRepository.resolveSongUrl(track.id, newQuality)
            if (revision != qualityRevision || track.id != _state.value.currentTrack?.id) return@launch
            val position = _state.value.positionMs
            val wasPlaying = player?.playWhenReady == true
            if (resolved == null) {
                _state.update { it.copy(errorMessage = "音质切换失败") }
                return@launch
            }
            _state.update {
                it.copy(
                    targetQuality = newQuality,
                    actualQuality = resolved.actualQuality,
                    trialEndSec = resolved.trialEndSec?.takeIf { end -> end > 0 },
                    isBuffering = true,
                )
            }
            if (player != null) {
                player.setMediaItem(buildMediaItem(track, resolved.url))
                player.prepare()
                player.seekTo(position)
                if (wasPlaying) {
                    player.play()
                } else {
                    player.pause()
                }
            }
            _state.update { it.copy(isBuffering = false) }
            saveQualitySetting(newQuality)
        }
    }

    private suspend fun saveQualitySetting(quality: AudioQuality) {
        val settings = localStorage.loadSettings().copy(quality = quality)
        localStorage.saveSettings(settings)
    }

    private fun onTrackEnded() {
        mainScope.launch {
            val snapshot = _state.value
            snapshot.currentTrack ?: return@launch
            sampleListening(false)
            if (snapshot.playMode == PlayMode.SINGLE_LOOP) {
                val player = controller ?: return@launch
                pendingSeekTargetMs = null
                clock = ListeningClock()
                player.seekTo(0L)
                player.play()
                _state.update { it.copy(positionMs = 0L, isPlaying = true) }
            } else {
                playJob?.cancel()
                playJob = mainScope.launch {
                    val next = queueManager.moveToNext(manual = false) ?: return@launch
                    startPlayback(next)
                }
            }
        }
    }

    private fun sampleListening(playing: Boolean) {
        val uid = authRepository.user.value?.userId
        if (uid != owner) {
            owner = uid
            reportSerial++
            clock = ListeningClock()
            lastReport.value = "当前账号暂无上报"
        }
        val track = _state.value.currentTrack ?: return
        val seconds = clock.sample(SystemClock.elapsedRealtime(), playing) ?: return
        if (uid == null || !authRepository.isLoggedIn) {
            lastReport.value = "未登录，未上报"
            return
        }
        val source = currentSourceId
        val serial = ++reportSerial
        val at = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
        lastReport.value = "$at · 正在上报"
        mainScope.launch {
            val code = try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    if (authRepository.user.value?.userId == uid)
                        musicRepository.scrobbleTrack(track.id, source, seconds) else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { null }
            if (reportSerial == serial && authRepository.user.value?.userId == uid) {
                lastReport.value = "$at · $seconds 秒 · " + when (code) {
                    200 -> "接口已接收（200）"
                    null -> "未获得有效响应"
                    else -> "接口返回 $code"
                }
            }
        }
    }

    private fun persistStartupCache() {
        mainScope.launch {
            val snapshot = _state.value
            val track = snapshot.currentTrack ?: return@launch
            val queue = queueManager.queue().ifEmpty { listOf(track) }
            val index = queueManager.currentIndex().let {
                if (it in queue.indices) it else 0
            }
            val existing = musicRepository.loadStartupCache()
            val updated = existing.copy(
                lastPlayedTrack = track,
                lastQueue = queue,
                lastQueueSourceId = currentSourceId,
                lastQueueSourceName = if (currentSourceId == existing.lastQueueSourceId) {
                    existing.lastQueueSourceName
                } else {
                    ""
                },
            )
            musicRepository.saveStartupCache(updated, index)
        }
    }

    private suspend fun tickLoop() {
        while (true) {
            delay(TICK_INTERVAL_MS)
            tick()
        }
    }

    private fun tick() {
        val player = controller ?: return
        val snapshot = _state.value
        if (!snapshot.isPlaying || snapshot.currentTrack == null) return
        sampleListening(player.isPlaying && !resolving)
        val rawPosition = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it > 0L } ?: snapshot.durationMs
        val now = SystemClock.elapsedRealtime()
        val pendingTarget = pendingSeekTargetMs
        val shownPosition = if (pendingTarget != null) {
            if (now < seekHoldUntil && abs(rawPosition - pendingTarget) >= SEEK_REBOUND_TOLERANCE_MS) {
                pendingTarget
            } else {
                pendingSeekTargetMs = null
                rawPosition
            }
        } else {
            rawPosition
        }
        _state.update { it.copy(positionMs = shownPosition, durationMs = duration) }

        val remaining = duration - rawPosition
        if (duration > PREFETCH_MIN_DURATION_MS &&
            !prefetchTriggeredForTrack &&
            remaining in PREFETCH_REMAINING_RANGE
        ) {
            val next = queueManager.peekNextTrack(manual = false)
            if (next != null) {
                prefetchTriggeredForTrack = true
                val quality = _state.value.targetQuality
                mainScope.launch { musicRepository.resolveSongUrl(next.id, quality) }
            }
        }
    }

    companion object {
        private const val TICK_INTERVAL_MS = 200L
        private const val SEEK_HOLD_MS = 900L
        private const val SEEK_REBOUND_TOLERANCE_MS = 1200L
        private const val PREFETCH_MIN_DURATION_MS = 18_000L
        private val PREFETCH_REMAINING_RANGE = 1_000L..15_000L
    }
}
