package com.kusic.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.model.Playlist
import com.kusic.app.ui.components.*
import com.kusic.app.ui.theme.KusicShapes
import com.kusic.app.ui.theme.LocalDarkPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    home: HomeViewModel,
    state: HomeUiState,
    openPlayer: () -> Unit,
    openDaily: () -> Unit,
    openPlaylist: (Playlist) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val playback = container.playbackController
    val playing by remember(playback) {
        playback.state.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null to false)
    val likes by container.favorites.ids.collectAsStateWithLifecycle()
    PullToRefreshBox(state.isLoading, home::loadAndRefresh, Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp)) {
            item("discover") {
                DiscoverHeader(state.user?.nickname, state.fmLoading, openDaily) {
                    scope.launch { if (home.startFm()) openPlayer() }
                }
            }
            item("playlists") {
                SectionHeading("推荐歌单")
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    when {
                        state.discoverPlaylists.isNotEmpty() -> items(state.discoverPlaylists, key = { it.id }) { playlist ->
                            PlaylistCard(playlist, onClick = { openPlaylist(playlist) })
                        }
                        state.isLoading -> items(3) { PlaylistCardSkeleton() }
                        else -> item { TextButton(onClick = home::loadAndRefresh) { Text("暂无推荐，点击刷新") } }
                    }
                }
            }
            if (state.newSongs.isNotEmpty()) {
                item("new") { SectionHeading("新歌速递") }
                items(state.newSongs, key = { "song:${it.id}" }) { song ->
                    TrackRow(song, isCurrent = playing.first == song.id, isPlaying = playing.second, liked = song.id in likes,
                        onClick = { playback.playFromRow(song, state.newSongs, 0L); openPlayer() },
                        onToggleLike = { container.favorites.toggle(song.id, onMessage) })
                }
            }
        }
    }
}

@Composable
private fun DiscoverHeader(nickname: String?, fmLoading: Boolean, openDaily: () -> Unit, startFm: () -> Unit) {
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LifecycleResumeEffect(Unit) {
        val clock = scope.launch {
            while (true) {
                now = LocalDateTime.now()
                delay((3600L - now.toLocalTime().toSecondOfDay() % 3600) * 1000)
            }
        }
        onPauseOrDispose { clock.cancel() }
    }
    val greeting = remember(now, nickname) { homeGreeting(now, nickname) }
    val colors = MaterialTheme.colorScheme
    val palette = LocalDarkPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Text(greeting.title, style = MaterialTheme.typography.headlineMedium, color = colors.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(greeting.prompt, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        FeatureCard("每日推荐", "今日精选", palette.onPrimary, palette.primaryContainer, true, openDaily) {
            Text(now.dayOfMonth.toString().padStart(2, '0'), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        FeatureCard("私人 FM", if (fmLoading) "正在开启…" else "无限漫游",
            palette.onSecondary, palette.secondaryContainer, !fmLoading, startFm) {
            if (fmLoading) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Radio, null, Modifier.size(28.dp), tint = Color.White)
        }
    }
}

@Composable
private fun FeatureCard(title: String, subtitle: String, start: Color, end: Color, enabled: Boolean,
                        click: () -> Unit, icon: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(KusicShapes.large).background(Brush.horizontalGradient(listOf(start, end)))
        .clickable(enabled = enabled, onClick = click).heightIn(min = 112.dp).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(56.dp).background(Color.White.copy(alpha = .15f), KusicShapes.medium),
            contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .84f), maxLines = 1)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = .8f))
    }
}

@Composable
internal fun SectionHeading(title: String) {
    Text(title, Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 22.dp, bottom = 12.dp),
        style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
}
