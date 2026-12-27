package com.kusic.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.model.Playlist
import com.kusic.app.ui.components.KusicImage
import com.kusic.app.ui.components.PlaylistRowSkeleton
import com.kusic.app.ui.screens.catalog.AlbumTile
import com.kusic.app.ui.theme.KusicShapes
import com.kusic.app.ui.theme.LocalDarkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    home: HomeViewModel,
    state: HomeUiState,
    openAlbum: (Long) -> Unit,
    settings: () -> Unit,
    recent: () -> Unit,
    openPlaylist: (Playlist) -> Unit,
    login: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val user = state.user
    val favorite = state.myPlaylists.firstOrNull { it.favorites }
    val playlists = state.myPlaylists.filterNot { it.favorites }
    PullToRefreshBox(state.isLoading, home::loadAndRefresh, Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item("profile") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (user != null) KusicImage(user.avatarUrl, null, Modifier.size(44.dp), shape = CircleShape)
                    Column(Modifier.weight(1f)) {
                        Text("我的", style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
                        if (user != null) Text(user.nickname, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = settings) { Icon(Icons.Rounded.Settings, "设置") }
                }
            }
            if (user == null && !state.isLoading) item("login") {
                Surface(onClick = login, shape = KusicShapes.medium, color = colors.primaryContainer,
                    modifier = Modifier.padding(horizontal = 18.dp)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("登录网易云，查看歌单与收藏", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Icon(Icons.Rounded.ChevronRight, "登录")
                    }
                }
            }
            if (favorite != null) item("favorites") {
                val palette = LocalDarkPalette.current
                val base = palette.onPrimary
                val count by home.favoriteCount.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(132.dp).clip(KusicShapes.large)
                    .background(base).clickable { openPlaylist(favorite) }) {
                    KusicImage(favorite.thumbCoverUrl, null, Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(1f))
                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                        0f to palette.primaryContainer, .56f to base, 1f to base.copy(alpha = .2f))))
                    Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Favorite, null, tint = Color(0xFFFFADB9))
                        Text("我喜欢的音乐", color = Color.White, style = MaterialTheme.typography.titleLarge)
                        Text("${count ?: favorite.trackCount} 首歌曲", color = Color.White.copy(alpha = .8f),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item("recent") {
                Surface(onClick = recent, shape = KusicShapes.medium, color = colors.surfaceContainer,
                    modifier = Modifier.padding(horizontal = 18.dp).padding(top = 14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.History, null, tint = colors.primary)
                        Text("最近播放", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
                    }
                }
            }
            if (state.albums.isNotEmpty() || state.albumsFailed) item("albums") {
                SectionHeading("收藏专辑")
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(state.albums, key = { it.id }) { album -> AlbumTile(album, Modifier.width(132.dp), openAlbum) }
                    if (state.albumsFailed || state.nextAlbum != null) item("more") {
                        TextButton(enabled = !state.albumsLoading, onClick = { home.loadAlbums(state.nextAlbum == null) }) {
                            Text(when {
                                state.albumsLoading -> "加载中…"
                                state.albumsFailed -> "加载失败，重试"
                                else -> "更多专辑"
                            })
                        }
                    }
                }
            }
            if (user != null) {
                item("playlists") { SectionHeading("我的歌单") }
                if (playlists.isEmpty()) {
                    if (state.isLoading) items(3) { PlaylistRowSkeleton() }
                    else item { Text("暂无其他歌单", Modifier.padding(horizontal = 18.dp), color = colors.onSurfaceVariant) }
                }
                items(playlists, key = { it.id }) { playlist ->
                    Row(Modifier.fillMaxWidth().clickable { openPlaylist(playlist) }.padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KusicImage(playlist.thumbCoverUrl, null, Modifier.size(56.dp), shape = KusicShapes.small)
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val owner = if (playlist.isMine || playlist.creatorName.isBlank()) "" else " · ${playlist.creatorName}"
                            Text("${playlist.trackCount} 首$owner", style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
