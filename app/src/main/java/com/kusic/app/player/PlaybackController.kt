package com.kusic.app.player
import kotlinx.coroutines.ensureActive

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import com.kusic.app.core.network.ResolvedSongUrl
import kotlinx.coroutines.yield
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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlin.math.abs

@UnstableApi
class PlaybackController(
    context: Context,
    private val recent: com.kusic.app.data.RecentPlays,
    private val catalog: com.kusic.app.core.network.Catalog,
    private val musicRepository: MusicRepository,
    private val authRepository: AuthRepository,
    private val localStorage: LocalStorage,
) {
    private val appContext = context.applicationContext
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queueManager = QueueManager()
    private data class HeartSession(
        val owner: Long, val playlist: Long, val previous: QueueManager,
        val source: Long, val position: Long, val playing: Boolean, val mode: PlayMode,
        var lastTail: Long? = null,
    )
    private var heart: HeartSession? = null
    private var refill: Job? = null
    private var generation = 0L

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val controllerDeferred = CompletableDeferred<MediaController?>()
    private var controller: MediaController? = null

    private var playJob: Job? = null
    private var currentSourceId: Long = 0L
    private var continuity = Continuity()
    private var prepareNextJob: Job? = null
    private var staged: Pair<Long, ResolvedSongUrl>? = null
    private var recoveryJob: Job? = null
    private var bufferingSince: Long? = null
    private var lastProgressAt = 0L
    private var lastPosition = -1L
    private var pendingSeekTargetMs: Long? = null
    private var seekHoldUntil: Long = 0L

    private var recorded = false
    private var resolving = false
    private var qualityRevision = 0L
    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!resolving) {
                if (!playWhenReady) {
                    recoveryJob?.cancel()
                    bufferingSince = null
                }
                _state.update { it.copy(pendingPlay = playWhenReady) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            lastProgressAt = SystemClock.elapsedRealtime()
            _state.update { it.copy(isPlaying = isPlaying) }
            val track = state.value.currentTrack
            if (isPlaying && !recorded && !resolving && track != null &&
                controller?.currentMediaItem?.mediaId == track.id.toString()) {
                recorded = true
                recent.record(track)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (resolving || reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
            val player = controller ?: return
            val (id, source) = staged ?: return
            if (mediaItem?.mediaId != id.toString() || queueManager.peekNextTrack(false)?.id != id) return
            val next = queueManager.moveToNext(false) ?: return
            staged = null
            generation++
            qualityRevision++
            recoveryJob?.cancel()
            continuity = Continuity()
            pendingSeekTargetMs = null
            recorded = player.isPlaying
            if (recorded) recent.record(next)
            lastProgressAt = SystemClock.elapsedRealtime()
            lastPosition = -1L
            _state.update { it.copy(currentTrack=next, adjacentArtwork=queueManager.adjacentArtwork(),
                actualQuality=source.actualQuality,trialEndSec=source.trialEndSec?.takeIf { end -> end > 0 },
                durationMs=player.duration.takeIf { n -> n > 0 } ?: next.durationMs,
                positionMs=player.currentPosition.coerceAtLeast(0), lyrics=emptyList(),
                isPlaying=player.isPlaying, pendingPlay=player.playWhenReady,
                isBuffering=player.playbackState==Player.STATE_BUFFERING,errorMessage=null) }
            loadLyrics(next)
            if (heart == null) persistStartupCache() else refillHeart()
            // Remove the consumed prefix after Media3 finishes dispatching the transition.
            val epoch = qualityRevision
            mainScope.launch {
                yield()
                if (epoch == qualityRevision && player.currentMediaItemIndex > 0) {
                    player.removeMediaItems(0,player.currentMediaItemIndex)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (resolving) return
            val player = controller ?: return
            if (error.errorCode in 2000..2999 || error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT) {
                recover(player)
            } else {
                stopAfterError(player,"播放失败（${error.errorCode}），请重试")
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            bufferingSince = if (playbackState == Player.STATE_BUFFERING) SystemClock.elapsedRealtime() else null
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> {
                    val duration = controller?.duration?.takeIf { it > 0L }
                        ?: _state.value.durationMs
                    _state.update { it.copy(isBuffering = false, durationMs = duration) }
                }
                Player.STATE_ENDED -> {
                    if (resolving || controller?.currentMediaItem?.mediaId != state.value.currentTrack?.id?.toString()) return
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
        mainScope.launch {
            authRepository.user.collect { user ->
                val session = heart ?: return@collect
                if (session.owner != user?.userId) leaveHeart(resume = false)
            }
        }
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

    suspend fun startHeart(seed: Long, playlist: Long): Boolean {
        val user = authRepository.user.value?.userId ?: return false
        if (heart != null) return true
        val token = ++generation
        val songs = try { catalog.heart(seed, playlist).take(300) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { return false }
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (songs.isEmpty() || token != generation || authRepository.user.value?.userId != user) return false
        val before = state.value
        heart = HeartSession(user,playlist,queueManager,currentSourceId,before.positionMs,
            before.pendingPlay || before.isPlaying,before.playMode)
        queueManager = QueueManager().apply { setQueue(songs,songs.first().id,PlayMode.SEQUENTIAL) }
        playJob?.cancel()
        playJob = mainScope.launch { startPlayback(songs.first(), playlist) }
        return true
    }

    private fun detachHeart(): HeartSession? {
        val session = heart ?: return null
        heart = null
        refill?.cancel()
        queueManager = session.previous
        currentSourceId = session.source
        _state.update { it.copy(heartMode=false,playMode=session.mode) }
        return session
    }

    fun leaveHeart(resume: Boolean = true) {
        val session = detachHeart() ?: return
        playJob?.cancel()
        val previous = session.previous.currentTrack()
        if (previous != null) {
            playJob = mainScope.launch {
                startPlayback(previous,session.source,session.position,resume && session.playing)
            }
        } else {
            resetContinuity()
            resolving = false
            qualityRevision++
            controller?.pause()
            controller?.clearMediaItems()
            _state.update { PlaybackState(playMode=session.mode,targetQuality=it.targetQuality,showTranslation=it.showTranslation) }
        }
    }

    private fun refillHeart() {
        val session = heart ?: return
        val old = queueManager.queue()
        if (old.size - queueManager.currentIndex() > 3 || refill?.isActive == true) return
        val tail = old.lastOrNull()?.id ?: return
        if (session.lastTail == tail) return
        session.lastTail = tail
        refill = mainScope.launch {
            val next = try { catalog.heart(tail,session.playlist) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_:Exception) { emptyList() }
            if (session !== heart || authRepository.user.value?.userId != session.owner) return@launch
            val active = queueManager.currentTrack() ?: return@launch
            val all = extendHeartQueue(old,queueManager.currentIndex(),next)
            if (all === old) {
                _state.update { it.copy(errorMessage="暂无新推荐，继续播放当前心动队列") }
                return@launch
            }
            invalidateNext()
            queueManager.setQueue(all,active.id,PlayMode.SEQUENTIAL)
            _state.update { it.copy(queue=all,adjacentArtwork=queueManager.adjacentArtwork()) }
        }
    }

    // A row tap on the active song must not replace its queue or seek to zero.
    fun playFromRow(track: Track, tracks: List<Track>, sourceId: Long) {
        val current = _state.value
        if (heart != null || current.currentTrack?.id != track.id) {
            playTrack(track, tracks, sourceId)
        } else if (!current.isPlaying && !current.pendingPlay) {
            togglePlayPause()
        }
    }

    fun playTrack(track: Track, queue: List<Track> = emptyList(), sourceId: Long = 0L) {
        detachHeart()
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

    private suspend fun startPlayback(track: Track, sourceId: Long = currentSourceId,
                                      startMs: Long = 0L, play: Boolean = true) {
        generation++
        currentSourceId = sourceId
        recorded = false
        resolving = true
        qualityRevision++
        controller?.pause()
        resetContinuity()
        pendingSeekTargetMs = null

        _state.update {
            it.copy(
                pendingPlay = play,
                heartMode = heart != null,
                playMode = if (heart != null) PlayMode.SEQUENTIAL else it.playMode,
                currentTrack = track,
                queue = queueManager.queue(),
                adjacentArtwork = queueManager.adjacentArtwork(),
                isBuffering = true,
                isPlaying = false,
                positionMs = startMs,
                durationMs = track.durationMs,
                actualQuality = null,
                trialEndSec = null,
                lyrics = emptyList(),
                errorMessage = null,
            )
        }
        loadLyrics(track)

        val quality = _state.value.targetQuality
        val resolved = musicRepository.resolveSongUrl(track.id, quality) ?: if (state.value.pendingPlay) {
            delay(1200)
            if (state.value.pendingPlay) musicRepository.resolveSongUrl(track.id, quality) else null
        } else null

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
        player.setMediaItem(buildMediaItem(track, resolved.url), startMs)
        player.prepare()
        if (_state.value.pendingPlay) player.play()
        if (heart == null) persistStartupCache() else refillHeart()
    }

    private fun buildMediaItem(track: Track, url: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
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
            if (player.playbackState == Player.STATE_IDLE && !state.value.pendingPlay) {
                val track = state.value.currentTrack ?: return@launch
                playJob?.cancel()
                playJob = mainScope.launch { startPlayback(track,startMs=state.value.positionMs) }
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
        if (heart != null) { leaveHeart(); return }
        setPlayMode(_state.value.playMode.next())
    }

    fun setPlayMode(mode: PlayMode) {
        invalidateNext()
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
                resetContinuity()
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
            if (snapshot.playMode == PlayMode.SINGLE_LOOP) {
                val player = controller ?: return@launch
                pendingSeekTargetMs = null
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

    private fun persistStartupCache() {
        if (heart != null) return
        mainScope.launch {
            val snapshot = _state.value
            val track = snapshot.currentTrack ?: return@launch
            val queue = queueManager.queue().ifEmpty { listOf(track) }
            val index = queueManager.currentIndex().let {
                if (it in queue.indices) it else 0
            }
            val source = currentSourceId
            val existing = musicRepository.loadStartupCache()
            val updated = existing.copy(
                lastPlayedTrack = track,
                lastQueue = queue,
                lastQueueSourceId = source,
                lastQueueSourceName = if (source == existing.lastQueueSourceId) {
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

    private fun invalidateNext() {
        prepareNextJob?.cancel()
        staged = null
        val player = controller ?: return
        val first = player.currentMediaItemIndex + 1
        if (first in 1 until player.mediaItemCount) player.removeMediaItems(first,player.mediaItemCount)
    }

    private fun resetContinuity() {
        recoveryJob?.cancel()
        invalidateNext()
        continuity = Continuity()
        lastPosition = -1L
        lastProgressAt = SystemClock.elapsedRealtime()
        bufferingSince = null
    }

    private fun stageNext(player: MediaController, remaining: Long, now: Long) {
        if (staged != null || prepareNextJob?.isActive == true || resolving) return
        val current = state.value.currentTrack ?: return
        val next = queueManager.peekNextTrack(false) ?: return
        if (next.id == current.id || !continuity.reserve(now,remaining)) return
        val epoch = qualityRevision
        val quality = state.value.targetQuality
        prepareNextJob = mainScope.launch {
            val source = musicRepository.resolveSongUrl(next.id,quality) ?: return@launch
            ensureActive()
            if (epoch != qualityRevision || player.playbackState == Player.STATE_ENDED ||
                player.currentMediaItem?.mediaId != current.id.toString() ||
                queueManager.peekNextTrack(false)?.id != next.id || player.mediaItemCount != 1) return@launch
            staged = next.id to source
            player.addMediaItem(buildMediaItem(next,source.url))
        }
    }

    private fun stopAfterError(player: MediaController, message: String) {
        player.pause()
        _state.update { it.copy(isPlaying=false, pendingPlay=false, isBuffering=false,errorMessage=message) }
    }

    private fun recover(player: MediaController) {
        val snapshot = state.value
        val track = snapshot.currentTrack ?: return
        if (resolving || recoveryJob?.isActive == true) return
        if (!player.playWhenReady || !continuity.canRecover()) {
            stopAfterError(player,"播放中断，请检查网络后重试")
            return
        }
        val epoch = ++qualityRevision
        val quality = snapshot.targetQuality
        val position = snapshot.positionMs
        invalidateNext()
        _state.update { it.copy(isBuffering=true) }
        recoveryJob = mainScope.launch {
            delay(1200)
            if (epoch != qualityRevision || !player.playWhenReady) return@launch
            musicRepository.expireUrl(track.id,quality)
            val fresh = musicRepository.resolveSongUrl(track.id,quality)
            ensureActive()
            if (epoch != qualityRevision || !player.playWhenReady || state.value.currentTrack?.id != track.id) return@launch
            if (player.isPlaying && player.currentPosition > position + 500L) {
                _state.update { it.copy(isBuffering=false) }
                return@launch
            }
            if (fresh == null) {
                stopAfterError(player,"音源刷新失败，请检查网络后重试")
                return@launch
            }
            bufferingSince = SystemClock.elapsedRealtime()
            lastProgressAt = SystemClock.elapsedRealtime()
            _state.update { it.copy(actualQuality=fresh.actualQuality,trialEndSec=fresh.trialEndSec?.takeIf { end -> end > 0 }) }
            player.setMediaItem(buildMediaItem(track,fresh.url),state.value.positionMs)
            player.prepare()
        }
    }

    private fun tick() {
        val player = controller ?: return
        val snapshot = _state.value
        if (resolving || snapshot.currentTrack == null || !player.playWhenReady) return
        val elapsed = SystemClock.elapsedRealtime()
        if (player.playbackState == Player.STATE_BUFFERING) {
            val since = bufferingSince ?: elapsed.also { bufferingSince = it }
            if (elapsed - since > 25000L) recover(player)
            return
        }
        if (!player.isPlaying) return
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

        if (rawPosition != lastPosition) {
            lastPosition = rawPosition
            lastProgressAt = now
        } else if (now - lastProgressAt > 20000L) {
            recover(player)
            return
        }
        stageNext(player,duration - rawPosition,now)
    }

    companion object {
        private const val TICK_INTERVAL_MS = 200L
        private const val SEEK_HOLD_MS = 900L
        private const val SEEK_REBOUND_TOLERANCE_MS = 1200L
    }
}
