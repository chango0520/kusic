package com.kusic.app.ui.screens.player

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.kusic.app.model.PlayMode
import com.kusic.app.ui.components.QualityPickerSheet
import com.kusic.app.ui.components.QueueBottomSheet

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = viewModel(),
    onBack: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback = state.playback
    val context = LocalContext.current

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQualitySheet by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "返回",
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playback.currentTrack?.name ?: "未在播放",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = playback.currentTrack?.artists.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = viewModel::toggleTranslation) {
                Text(
                    text = "译",
                    color = if (playback.showTranslation) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            val badge = (playback.actualQuality ?: playback.targetQuality).badgeText
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showQualitySheet = true },
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val track = playback.currentTrack
            if (track == null) {
                Text(
                    text = "暂无播放",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (showLyrics) {
                LyricView(
                    lyrics = playback.lyrics,
                    positionMs = playback.positionMs,
                    showTranslation = playback.showTranslation,
                    onSeekTo = viewModel::seekTo,
                    modifier = Modifier.fillMaxSize(),
                )
                TextButton(
                    onClick = { showLyrics = false },
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Text("封面")
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { showLyrics = true },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    AsyncImage(
                        model = track.largeCoverUrl,
                        contentDescription = track.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(260.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Spacer(Modifier.size(12.dp))
                    Text(
                        text = "点击封面查看歌词",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (playback.isBuffering) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }

        playback.errorMessage?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        val duration = playback.durationMs.coerceAtLeast(1L)
        var isDragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableFloatStateOf(0f) }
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
                viewModel.seekTo(dragValue.toLong())
            },
            valueRange = 0f..duration.toFloat(),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatTime(playback.positionMs), style = MaterialTheme.typography.labelSmall)
            Text(formatTime(playback.durationMs), style = MaterialTheme.typography.labelSmall)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = viewModel::cyclePlayMode) {
                Icon(
                    imageVector = when (playback.playMode) {
                        PlayMode.SEQUENTIAL -> Icons.Rounded.Repeat
                        PlayMode.SINGLE_LOOP -> Icons.Rounded.RepeatOne
                        PlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                    },
                    contentDescription = playback.playMode.label,
                )
            }
            IconButton(onClick = viewModel::playPrevious) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "上一首",
                )
            }
            IconButton(
                onClick = viewModel::togglePlayPause,
                modifier = Modifier.size(64.dp),
            ) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playback.isPlaying) "暂停" else "播放",
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = viewModel::playNext) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "下一首",
                )
            }
            IconButton(onClick = viewModel::toggleLike) {
                Icon(
                    imageVector = if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (state.isLiked) "取消喜欢" else "喜欢",
                    tint = if (state.isLiked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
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

    if (showQualitySheet) {
        QualityPickerSheet(
            currentTarget = playback.targetQuality,
            actualQuality = playback.actualQuality,
            onSelect = { quality ->
                viewModel.switchQuality(quality)
                showQualitySheet = false
            },
            onDismiss = { showQualitySheet = false },
        )
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            queue = playback.queue,
            currentTrackId = playback.currentTrack?.id,
            playMode = playback.playMode,
            onSelectTrack = { track ->
                viewModel.selectTrack(track)
                showQueueSheet = false
            },
            onCyclePlayMode = viewModel::cyclePlayMode,
            onDismiss = { showQueueSheet = false },
        )
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
}
