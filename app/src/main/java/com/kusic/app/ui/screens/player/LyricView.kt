package com.kusic.app.ui.screens.player
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.graphics.TransformOrigin
import kotlinx.coroutines.flow.first

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kusic.app.model.LyricLine
import com.kusic.app.ui.theme.KusicMotion
import kotlinx.coroutines.delay

@Composable
fun LyricView(
    lyrics: List<LyricLine>,
    positionMs: Long,
    showTranslation: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (lyrics.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "暂无歌词",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val activeIndex = remember(lyrics, positionMs) { com.kusic.app.ui.lyricIndex(lyrics,positionMs) }
    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var manual by remember { mutableStateOf(false) }
    var initial by remember(lyrics,showTranslation) { mutableStateOf(true) }
    val gap = lyrics.getOrNull(activeIndex + 1)?.let { it.timeMs - lyrics[activeIndex].timeMs } ?: 1400L
    val duration = com.kusic.app.ui.lyricDurationMs(gap)
    LaunchedEffect(isDragged) {
        if (isDragged) manual = true
        else if (manual) {
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            delay(1900L)
            manual = false
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val verticalPadding = maxHeight * .44f
        LaunchedEffect(activeIndex, manual, isDragged, showTranslation, maxHeight, lyrics) {
            if (manual || isDragged) return@LaunchedEffect
            withFrameNanos { }
            val jump = initial || listState.layoutInfo.visibleItemsInfo.none { it.index == activeIndex }
            if (jump) listState.scrollToItem(activeIndex)
            val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                ?: return@LaunchedEffect
            val delta = row.offset + row.size / 2f
            if (jump) listState.scrollBy(delta) else listState.animateScrollBy(delta, tween(duration))
            initial = false
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.14f to Color.Black,
                            0.86f to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
            contentPadding = PaddingValues(top = verticalPadding, bottom = maxHeight * .56f),
        ) {
            itemsIndexed(
                items = lyrics,
                key = { index, line -> "${index}_${line.timeMs}" },
            ) { index, line ->
                val isActive = index == activeIndex
                val textColor by animateColorAsState(
                    targetValue = if (isActive) {
                        Color.White
                    } else {
                        Color.White.copy(alpha = when (kotlin.math.abs(activeIndex-index)) { 1 -> .52f; 2 -> .36f; else -> .24f })
                    },
                    animationSpec = tween(minOf(180, duration)),
                    label = "lyricColor",
                )
                val lineScale by animateFloatAsState(
                    targetValue = if (isActive) 1.055f else .91f,
                    animationSpec = tween(minOf(230, duration)),
                    label = "lyricScale",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f,.5f)
                            scaleX = lineScale
                            scaleY = lineScale
                        }
                        .clickable {
                            manual = false
                            onSeekTo(line.timeMs)
                        }
                        .padding(horizontal = 29.dp, vertical = 11.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = line.text,
                        fontSize = 25.sp,
                        lineHeight = 34.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        textAlign = TextAlign.Start,
                    )
                    if (showTranslation && line.translation.isNotBlank()) {
                        Text(
                            text = line.translation,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            color = if (isActive) {
                                Color.White.copy(alpha = .87f)
                            } else {
                                textColor
                            },
                            textAlign = TextAlign.Start,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
