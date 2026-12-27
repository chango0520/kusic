package com.kusic.app.player

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.kusic.app.core.network.ResolvedSongUrl
import com.kusic.app.core.network.SongUrlResult
import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.data.AuthRepository
import com.kusic.app.data.HeartHistory
import com.kusic.app.data.MusicRepository
import com.kusic.app.model.AudioQuality
import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.math.abs

@UnstableApi
class PlaybackController(
    context: Context,
    private val history: com.kusic.app.data.ListeningHistory,
    private val recent: com.kusic.app.data.RecentPlays,
    private val heartHistory: HeartHistory,
    private val catalog: com.kusic.app.core.network.Catalog,
    private val musicRepository: MusicRepository,
    private val authRepository: AuthRepository,
    private val localStorage: LocalStorage,
) {
    private val appContext = context.applicationContext
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queueManager = QueueManager()

    private data class PreviousSession(
        val queue: QueueManager,
        val source: Long,
        val position: Long,
        val playing: Boolean,
        val mode: PlayMode,
    )

    private data class HeartSession(
        val owner: Long,
        val playlist: Long,
        val previous: PreviousSession,
        val playlistSeedIds: List<Long>,
        val seenIds: MutableSet<Long> = hashSetOf(),
        val usedSeeds: MutableSet<Long> = hashSetOf(),
        var lastTail: Long? = null,
    )

    private data class FmSession(
        val owner: Long?,
        val previous: PreviousSession,
        val seenIds: MutableSet<Long> = hashSetOf(),
        var emptyRefills: Int = 0,
    )

    private data class StagedNext(
        val track: Track,
        val source: ResolvedSongUrl,
        val skippedNames: List<String> = emptyList(),
    )

    private var heart: HeartSession? = null
    private var fm: FmSession? = null
    private var refill: Job? = null
    private var generation = 0L

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val controllerDeferred = CompletableDeferred<MediaController?>()
    private var controller: MediaController? = null

    private var playJob: Job? = null
    private var fadeJob: Job? = null
    private var fadeGeneration = 0L
    private var fadingOut = false
    private var currentSourceId: Long = 0L
    private var continuity = Continuity()
    private var prepareNextJob: Job? = null
    private var staged: StagedNext? = null
    private var recoveryJob: Job? = null
    private var bufferingSince: Long? = null
    private var lastProgressAt = 0L
    private var lastPosition = -1L
    private var pendingSeekTargetMs: Long? = null
    private var seekHoldUntil: Long = 0L

    private var recorded = false
    private var resolving = false
    private var qualityRevision = 0L

    private val isSpecialMode: Boolean get() = heart != null || fm != null

    private fun recordStart(track: Track, trialEndSec: Int?) {
        recorded = true
        recent.record(track)
        // A preview is useful locally but must not count as listening to the full track.
        if ((trialEndSec ?: 0) <= 0) history.start(track, currentSourceId)
        if (heart != null) heartHistory.recordTrack(track.id)
    }

    fun finishListening() {
        recorded = false
        history.finish()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!resolving && !fadingOut) {
                if (!playWhenReady) {
                    recoveryJob?.cancel()
                    bufferingSince = null
                    cancelFade(restoreVolume = true)
                }
                _state.update { it.copy(pendingPlay = playWhenReady) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            lastProgressAt = SystemClock.elapsedRealtime()
            if (!fadingOut) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }
            history.playing(isPlaying)
            val track = state.value.currentTrack
            if (isPlaying && !recorded && !resolving && track != null &&
                controller?.currentMediaItem?.mediaId == track.id.toString()) {
                recordStart(track, state.value.trialEndSec)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (resolving || reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
            val player = controller ?: return
            val nextStaged = staged ?: return
            val targetId = nextStaged.track.id
            if (mediaItem?.mediaId != targetId.toString()) return
            val upcoming = queueManager.peekUpcoming(manual = false, maxCount = MAX_PREFETCH_LOOKAHEAD)
            if (upcoming.none { it.id == targetId }) return

            var next: Track? = null
            var steps = 0
            while (steps < MAX_PREFETCH_LOOKAHEAD) {
                val moved = queueManager.moveToNext(false) ?: break
                steps++
                if (moved.id == targetId) {
                    next = moved
                    break
                }
                if (heart != null) heartHistory.recordTrack(moved.id)
            }
            val advanced = next ?: return
            staged = null
            generation++
            qualityRevision++
            recoveryJob?.cancel()
            cancelFade(restoreVolume = true)
            continuity = Continuity()
            pendingSeekTargetMs = null
            finishListening()
            if (player.isPlaying) recordStart(advanced, nextStaged.source.trialEndSec)
            lastProgressAt = SystemClock.elapsedRealtime()
            lastPosition = -1L
            val skipNotice = formatSkipMessage(nextStaged.skippedNames)
            _state.update {
                it.copy(
                    currentTrack = advanced,
                    adjacentArtwork = queueManager.adjacentArtwork(),
                    actualQuality = nextStaged.source.actualQuality,
                    trialEndSec = nextStaged.source.trialEndSec?.takeIf { end -> end > 0 },
                    durationMs = player.duration.takeIf { n -> n > 0 } ?: advanced.durationMs,
                    positionMs = player.currentPosition.coerceAtLeast(0),
                    lyrics = emptyList(),
                    isPlaying = player.isPlaying,
                    pendingPlay = player.playWhenReady,
                    isBuffering = player.playbackState == Player.STATE_BUFFERING,
                    errorMessage = skipNotice,
                )
            }
            loadLyrics(advanced)
            when {
                heart != null -> refillHeart()
                fm != null -> refillFm()
                else -> persistStartupCache()
            }
            // Remove the consumed prefix after Media3 finishes dispatching the transition.
            val epoch = qualityRevision
            mainScope.launch {
                yield()
                if (epoch == qualityRevision && player.currentMediaItemIndex > 0) {
                    player.removeMediaItems(0, player.currentMediaItemIndex)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (resolving) return
            val player = controller ?: return
            if (error.errorCode in 2000..2999 || error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT) {
                recover(player)
            } else {
                stopAfterError(player, "播放失败（${error.errorCode}），请重试")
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
                history.accountChanged(user?.userId)
                val heartSession = heart
                if (heartSession != null && heartSession.owner != user?.userId) {
                    leaveHeart(resume = false)
                }
                val fmSession = fm
                if (fmSession != null && fmSession.owner != user?.userId) {
                    leaveFm(resume = false)
                }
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

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun capturePreviousSession(): PreviousSession {
        val before = state.value
        return PreviousSession(
            queue = queueManager,
            source = currentSourceId,
            position = before.positionMs,
            playing = before.pendingPlay || before.isPlaying,
            mode = before.playMode,
        )
    }

    private fun detachSpecialSession(): PreviousSession? {
        val prev = heart?.previous ?: fm?.previous ?: return null
        heart = null
        fm = null
        refill?.cancel()
        queueManager = prev.queue
        currentSourceId = prev.source
        _state.update { it.copy(heartMode = false, fmMode = false, playMode = prev.mode) }
        return prev
    }

    private fun restorePreviousSession(previous: PreviousSession, resume: Boolean) {
        playJob?.cancel()
        val track = previous.queue.currentTrack()
        if (track != null) {
            playJob = mainScope.launch {
                startPlayback(track, previous.source, previous.position, resume && previous.playing)
            }
        } else {
            finishListening()
            resetContinuity()
            cancelFade(restoreVolume = true)
            resolving = false
            qualityRevision++
            controller?.pause()
            controller?.clearMediaItems()
            _state.update {
                PlaybackState(
                    playMode = previous.mode,
                    targetQuality = it.targetQuality,
                    showTranslation = it.showTranslation,
                )
            }
        }
    }

    suspend fun startHeart(playlistTracks: List<Track>, playlist: Long): Boolean {
        val user = authRepository.user.value?.userId ?: return false
        if (heart != null) return true
        if (playlistTracks.isEmpty()) return false
        val memory = heartHistory.snapshot()
        val picked = pickHeartSeed(
            playlistTracks = playlistTracks,
            currentTrackId = state.value.currentTrack?.id,
            recentSeedIds = memory.recentSeedIds,
            recentTrackIds = memory.recentTrackIds,
        ) ?: return false
        val (seedId, isAnchor) = picked
        val token = ++generation
        val candidates = try {
            catalog.heartCandidates(seedId, playlist)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        currentCoroutineContext().ensureActive()
        if (token != generation || authRepository.user.value?.userId != user) return false
        val ranked = rankHeartBatch(
            candidates = candidates,
            seenIds = emptySet(),
            recentTrackIds = memory.recentTrackIds,
            anchorSeedId = if (isAnchor) seedId else null,
            limit = 300,
        )
        if (ranked.isEmpty()) return false
        heartHistory.recordSeed(seedId)
        val previous = detachSpecialSession() ?: capturePreviousSession()
        val session = HeartSession(
            owner = user,
            playlist = playlist,
            previous = previous,
            playlistSeedIds = playlistTracks.map { it.id }.distinct(),
            seenIds = ranked.mapTo(hashSetOf()) { it.id },
            usedSeeds = hashSetOf(seedId),
        )
        heart = session
        queueManager = QueueManager().apply { setQueue(ranked, ranked.first().id, PlayMode.SEQUENTIAL) }
        playJob?.cancel()
        playJob = mainScope.launch { startPlayback(ranked.first(), playlist) }
        return true
    }

    fun leaveHeart(resume: Boolean = true) {
        if (heart == null) return
        val previous = detachSpecialSession() ?: return
        restorePreviousSession(previous, resume)
    }

    suspend fun startFm(): Boolean {
        if (fm != null) return true
        val user = authRepository.user.value?.userId
        val token = ++generation
        val initial = ArrayList<Track>()
        val seen = hashSetOf<Long>()
        for (round in 0 until 2) {
            val batch = try {
                catalog.personalFm()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            batch.forEach { track ->
                if (track.id > 0L && seen.add(track.id)) initial.add(track)
            }
            if (initial.size >= 3) break
        }
        currentCoroutineContext().ensureActive()
        if (initial.isEmpty() || token != generation || authRepository.user.value?.userId != user) return false
        val previous = detachSpecialSession() ?: capturePreviousSession()
        fm = FmSession(
            owner = user,
            previous = previous,
            seenIds = initial.mapTo(hashSetOf()) { it.id },
        )
        queueManager = QueueManager().apply { setQueue(initial, initial.first().id, PlayMode.SEQUENTIAL) }
        playJob?.cancel()
        playJob = mainScope.launch { startPlayback(initial.first(), 0L) }
        return true
    }

    fun leaveFm(resume: Boolean = true) {
        if (fm == null) return
        val previous = detachSpecialSession() ?: return
        restorePreviousSession(previous, resume)
    }

    private fun refillHeart() {
        val session = heart ?: return
        val old = queueManager.queue()
        if (old.size - queueManager.currentIndex() > 3 || refill?.isActive == true) return
        val tail = old.lastOrNull()?.id ?: return
        if (session.lastTail == tail) return
        session.lastTail = tail
        refill = mainScope.launch {
            val memory = heartHistory.snapshot()
            val exclude = HashSet(session.seenIds)
            val collected = ArrayList<Track>()
            suspend fun fetchAndCollect(seedId: Long) {
                session.usedSeeds.add(seedId)
                val candidates = try {
                    catalog.heartCandidates(seedId, session.playlist)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                val ranked = rankHeartBatch(
                    candidates = candidates,
                    seenIds = exclude,
                    recentTrackIds = memory.recentTrackIds,
                    anchorSeedId = null,
                    limit = 100,
                )
                for (track in ranked) {
                    if (exclude.add(track.id)) collected.add(track)
                }
            }

            fetchAndCollect(tail)
            var fallbackAttempts = 0
            while (collected.size < 5 && fallbackAttempts < 2) {
                if (session !== heart || authRepository.user.value?.userId != session.owner) return@launch
                val altSeed = pickFallbackHeartSeed(
                    playlistSeedIds = session.playlistSeedIds,
                    usedSeeds = session.usedSeeds,
                    recentSeedIds = memory.recentSeedIds,
                    recentTrackIds = memory.recentTrackIds,
                ) ?: break
                heartHistory.recordSeed(altSeed)
                fetchAndCollect(altSeed)
                fallbackAttempts++
            }

            if (session !== heart || authRepository.user.value?.userId != session.owner) return@launch
            val active = queueManager.currentTrack() ?: return@launch
            val currentQueue = queueManager.queue()
            val all = extendHeartQueue(currentQueue, queueManager.currentIndex(), collected, session.seenIds)
            if (all === currentQueue) {
                _state.update { it.copy(errorMessage = "暂无新推荐，继续播放当前心动队列") }
                return@launch
            }
            session.seenIds.addAll(collected.map { it.id })
            invalidateNext()
            queueManager.setQueue(all, active.id, PlayMode.SEQUENTIAL)
            _state.update { it.copy(queue = all, adjacentArtwork = queueManager.adjacentArtwork()) }
        }
    }

    private fun refillFm() {
        val session = fm ?: return
        val old = queueManager.queue()
        if (old.size - queueManager.currentIndex() > 3 || refill?.isActive == true || session.emptyRefills >= 3) return
        refill = mainScope.launch {
            val added = ArrayList<Track>()
            val exclude = HashSet(session.seenIds)
            for (round in 0 until 2) {
                val batch = try {
                    catalog.personalFm()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                for (track in batch) {
                    if (track.id > 0L && exclude.add(track.id)) added.add(track)
                }
                if (added.size >= 3) break
            }
            if (session !== fm || authRepository.user.value?.userId != session.owner) return@launch
            val active = queueManager.currentTrack() ?: return@launch
            val currentQueue = queueManager.queue()
            val all = extendHeartQueue(currentQueue, queueManager.currentIndex(), added, session.seenIds)
            if (all === currentQueue) {
                session.emptyRefills++
                return@launch
            }
            session.emptyRefills = 0
            session.seenIds.addAll(added.map { it.id })
            invalidateNext()
            queueManager.setQueue(all, active.id, PlayMode.SEQUENTIAL)
            _state.update { it.copy(queue = all, adjacentArtwork = queueManager.adjacentArtwork()) }
        }
    }

    // A row tap on the active song must not replace its queue or seek to zero.
    fun playFromRow(track: Track, tracks: List<Track>, sourceId: Long) {
        val current = _state.value
        if (isSpecialMode || current.currentTrack?.id != track.id) {
            playTrack(track, tracks, sourceId)
        } else if (!current.isPlaying && !current.pendingPlay) {
            togglePlayPause()
        }
    }

    fun playTrack(track: Track, queue: List<Track> = emptyList(), sourceId: Long = 0L) {
        detachSpecialSession()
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
            val skippedTrack = state.value.currentTrack
            if (heart != null && skippedTrack != null) {
                heartHistory.recordTrack(skippedTrack.id)
            }
            val next = queueManager.moveToNext(manual = true) ?: return@launch
            startPlayback(next, skipDirection = 1)
        }
    }

    fun playPrevious() {
        playJob?.cancel()
        playJob = mainScope.launch {
            val previous = queueManager.moveToPrevious() ?: return@launch
            startPlayback(previous, skipDirection = -1)
        }
    }

    fun selectTrack(track: Track) {
        playJob?.cancel()
        playJob = mainScope.launch {
            val selected = queueManager.moveToTrack(track.id) ?: run {
                queueManager.setQueue(listOf(track), track.id, _state.value.playMode)
                track
            }
            startPlayback(selected, skipDirection = 1)
        }
    }

    private suspend fun startPlayback(
        track: Track,
        sourceId: Long = currentSourceId,
        startMs: Long = 0L,
        play: Boolean = true,
        skipDirection: Int = 1,
        skippedNames: List<String> = emptyList(),
    ) {
        generation++
        finishListening()
        currentSourceId = sourceId
        resolving = true
        qualityRevision++
        cancelFade(restoreVolume = true)
        controller?.pause()
        resetContinuity()
        pendingSeekTargetMs = null

        _state.update {
            it.copy(
                pendingPlay = play,
                heartMode = heart != null,
                fmMode = fm != null,
                playMode = if (isSpecialMode) PlayMode.SEQUENTIAL else it.playMode,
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
        var result = musicRepository.resolveSongUrlDetailed(track.id, quality)
        if (result is SongUrlResult.NetworkError && state.value.pendingPlay) {
            delay(1200)
            if (state.value.pendingPlay) {
                result = musicRepository.resolveSongUrlDetailed(track.id, quality)
            }
        }

        val player = controllerDeferred.await()
        currentCoroutineContext().ensureActive()
        resolving = false
        if (player == null) {
            _state.update {
                it.copy(
                    isBuffering = false,
                    pendingPlay = false,
                    errorMessage = "播放器未连接",
                )
            }
            return
        }

        when (result) {
            is SongUrlResult.Unavailable -> {
                if (heart != null) heartHistory.recordTrack(track.id)
                val canSkip = play &&
                    skippedNames.size < MAX_AUTO_SKIPS &&
                    queueManager.queue().size > 1 &&
                    !(state.value.playMode == PlayMode.SINGLE_LOOP && skipDirection == 0)
                if (canSkip) {
                    val next = if (skipDirection < 0) {
                        queueManager.moveToPrevious()
                    } else {
                        queueManager.moveToNext(manual = true)
                    }
                    if (next != null && next.id != track.id) {
                        startPlayback(
                            track = next,
                            sourceId = sourceId,
                            startMs = 0L,
                            play = true,
                            skipDirection = skipDirection,
                            skippedNames = skippedNames + track.name,
                        )
                        return
                    }
                }
                val message = if (skippedNames.isNotEmpty()) {
                    "连续多首歌曲暂无可播放音源"
                } else {
                    "当前歌曲暂无可播放音源（可能需要会员或无版权）"
                }
                _state.update {
                    it.copy(isBuffering = false, pendingPlay = false, errorMessage = message)
                }
                return
            }
            is SongUrlResult.NetworkError -> {
                _state.update {
                    it.copy(
                        isBuffering = false,
                        pendingPlay = false,
                        errorMessage = "网络异常，暂时无法获取音源，请重试",
                    )
                }
                return
            }
            is SongUrlResult.Ready -> {
                val resolved = result.resolved
                val skipNotice = formatSkipMessage(skippedNames)
                _state.update {
                    it.copy(
                        actualQuality = resolved.actualQuality,
                        trialEndSec = resolved.trialEndSec?.takeIf { end -> end > 0 },
                        errorMessage = skipNotice,
                    )
                }
                player.volume = 1f
                player.setMediaItem(buildMediaItem(track, resolved.url), startMs)
                player.prepare()
                if (_state.value.pendingPlay) player.play()
                when {
                    heart != null -> refillHeart()
                    fm != null -> refillFm()
                    else -> persistStartupCache()
                }
            }
        }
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

    private fun cancelFade(restoreVolume: Boolean = true) {
        fadeGeneration++
        fadeJob?.cancel()
        fadeJob = null
        fadingOut = false
        if (restoreVolume) {
            controller?.volume = 1f
        }
    }

    private fun fadeOutAndPause(player: MediaController) {
        fadeGeneration++
        val generation = fadeGeneration
        fadeJob?.cancel()
        fadingOut = true
        val startVolume = player.volume.coerceIn(0f, 1f)
        _state.update { it.copy(isPlaying = false, pendingPlay = false) }
        fadeJob = mainScope.launch {
            try {
                val startedAt = SystemClock.elapsedRealtime()
                while (true) {
                    val elapsed = SystemClock.elapsedRealtime() - startedAt
                    val t = (elapsed.toFloat() / AudioFade.PAUSE_DURATION_MS).coerceIn(0f, 1f)
                    player.volume = startVolume * AudioFade.fadeOutGain(t)
                    if (t >= 1f) break
                    delay(AudioFade.STEP_MS)
                }
                player.pause()
            } finally {
                if (fadeGeneration == generation) {
                    player.volume = 1f
                    fadingOut = false
                    fadeJob = null
                }
            }
        }
    }

    private fun fadeInFrom(player: MediaController, startVolume: Float) {
        fadeGeneration++
        val generation = fadeGeneration
        fadeJob?.cancel()
        fadingOut = false
        val base = startVolume.coerceIn(0f, 1f)
        player.volume = base
        fadeJob = mainScope.launch {
            try {
                val startedAt = SystemClock.elapsedRealtime()
                while (true) {
                    val elapsed = SystemClock.elapsedRealtime() - startedAt
                    val t = (elapsed.toFloat() / AudioFade.RESUME_DURATION_MS).coerceIn(0f, 1f)
                    player.volume = base + (1f - base) * AudioFade.fadeInGain(t)
                    if (t >= 1f) break
                    delay(AudioFade.STEP_MS)
                }
            } finally {
                if (fadeGeneration == generation) {
                    player.volume = 1f
                    fadeJob = null
                }
            }
        }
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
                playJob = mainScope.launch { startPlayback(track, startMs = state.value.positionMs) }
                return@launch
            }
            if (player.mediaItemCount == 0 || player.currentMediaItem?.mediaId != _state.value.currentTrack?.id.toString()) {
                val track = _state.value.currentTrack ?: return@launch
                playJob?.cancel()
                playJob = mainScope.launch { startPlayback(track) }
                return@launch
            }
            if (fadingOut) {
                val currentVolume = player.volume
                _state.update { it.copy(isPlaying = true, pendingPlay = true) }
                if (!player.playWhenReady) player.play()
                fadeInFrom(player, currentVolume)
            } else if (player.playWhenReady) {
                fadeOutAndPause(player)
            } else {
                cancelFade(restoreVolume = false)
                player.volume = 0f
                player.play()
                _state.update { it.copy(isPlaying = true, pendingPlay = true) }
                fadeInFrom(player, 0f)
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
        if (heart != null) {
            leaveHeart()
            return
        }
        if (fm != null) {
            leaveFm()
            return
        }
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
            val wasPlaying = player?.playWhenReady == true && !fadingOut
            if (resolved == null) {
                _state.update { it.copy(errorMessage = "音质切换失败") }
                return@launch
            }
            if ((resolved.trialEndSec ?: 0) > 0) history.finish()
            _state.update {
                it.copy(
                    targetQuality = newQuality,
                    actualQuality = resolved.actualQuality,
                    trialEndSec = resolved.trialEndSec?.takeIf { end -> end > 0 },
                    isBuffering = true,
                )
            }
            if (player != null) {
                cancelFade(restoreVolume = true)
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
        finishListening()
        mainScope.launch {
            val snapshot = _state.value
            snapshot.currentTrack ?: return@launch
            if (snapshot.playMode == PlayMode.SINGLE_LOOP && !isSpecialMode) {
                val player = controller ?: return@launch
                cancelFade(restoreVolume = true)
                pendingSeekTargetMs = null
                player.seekTo(0L)
                player.play()
                _state.update { it.copy(positionMs = 0L, isPlaying = true) }
            } else {
                playJob?.cancel()
                playJob = mainScope.launch {
                    val next = queueManager.moveToNext(manual = false) ?: return@launch
                    startPlayback(next, skipDirection = 1)
                }
            }
        }
    }

    private fun persistStartupCache() {
        if (isSpecialMode) return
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
        if (first in 1 until player.mediaItemCount) player.removeMediaItems(first, player.mediaItemCount)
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
        val candidates = queueManager.peekUpcoming(manual = false, maxCount = MAX_PREFETCH_LOOKAHEAD)
        if (candidates.isEmpty() || !continuity.reserve(now, remaining)) return
        val epoch = qualityRevision
        val quality = state.value.targetQuality
        prepareNextJob = mainScope.launch {
            val skipped = ArrayList<String>()
            for (candidate in candidates) {
                if (candidate.id == current.id) break
                when (val result = musicRepository.resolveSongUrlDetailed(candidate.id, quality)) {
                    is SongUrlResult.Ready -> {
                        ensureActive()
                        val stillUpcoming = queueManager.peekUpcoming(manual = false, maxCount = MAX_PREFETCH_LOOKAHEAD)
                        if (epoch != qualityRevision ||
                            player.playbackState == Player.STATE_ENDED ||
                            player.currentMediaItem?.mediaId != current.id.toString() ||
                            stillUpcoming.none { it.id == candidate.id } ||
                            player.mediaItemCount != 1
                        ) return@launch
                        staged = StagedNext(candidate, result.resolved, skipped.toList())
                        player.addMediaItem(buildMediaItem(candidate, result.resolved.url))
                        return@launch
                    }
                    is SongUrlResult.Unavailable -> {
                        skipped.add(candidate.name)
                    }
                    is SongUrlResult.NetworkError -> {
                        return@launch
                    }
                }
            }
        }
    }

    private fun stopAfterError(player: MediaController, message: String) {
        cancelFade(restoreVolume = true)
        player.pause()
        _state.update { it.copy(isPlaying = false, pendingPlay = false, isBuffering = false, errorMessage = message) }
    }

    private fun recover(player: MediaController) {
        val snapshot = state.value
        val track = snapshot.currentTrack ?: return
        if (resolving || recoveryJob?.isActive == true) return
        if (!player.playWhenReady || fadingOut || !continuity.canRecover()) {
            stopAfterError(player, "播放中断，请检查网络后重试")
            return
        }
        val epoch = ++qualityRevision
        val quality = snapshot.targetQuality
        val position = snapshot.positionMs
        invalidateNext()
        _state.update { it.copy(isBuffering = true) }
        recoveryJob = mainScope.launch {
            delay(1200)
            if (epoch != qualityRevision || !player.playWhenReady || fadingOut) return@launch
            musicRepository.expireUrl(track.id, quality)
            val fresh = musicRepository.resolveSongUrl(track.id, quality)
            ensureActive()
            if (epoch != qualityRevision || !player.playWhenReady || fadingOut || state.value.currentTrack?.id != track.id) return@launch
            if (player.isPlaying && player.currentPosition > position + 500L) {
                _state.update { it.copy(isBuffering = false) }
                return@launch
            }
            if (fresh == null) {
                stopAfterError(player, "音源刷新失败，请检查网络后重试")
                return@launch
            }
            bufferingSince = SystemClock.elapsedRealtime()
            lastProgressAt = SystemClock.elapsedRealtime()
            if ((fresh.trialEndSec ?: 0) > 0) history.finish()
            _state.update { it.copy(actualQuality = fresh.actualQuality, trialEndSec = fresh.trialEndSec?.takeIf { end -> end > 0 }) }
            player.volume = 1f
            player.setMediaItem(buildMediaItem(track, fresh.url), state.value.positionMs)
            player.prepare()
        }
    }

    private fun tick() {
        val player = controller ?: return
        val snapshot = _state.value
        if (resolving || fadingOut || snapshot.currentTrack == null || !player.playWhenReady) return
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
        stageNext(player, duration - rawPosition, now)
    }

    companion object {
        private const val TICK_INTERVAL_MS = 200L
        private const val SEEK_HOLD_MS = 900L
        private const val SEEK_REBOUND_TOLERANCE_MS = 1200L
        private const val MAX_AUTO_SKIPS = 4
        private const val MAX_PREFETCH_LOOKAHEAD = 3

    }
}
