package com.kusic.app.ui.components
import androidx.compose.foundation.layout.size

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kusic.app.model.PlayMode
import com.kusic.app.model.Track
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    queue: List<Track>,
    currentTrackId: Long?,
    playMode: PlayMode,
    onSelectTrack: (Track) -> Unit,
    onCyclePlayMode: () -> Unit,
    tone: Color,
    heart: Boolean,
    fm: Boolean = false,
    onDismiss: () -> Unit,
) {
    val (sheetColor, accent) = albumSheetColors(tone)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }

    fun dismissAnimated() {
        if (dismissing) return
        dismissing = true
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismiss()
        }
    }

    val listState = rememberLazyListState()
    val currentIndex = queue.indexOfFirst { it.id == currentTrackId }
    LaunchedEffect(Unit) {
        if (currentIndex > 0) {
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = { dismissAnimated() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = sheetColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        heart -> "心动 · ${queue.size} 首"
                        fm -> "私人 FM · ${queue.size} 首"
                        else -> "播放队列 · ${queue.size} 首"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { if (heart || fm) dismissAnimated(); onCyclePlayMode() }) {
                    Text(when { heart -> "退出心动"; fm -> "退出 FM"; else -> playMode.label }, color = accent)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { i, track -> "${track.id}:$i" },
                ) { index, track ->
                    val isCurrent = track.id == currentTrackId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectTrack(track)
                                dismissAnimated()
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCurrent) {
                            accent.copy(alpha = .14f)
                        } else {
                            Color.Transparent
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KusicImage(track.thumbCoverUrl,null,Modifier.padding(end=12.dp).size(40.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isCurrent) {
                                        accent
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = track.artists,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isCurrent) Text("当前",style=MaterialTheme.typography.labelSmall,color=accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun albumSheetColors(tone: Color): Pair<Color, Color> {
    val base = MaterialTheme.colorScheme.surface
    val dark = base.luminance() < .35f
    val sheetColor = androidx.compose.ui.graphics.lerp(base, tone, if (dark) .40f else .09f)
    val accent = androidx.compose.ui.graphics.lerp(tone, if (dark) Color.White else Color.Black, if (dark) .68f else .23f)
    return sheetColor to accent
}
