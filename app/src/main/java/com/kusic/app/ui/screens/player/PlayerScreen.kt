package com.kusic.app.ui.screens.player
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.key

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.model.AudioQuality
import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track
import com.kusic.app.ui.components.KusicImage
import com.kusic.app.ui.components.QualityPickerSheet
import com.kusic.app.ui.components.QueueBottomSheet
import com.kusic.app.ui.theme.KusicMotion
import com.kusic.app.ui.theme.KusicShapes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private data class PlayerChromeState(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val playMode: PlayMode = PlayMode.SEQUENTIAL,
    val targetQuality: AudioQuality = AudioQuality.EXHIGH,
    val actualQuality: AudioQuality? = null,
    val trialEndSec: Int? = null,
    val isLiked: Boolean = false,
    val errorMessage: String? = null,
    val message: String? = null,
)

@Composable
fun PlayerScreen(
    onArtist: (Long)->Unit,
    onAlbum: (Long)->Unit,
    showLyrics: Boolean,
    setLyrics: (Boolean) -> Unit,
    headerGesture: Modifier,
    anchor: Modifier,
    glowColor: Color,
    viewModel: PlayerViewModel = viewModel(),
    onBack: () -> Unit = {},
) {
    val stateFlow = viewModel.state
    val chromeFlow = remember(stateFlow) {
        stateFlow.map { uiState ->
            val playback = uiState.playback
            PlayerChromeState(
                track = playback.currentTrack,
                isPlaying = playback.isPlaying || playback.pendingPlay,
                isBuffering = playback.isBuffering,
                durationMs = playback.durationMs,
                playMode = playback.playMode,
                targetQuality = playback.targetQuality,
                actualQuality = playback.actualQuality,
                trialEndSec = playback.trialEndSec,
                isLiked = uiState.isLiked,
                errorMessage = playback.errorMessage,
                message = uiState.message,
            )
        }.distinctUntilChanged()
    }
    val initialChrome = remember(stateFlow) {
        val uiState = stateFlow.value
        val playback = uiState.playback
        PlayerChromeState(
            track = playback.currentTrack,
            isPlaying = playback.isPlaying || playback.pendingPlay,
            isBuffering = playback.isBuffering,
            durationMs = playback.durationMs,
            playMode = playback.playMode,
            targetQuality = playback.targetQuality,
            actualQuality = playback.actualQuality,
            trialEndSec = playback.trialEndSec,
            isLiked = uiState.isLiked,
            errorMessage = playback.errorMessage,
            message = uiState.message,
        )
    }
    val chrome by chromeFlow.collectAsStateWithLifecycle(initialValue = initialChrome)
    val track = chrome.track
    val heart by remember(stateFlow) { stateFlow.map { it.playback.heartMode }.distinctUntilChanged() }.collectAsStateWithLifecycle(stateFlow.value.playback.heartMode)
    val fm by remember(stateFlow) { stateFlow.map { it.playback.fmMode }.distinctUntilChanged() }.collectAsStateWithLifecycle(stateFlow.value.playback.fmMode)

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var showQualitySheet by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(chrome.message) {
        chrome.message?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(chrome.errorMessage) {
        chrome.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearError()
        }
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.lerp(glowColor, Color(0xFF10111B), .76f))
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(size.width * .72f, size.height * .1f),
                        radius = size.maxDimension * .94f,
                    ),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp).then(headerGesture),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "收起播放器", tint = Color.White,
                    )
                }
                if (showLyrics) Column(Modifier.align(Alignment.CenterStart).padding(start=108.dp,end=82.dp)) {
                    Text(track?.name.orEmpty(),maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                    Text(track?.artists.orEmpty(),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=12.sp,color=Color.White.copy(alpha=.72f))
                } else Text(when { heart -> "心动模式"; fm -> "私人 FM"; else -> "正在播放" },modifier=Modifier.align(Alignment.Center),fontSize=13.sp)
                val badge = (chrome.actualQuality ?: chrome.targetQuality).badgeText
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 12.dp)
                        .clip(KusicShapes.extraLarge)
                        .clickable { showQualitySheet = true },
                    shape = KusicShapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                AnimatedContent(
                    targetState = showLyrics,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        (
                            fadeIn(animationSpec = tween(KusicMotion.MEDIUM_MS)) +
                                scaleIn(
                                    animationSpec = tween(KusicMotion.MEDIUM_MS),
                                    initialScale = 0.96f,
                                )
                            ) togetherWith (
                            fadeOut(animationSpec = tween(KusicMotion.FAST_MS)) +
                                scaleOut(
                                    animationSpec = tween(KusicMotion.FAST_MS),
                                    targetScale = 0.96f,
                                )
                            )
                    },
                    label = "playerCore",
                ) { lyricsMode ->
                    if (lyricsMode) {
                        PlayerLyricsContent(
                            stateFlow = stateFlow,
                            onSeekTo = viewModel::seekTo,
                        )
                    } else {
                        Box(anchor.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                            chrome.trialEndSec?.let { Text("VIP 试听 $it 秒", fontSize = androidx.compose.ui.unit.TextUnit.Unspecified) }
                        }
                    }
                }
            }

            if (!showLyrics) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var details by remember(track?.id) { mutableStateOf(false) }
                if (details && track != null) {
                    androidx.compose.material3.AlertDialog(onDismissRequest={details=false},title={Text("探索音乐")},
                        text={Column(Modifier.verticalScroll(rememberScrollState())) {
                            track.artistRefs.forEach { ref ->
                                TextButton(onClick={details=false;onArtist(ref.id)}) { Text("歌手 · ${ref.name}") }
                            }
                            if (track.albumId>0) TextButton(onClick={details=false;onAlbum(track.albumId)}) {
                                Text("专辑 · ${track.albumName}")
                            }
                        }},confirmButton={TextButton(onClick={details=false}) { Text("关闭") }})
                }
                Column(modifier = Modifier.weight(1f).clickable(enabled=track!=null && (track.albumId>0 || track.artistRefs.isNotEmpty()),
                    onClickLabel="查看歌手与专辑") { details=true }) {
                    Text(
                        text = track?.name ?: "未在播放",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track?.artists.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (track != null) key(track.id) { com.kusic.app.ui.components.KusicLikeButton(chrome.isLiked, true, viewModel::toggleLike) }
        }

        PlaybackProgressSection(
                stateFlow = stateFlow,
                onSeekTo = viewModel::seekTo,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = viewModel::cyclePlayMode) {
                    when {
                        heart -> Icon(Icons.Rounded.Favorite,"退出心动模式",tint=Color(0xFFFFADB9))
                        fm -> Icon(Icons.Rounded.Radio,"退出私人 FM",tint=Color(0xFF8BE0E8))
                        else -> AnimatedContent(
                        targetState = chrome.playMode,
                        transitionSpec = {
                            (
                                fadeIn(animationSpec = tween(KusicMotion.FAST_MS)) +
                                    scaleIn(animationSpec = tween(KusicMotion.FAST_MS))
                                ) togetherWith (
                                fadeOut(animationSpec = tween(KusicMotion.FAST_MS)) +
                                    scaleOut(animationSpec = tween(KusicMotion.FAST_MS))
                                )
                        },
                        label = "playModeIcon",
                    ) { mode ->
                        Icon(
                            imageVector = when (mode) {
                                PlayMode.SEQUENTIAL -> Icons.Rounded.Repeat
                                PlayMode.SINGLE_LOOP -> Icons.Rounded.RepeatOne
                                PlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                            },
                            contentDescription = mode.label, tint = Color.White,
                        )
                    }
                    }
                }
                IconButton(onClick = viewModel::playPrevious) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一首", tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
                MorphButton(chrome.isPlaying, viewModel::togglePlayPause)
                IconButton(onClick = viewModel::playNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一首", tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = "播放队列", tint = Color.White,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 18.dp)) {
                TextButton(onClick = { setLyrics(!showLyrics) }, modifier = Modifier.align(Alignment.Center)) {
                    AnimatedContent(showLyrics, label = "viewToggle") { lyrics ->
                        Text(if (lyrics) "封面" else "歌词", color = Color.White)
                    }
                }
                if (showLyrics) {
                    val translation by remember(stateFlow) {
                        stateFlow.map { it.playback.lyrics }.distinctUntilChanged()
                            .map { lines -> lines.any { it.translation.isNotBlank() } }
                    }.collectAsStateWithLifecycle(false)
                    if (translation) {
                        val enabled by remember(stateFlow) { stateFlow.map { it.playback.showTranslation }.distinctUntilChanged() }
                            .collectAsStateWithLifecycle(stateFlow.value.playback.showTranslation)
                        TextButton(onClick = viewModel::toggleTranslation, modifier = Modifier.align(Alignment.CenterEnd)) {
                            Text(if (enabled) "译 ✓" else "译", color = Color.White)
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        )
    }

    if (showQualitySheet) {
        QualityPickerSheet(
            tone = glowColor,
            currentTarget = chrome.targetQuality,
            actualQuality = chrome.actualQuality,
            onSelect = { quality -> viewModel.switchQuality(quality) },
            onDismiss = { showQualitySheet = false },
        )
    }

    if (showQueueSheet) {
        val queue by remember(stateFlow) { stateFlow.map { it.playback.queue }.distinctUntilChanged() }
            .collectAsStateWithLifecycle(stateFlow.value.playback.queue)
        QueueBottomSheet(
            queue = queue,
            heart = heart,
            fm = fm,
            tone = glowColor,
            currentTrackId = track?.id,
            playMode = chrome.playMode,
            onSelectTrack = { selected -> viewModel.selectTrack(selected) },
            onCyclePlayMode = viewModel::cyclePlayMode,
            onDismiss = { showQueueSheet = false },
        )
    }
}

@Composable
private fun PlayerLyricsContent(
    stateFlow: kotlinx.coroutines.flow.StateFlow<PlayerUiState>,
    onSeekTo: (Long) -> Unit,
) {
    val playback by remember(stateFlow) {
        stateFlow.map { it.playback }.distinctUntilChanged { old, new ->
            old.currentTrack?.id == new.currentTrack?.id && old.lyrics === new.lyrics &&
                old.loadingLyrics == new.loadingLyrics && old.showTranslation == new.showTranslation &&
                com.kusic.app.ui.lyricIndex(old.lyrics, old.positionMs) == com.kusic.app.ui.lyricIndex(new.lyrics, new.positionMs)
        }
    }.collectAsStateWithLifecycle(stateFlow.value.playback)
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        if (playback.loadingLyrics) Text("正在载入歌词…")
        else key(playback.currentTrack?.id) {
            LyricView(playback.lyrics,playback.positionMs,playback.showTranslation,onSeekTo,Modifier.fillMaxSize())
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackProgressSection(
    stateFlow: kotlinx.coroutines.flow.StateFlow<PlayerUiState>,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by stateFlow.collectAsStateWithLifecycle()
    val playback = uiState.playback
    val duration = playback.durationMs.coerceAtLeast(1L)
    var isDragging by remember(playback.currentTrack?.id) { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    Column(modifier = modifier) {
        val fraction = ((if (isDragging) dragValue else playback.positionMs.toFloat()) / duration).coerceIn(0f, 1f)
        Slider(
            enabled = playback.durationMs > 0L,
            thumb = { Box(Modifier.size(if(isDragging) 16.dp else 10.dp).background(Color.White, CircleShape)) },
            track = {
                Box(Modifier.fillMaxWidth().height(if(isDragging) 7.dp else 4.dp).clip(CircleShape).background(Color.White.copy(alpha=.24f))) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxSize().background(Color.White))
                }
            },
            value = if (isDragging) {
                dragValue
            } else {
                playback.positionMs.toFloat().coerceIn(0f, duration.toFloat())
            },
            onValueChange = {
                isDragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                isDragging = false
                onSeekTo(dragValue.toLong().coerceIn(0L, duration))
            },
            valueRange = 0f..duration.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(if (isDragging) dragValue.toLong() else playback.positionMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatTime(playback.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}
