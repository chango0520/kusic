package com.kusic.app.ui.screens.home
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Color

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.model.Playlist
import com.kusic.app.model.UserProfile
import com.kusic.app.ui.components.KusicImage
import com.kusic.app.ui.components.PlaylistCard
import com.kusic.app.ui.components.PlaylistCardSkeleton
import com.kusic.app.ui.components.PlaylistRowSkeleton
import com.kusic.app.ui.theme.KusicShapes
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = viewModel(),
    onOpenPlayer: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenDaily: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenPlaylist: (Playlist) -> Unit = {},
    onOpenLogin: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) AlertDialog(onDismissRequest={confirmClear=false},title={Text("清空最近播放？")},
        text={Text("只清空本机当前账号的记录，不影响收藏和播放队列。")},
        confirmButton={ TextButton(onClick={viewModel.clearRecent();confirmClear=false}) { Text("清空") } },
        dismissButton={ TextButton(onClick={confirmClear=false}) { Text("取消") } })
    LaunchedEffect(Unit) { viewModel.onVisible() }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearError()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = state.isLoading,
            onRefresh = viewModel::loadAndRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = navBottom + 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    HomeHeader(
                        user = state.user,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(top = 12.dp),
                    )
                }
                item {
                    SearchEntry(
                        onClick = onOpenSearch,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    )
                }
                item(key = "discover_quick") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(84.dp)
                                .clip(KusicShapes.large)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF232B52), Color(0xFF3E478A))
                                    )
                                )
                                .clickable(onClick = onOpenDaily)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = today.dayOfMonth.toString().padStart(2, '0'),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "每日推荐",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "今日精选",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.76f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(84.dp)
                                .clip(KusicShapes.large)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF1A343E), Color(0xFF2D5968))
                                    )
                                )
                                .clickable(enabled = !state.fmLoading) {
                                    scope.launch {
                                        if (viewModel.startFm()) onOpenPlayer()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (state.fmLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Radio,
                                            contentDescription = null,
                                            tint = Color.White,
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "私人 FM",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (state.fmLoading) "正在开启…" else "无限漫游",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.76f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                val favorite = state.myPlaylists.firstOrNull { it.favorites }
                if (favorite != null || state.albums.isNotEmpty() || state.albumsFailed) {
                    item(key = "library:${state.user?.userId}:${favorite?.id}") {
                        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal=18.dp),horizontalArrangement=Arrangement.SpaceBetween,
                                verticalAlignment=Alignment.CenterVertically) {
                                Text("我的音乐",style=MaterialTheme.typography.titleMedium)
                                if (state.albums.isNotEmpty()) Text("收藏专辑 ›",style=MaterialTheme.typography.bodySmall,
                                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val teaser = state.albums.isNotEmpty() || state.albumsFailed
                                val heroWidth = if(teaser) (maxWidth * .72f).coerceAtMost(340.dp) else maxWidth-36.dp
                                val shelfHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
                                    maxOf(174.dp, 134.dp + 40.sp.toDp())
                                }
                                LazyRow(modifier=Modifier.height(shelfHeight), horizontalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(horizontal=18.dp)) {
                                    if (favorite!=null) item(key="likes") {
                                        Box(Modifier.width(heroWidth).height(shelfHeight).clip(KusicShapes.large)
                                            .background(Color(0xFF181D32)).clickable { onOpenPlaylist(favorite) }) {
                                            KusicImage(favorite.thumbCoverUrl, null, modifier=Modifier.align(Alignment.CenterEnd).fillMaxWidth(.7f).fillMaxHeight())
                                            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF181D32),Color(0xDD181D32),Color.Transparent))))
                                            Column(Modifier.align(Alignment.CenterStart).padding(18.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Rounded.Favorite,null, tint=Color(0xFFFFADB9))
                                                Text("我喜欢的音乐",color=Color.White,style=MaterialTheme.typography.titleLarge)
                                                val count by viewModel.favoriteCount.collectAsStateWithLifecycle()
                                                Text("${count ?: favorite.trackCount} 首歌曲  ›",color=Color.White)
                                            }
                                        }
                                    }
                                    items(state.albums,key={"album:${it.id}"}) { album ->
                                        com.kusic.app.ui.screens.catalog.AlbumTile(album,Modifier.width(124.dp),onOpenAlbum)
                                    }
                                    if (state.albumsFailed || state.nextAlbum!=null) item(key="more") {
                                        Box(Modifier.height(164.dp),contentAlignment=Alignment.Center) {
                                            TextButton(enabled=!state.albumsLoading,onClick={viewModel.loadAlbums(state.nextAlbum==null)}) {
                                                Text(when { state.albumsLoading -> "加载中…"; state.albumsFailed -> "重试收藏专辑"; else -> "更多专辑" })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.myPlaylists.isEmpty()) item {
                    MyPlaylistsSection(state, onOpenPlaylist, onOpenLogin, Modifier.padding(horizontal = 16.dp))
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "推荐歌单",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        when {
                            state.isLoading && state.discoverPlaylists.isEmpty() -> {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                ) {
                                    items(3) { PlaylistCardSkeleton() }
                                }
                            }
                            state.discoverPlaylists.isEmpty() -> {
                                Text(
                                    text = "暂无推荐",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                            else -> {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                ) {
                                    items(state.discoverPlaylists, key = { it.id }) { playlist ->
                                        PlaylistCard(
                                            playlist = playlist,
                                            onClick = { onOpenPlaylist(playlist) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item(key="recent") {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).height(44.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                            Text("最近播放", style=MaterialTheme.typography.titleMedium)
                            if (recent.isNotEmpty()) TextButton(onClick={confirmClear=true}) { Text("清空") }
                        }
                        if (recent.isEmpty()) Text("播放过的歌曲会显示在这里，仅保存在本机。",
                            Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(recent,key={ "recent:${it.id}" }) { song ->
                    com.kusic.app.ui.components.TrackRow(track=song,onClick={viewModel.playRecent(song);onOpenPlayer()})
                }
                val others = state.myPlaylists.filterNot { it.favorites }
                if (others.isNotEmpty()) item { Text("我的歌单", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp)) }
                items(others, key = { "mine${it.id}" }) { playlist ->
                    Box(Modifier.padding(horizontal = 16.dp)) { PlaylistRowItem(playlist = playlist, onClick = { onOpenPlaylist(playlist) }) }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 88.dp),
        )
    }
}

@Composable
private fun HomeHeader(
    user: UserProfile?,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val loggedIn = user != null && user.isLoggedIn
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).background(Brush.linearGradient(listOf(Color(0xFF879CFF),Color(0xFF4346B5))), KusicShapes.small), contentAlignment = Alignment.Center) {
            Icon(androidx.compose.ui.res.painterResource(com.kusic.app.R.drawable.kusic_mark), null, Modifier.size(34.dp).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }, tint = Color.White)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Kusic",
            style = MaterialTheme.typography.headlineMedium,
            letterSpacing = (-0.5).sp,
            modifier = Modifier.weight(1f),
        )
        Box {
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClickLabel = "打开设置", onClick = onOpenSettings),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val avatarUrl = user?.avatarUrl.orEmpty()
                    if (avatarUrl.isNotBlank()) {
                        KusicImage(
                            model = avatarUrl,
                            contentDescription = "打开设置",
                            modifier = Modifier.size(32.dp),
                            shape = CircleShape,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (!loggedIn) Text(
                        text = user?.nickname?.takeIf { it.isNotBlank() } ?: "登录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 96.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchEntry(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(KusicShapes.extraLarge)
            .clickable(onClick = onClick),
        shape = KusicShapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "搜索歌曲、歌手或专辑",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MyPlaylistsSection(
    state: HomeUiState,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val user = state.user
    val loggedIn = user != null && user.isLoggedIn
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "我的歌单",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (loggedIn) {
                Text(
                    text = "${state.myPlaylists.size} 个",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            state.isLoading && state.myPlaylists.isEmpty() && loggedIn -> {
                repeat(3) { PlaylistRowSkeleton() }
            }
            !loggedIn -> {
                LoginPromptCard(onClick = onOpenLogin)
            }
            state.myPlaylists.isEmpty() -> {
                Text(
                    text = "暂无歌单",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            else -> {
                state.myPlaylists.forEach { playlist ->
                    PlaylistRowItem(
                        playlist = playlist,
                        onClick = { onOpenPlaylist(playlist) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginPromptCard(
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = KusicShapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "登录网易云，同步你的歌单与红心",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onClick,
                shape = KusicShapes.extraLarge,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Text("去登录")
            }
        }
    }
}

@Composable
private fun PlaylistRowItem(
    playlist: Playlist,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KusicImage(
            model = playlist.thumbCoverUrl,
            contentDescription = playlist.name,
            modifier = Modifier.size(56.dp),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildString {
                append("${playlist.trackCount} 首")
                if (playlist.playCount > 0) append(" · ${playlist.playCountText} 次播放")
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
    }
}
