package com.kusic.app.ui.screens.player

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
    viewModel: PlayerViewModel = viewModel(),
    onBack: () -> Unit = {},
) {
    val stateFlow = viewModel.state
    val chromeFlow = remember(stateFlow) {
        stateFlow.map { uiState ->
            val playback = uiState.playback
            PlayerChromeState(
                track = playback.currentTrack,
                isPlaying = playback.isPlaying,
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
            isPlaying = playback.isPlaying,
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

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQualitySheet by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val heartScale = remember { Animatable(1f) }

    LaunchedEffect(chrome.message) {
        chrome.message?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(chrome.errorMessage) {
        chrome.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val glowColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.maxDimension * 0.75f,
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
                    .height(56.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "收起播放器",
                    )
                }
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "正在播放",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                            onToggleTranslation = viewModel::toggleTranslation,
                            onShowCover = { showLyrics = false },
                        )
                    } else {
                        CoverContent(
                            track = track,
                            isPlaying = chrome.isPlaying,
                            isBuffering = chrome.isBuffering,
                            trialEndSec = chrome.trialEndSec,
                            onClick = { showLyrics = true },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            heartScale.snapTo(0.82f)
                            heartScale.animateTo(1f, KusicMotion.bouncySpring())
                        }
                        viewModel.toggleLike()
                    },
                    enabled = track != null,
                ) {
                    Icon(
                        imageVector = if (chrome.isLiked) {
                            Icons.Rounded.Favorite
                        } else {
                            Icons.Rounded.FavoriteBorder
                        },
                        contentDescription = if (chrome.isLiked) "取消喜欢" else "喜欢",
                        tint = if (chrome.isLiked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.graphicsLayer {
                            scaleX = heartScale.value
                            scaleY = heartScale.value
                        },
                    )
                }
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
                    .padding(top = 8.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = viewModel::cyclePlayMode) {
                    AnimatedContent(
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
                            contentDescription = mode.label,
                        )
                    }
                }
                IconButton(onClick = viewModel::playPrevious) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一首",
                        modifier = Modifier.size(32.dp),
                    )
                }
                val playShapeRadius by animateDpAsState(
                    targetValue = if (chrome.isPlaying) 22.dp else 36.dp,
                    animationSpec = KusicMotion.crispSpring(),
                    label = "playButtonShape",
                )
                val playShape = RoundedCornerShape(playShapeRadius)
                Surface(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(playShape)
                        .clickable(onClick = viewModel::togglePlayPause),
                    shape = playShape,
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = chrome.isPlaying,
                            transitionSpec = {
                                (
                                    scaleIn(animationSpec = tween(KusicMotion.FAST_MS)) +
                                        fadeIn(animationSpec = tween(KusicMotion.FAST_MS))
                                    ) togetherWith (
                                    scaleOut(animationSpec = tween(KusicMotion.FAST_MS)) +
                                        fadeOut(animationSpec = tween(KusicMotion.FAST_MS))
                                    )
                            },
                            label = "bigPlayPause",
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) {
                                    Icons.Rounded.Pause
                                } else {
                                    Icons.Rounded.PlayArrow
                                },
                                contentDescription = if (playing) "暂停" else "播放",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = viewModel::playNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = "播放队列",
                    )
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
            currentTarget = chrome.targetQuality,
            actualQuality = chrome.actualQuality,
            onSelect = { quality -> viewModel.switchQuality(quality) },
            onDismiss = { showQualitySheet = false },
        )
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            queue = stateFlow.value.playback.queue,
            currentTrackId = track?.id,
            playMode = chrome.playMode,
            onSelectTrack = { selected -> viewModel.selectTrack(selected) },
            onCyclePlayMode = viewModel::cyclePlayMode,
            onDismiss = { showQueueSheet = false },
        )
    }
}

@Composable
private fun CoverContent(
    track: Track?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    trialEndSec: Int?,
    onClick: () -> Unit,
) {
    if (track == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "暂无播放",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val coverSize = minOf(
            maxWidth * 0.80f,
            320.dp,
            (maxHeight - 72.dp).coerceAtLeast(140.dp),
        )
        val coverScale by animateFloatAsState(
            targetValue = if (isPlaying) 1.0f else 0.90f,
            animationSpec = KusicMotion.crispSpring(),
            label = "coverScale",
        )
        val coverShadow by animateDpAsState(
            targetValue = if (isPlaying) 16.dp else 4.dp,
            animationSpec = KusicMotion.crispSpring(),
            label = "coverShadow",
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(coverSize)
                    .graphicsLayer {
                        scaleX = coverScale
                        scaleY = coverScale
                    },
            ) {
                KusicImage(
                    model = track.largeCoverUrl,
                    contentDescription = track.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(coverShadow, KusicShapes.large),
                    shape = KusicShapes.large,
                )
                if (isBuffering) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = Color.White,
                            strokeWidth = 3.dp,
                        )
                    }
                }
            }
            if (trialEndSec != null && trialEndSec > 0) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = KusicShapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = "VIP 试听 ${trialEndSec} 秒",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerLyricsContent(
    stateFlow: kotlinx.coroutines.flow.StateFlow<PlayerUiState>,
    onSeekTo: (Long) -> Unit,
    onToggleTranslation: () -> Unit,
    onShowCover: () -> Unit,
) {
    val uiState by stateFlow.collectAsStateWithLifecycle()
    val playback = uiState.playback
    Box(modifier = Modifier.fillMaxSize()) {
        LyricView(
            lyrics = playback.lyrics,
            positionMs = playback.positionMs,
            showTranslation = playback.showTranslation,
            onSeekTo = onSeekTo,
            modifier = Modifier.fillMaxSize(),
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier
                    .clip(KusicShapes.extraLarge)
                    .clickable(onClick = onToggleTranslation),
                shape = KusicShapes.extraLarge,
                color = if (playback.showTranslation) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Text(
                    text = "译",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (playback.showTranslation) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            Surface(
                modifier = Modifier
                    .clip(KusicShapes.extraLarge)
                    .clickable(onClick = onShowCover),
                shape = KusicShapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = "封面",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaybackProgressSection(
    stateFlow: kotlinx.coroutines.flow.StateFlow<PlayerUiState>,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by stateFlow.collectAsStateWithLifecycle()
    val playback = uiState.playback
    val duration = playback.durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    Column(modifier = modifier) {
        Slider(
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
                onSeekTo(dragValue.toLong())
            },
            valueRange = 0f..duration.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(playback.positionMs),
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
