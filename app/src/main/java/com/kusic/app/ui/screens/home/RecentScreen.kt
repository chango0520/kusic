package com.kusic.app.ui.screens.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.model.Track
import com.kusic.app.ui.components.TrackRow
import com.kusic.app.ui.components.TrackRowSkeleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun RecentScreen(container: AppContainer, back: () -> Unit, openPlayer: () -> Unit, login: () -> Unit) {
    val user by container.authRepository.user.collectAsStateWithLifecycle()
    val uid = user?.userId
    val local by container.recent.songs.collectAsStateWithLifecycle()
    val likes by container.favorites.ids.collectAsStateWithLifecycle()
    val playback = container.playbackController
    val playing by remember(playback) {
        playback.state.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null to false)
    val scope = rememberCoroutineScope()
    val snacks = remember { SnackbarHostState() }
    var cloud by rememberSaveable { mutableStateOf(false) }
    var remote by remember(uid) { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember(uid) { mutableStateOf(false) }
    var failed by remember(uid) { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var confirm by remember(uid) { mutableStateOf(false) }
    val songs = if (cloud) remote else local
    val localScroll = rememberLazyListState()
    val cloudScroll = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(uid, cloud, refresh) {
        if (!cloud || uid == null) return@LaunchedEffect
        loading = true
        failed = false
        try {
            val result = container.catalog.recentSongs()
            if (uid == container.authRepository.user.value?.userId) remote = result
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("清空本机记录？") },
        text = { Text("仅清空当前账号在本机的最近播放，不影响网易云记录、收藏和队列。") },
        confirmButton = { TextButton(onClick = { container.recent.clear(); confirm = false }) { Text("清空") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
    )
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(64.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = back) { Icon(Icons.Rounded.ArrowBack, "返回") }
                Text("最近播放", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                if (cloud && uid != null) IconButton(enabled = !loading, onClick = { refresh++ }) {
                    Icon(Icons.Rounded.Refresh, "刷新网易云记录")
                } else if (!cloud && songs.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("清空") }
            }
            Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(!cloud, { cloud = false }, { Text("本机") })
                FilterChip(cloud, { cloud = true }, { Text("网易云") })
            }
            if (cloud && loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(state = if (cloud) cloudScroll else localScroll, contentPadding = PaddingValues(bottom = 96.dp)) {
                when {
                    cloud && uid == null -> item {
                        TextButton(onClick = login, modifier = Modifier.fillMaxWidth()) { Text("登录后查看网易云最近播放") }
                    }
                    cloud && failed -> item {
                        TextButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("同步失败，点击重试") }
                    }
                    cloud && loading && songs.isEmpty() -> items(5) { TrackRowSkeleton() }
                    songs.isEmpty() -> item {
                        Text(if (cloud) "网易云暂无播放记录" else "在这台设备上听过的歌曲会显示在这里。",
                            Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                items(songs, key = { it.id }) { song ->
                    TrackRow(song, isCurrent = playing.first == song.id, isPlaying = playing.second, liked = song.id in likes,
                        onClick = { playback.playFromRow(song, songs, 0L); openPlayer() },
                        onToggleLike = { container.favorites.toggle(song.id) { scope.launch { snacks.showSnackbar(it) } } })
                }
            }
        }
        SnackbarHost(snacks, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
    }
}
