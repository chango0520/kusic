package com.kusic.app.ui.screens.daily

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.model.Track
import com.kusic.app.ui.components.TrackRow
import com.kusic.app.ui.components.TrackRowSkeleton
import com.kusic.app.ui.theme.KusicShapes
import com.kusic.app.ui.theme.LocalDarkPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate

@Composable
fun DailyRecommendScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val controller = container.playbackController
    val user by container.authRepository.user.collectAsStateWithLifecycle()
    val likes by container.favorites.ids.collectAsStateWithLifecycle()
    val playing by remember(controller) {
        controller.state.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null to false)

    var tracks by remember(user?.userId) { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember(user?.userId) { mutableStateOf(true) }
    var failed by remember(user?.userId) { mutableStateOf(false) }
    var attempt by remember(user?.userId) { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val snacks = remember { SnackbarHostState() }
    val today = remember { LocalDate.now() }

    LaunchedEffect(message) {
        message?.let {
            snacks.showSnackbar(it)
            message = null
        }
    }

    LaunchedEffect(user?.userId, attempt) {
        loading = true
        failed = false
        try {
            val fresh = container.catalog.dailyRecommendations()
            tracks = fresh
            loading = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loading = false
            failed = tracks.isEmpty()
            if (tracks.isNotEmpty()) message = "刷新失败，请检查网络"
        }
    }

    val colors = MaterialTheme.colorScheme
    val palette = LocalDarkPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(64.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.background(colors.surfaceContainerHigh, RoundedCornerShape(16.dp)),
                ) {
                    Icon(Icons.Rounded.ArrowBack, "返回")
                }
                Surface(shape = CircleShape, color = colors.surfaceContainerHigh) {
                    Text(
                        "每日推荐",
                        Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 108.dp),
            ) {
                item(key = "hero") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(KusicShapes.large)
                            .background(
                                Brush.linearGradient(
                                    listOf(palette.onPrimary, palette.primaryContainer)
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "${today.monthValue}月",
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.78f),
                                    )
                                    Text(
                                        today.dayOfMonth.toString().padStart(2, '0'),
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "每日推荐",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                                Text(
                                    if (user?.isLoggedIn == true) "根据你的听歌口味每日更新" else "登录后获取专属每日推荐",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                )
                            }
                        }
                    }
                }
                item(key = "play") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (tracks.isEmpty()) "推荐歌曲" else "推荐歌曲 · ${tracks.size}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Button(
                            enabled = tracks.isNotEmpty(),
                            onClick = {
                                controller.playTrack(tracks.first(), tracks, 0L)
                                onOpenPlayer()
                            },
                            shape = KusicShapes.extraLarge,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("播放全部")
                        }
                    }
                }
                when {
                    loading && tracks.isEmpty() -> {
                        items(8) { TrackRowSkeleton() }
                    }
                    failed -> {
                        item(key = "retry") {
                            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                TextButton(onClick = { attempt++ }) { Text("加载失败，点击重试") }
                            }
                        }
                    }
                    tracks.isEmpty() -> {
                        item(key = "empty") {
                            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                Text("暂无推荐歌曲", color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    else -> {
                        items(tracks, key = { it.id }) { song ->
                            TrackRow(
                                track = song,
                                isCurrent = playing.first == song.id,
                                isPlaying = playing.first == song.id && playing.second,
                                liked = song.id in likes,
                                onClick = {
                                    controller.playFromRow(song, tracks, 0L)
                                    onOpenPlayer()
                                },
                                onToggleLike = {
                                    container.favorites.toggle(song.id) { message = it }
                                },
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snacks, Modifier.align(Alignment.BottomCenter).padding(bottom = 92.dp))
    }
}
