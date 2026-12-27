package com.kusic.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.R
import com.kusic.app.model.Playlist
import com.kusic.app.model.Track
import com.kusic.app.ui.components.*
import com.kusic.app.ui.theme.KusicShapes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    home: HomeViewModel,
    state: HomeUiState,
    openPlayer: () -> Unit,
    openDaily: () -> Unit,
    openRecent: () -> Unit,
    openPlaylist: (Playlist) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val recent by home.recent.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val playback = container.playbackController
    val playing by remember(playback) {
        playback.state.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null to false)
    val likes by container.favorites.ids.collectAsStateWithLifecycle()
    val snacks = remember { SnackbarHostState() }
    PullToRefreshBox(state.isLoading, home::loadAndRefresh, Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp)) {
            item("brand") {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(32.dp).background(Brush.linearGradient(listOf(Color(0xFF879CFF), Color(0xFF4346B5))), KusicShapes.small)) {
                        Icon(painterResource(R.drawable.kusic_mark), null, Modifier.fillMaxSize().graphicsLayer {
                            scaleX = 1.5f; scaleY = 1.5f
                        }, tint = Color.White)
                    }
                    Text("Kusic", style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
                }
            }
            item("discover") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FeatureCard("每日推荐", "今日精选", listOf(Color(0xFF34366B), Color(0xFF6465B2)), true, openDaily) {
                        Text(LocalDate.now().dayOfMonth.toString().padStart(2, '0'), fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    FeatureCard("私人 FM", if (state.fmLoading) "正在开启…" else "无限漫游",
                        listOf(Color(0xFF164049), Color(0xFF317678)), !state.fmLoading,
                        { scope.launch { if (home.startFm()) openPlayer() } }) {
                        if (state.fmLoading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Radio, null, tint = Color.White)
                    }
                }
            }
            if (recent.isNotEmpty()) item("resume") {
                SectionHeading("最近播放", openRecent)
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(recent.take(6), key = { it.id }) { song ->
                        RecentTile(song) {
                            playback.playFromRow(song, recent, 0L)
                            openPlayer()
                        }
                    }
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
                        onToggleLike = { container.favorites.toggle(song.id) { scope.launch { snacks.showSnackbar(it) } } })
                }
            }
        }
        SnackbarHost(snacks, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
    }
}

@Composable
private fun RowScope.FeatureCard(title: String, subtitle: String, gradient: List<Color>, enabled: Boolean,
                                 click: () -> Unit, icon: @Composable () -> Unit) {
    Row(Modifier.weight(1f).clip(KusicShapes.medium).background(Brush.linearGradient(gradient))
        .clickable(enabled = enabled, onClick = click).padding(horizontal = 12.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(38.dp).background(Color.White.copy(alpha = .15f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) { icon() }
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .84f), maxLines = 1)
        }
    }
}

@Composable
internal fun SectionHeading(title: String, open: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (open == null) Modifier else Modifier.clickable(onClick = open))
        .padding(horizontal = 18.dp).padding(top = 22.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        if (open != null) Icon(Icons.Rounded.ChevronRight, "查看全部", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecentTile(song: Track, click: () -> Unit) {
    Column(Modifier.width(112.dp).clickable(onClick = click)) {
        KusicImage(song.thumbCoverUrl, null, Modifier.size(112.dp), shape = KusicShapes.medium)
        Spacer(Modifier.height(8.dp))
        Text(song.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(song.artists, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
