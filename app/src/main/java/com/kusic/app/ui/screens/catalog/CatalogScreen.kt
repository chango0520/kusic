package com.kusic.app.ui.screens.catalog

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.model.*
import com.kusic.app.ui.components.*
import com.kusic.app.ui.screens.home.HomeViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@Composable
fun AlbumTile(card: CatalogCard, modifier: Modifier, open: (Long) -> Unit) {
    Column(modifier.clickable { open(card.id) }) {
        KusicImage(card.thumbnail,null,Modifier.fillMaxWidth().aspectRatio(1f),shape=RoundedCornerShape(18.dp))
        Spacer(Modifier.height(8.dp))
        Text(card.name, style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(card.subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
fun ArtistRow(card: CatalogCard, open: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { open(card.id) }.padding(horizontal=20.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        KusicImage(card.thumbnail,null,Modifier.size(54.dp),shape=CircleShape)
        Text(card.name,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        Icon(Icons.Rounded.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CatalogScreen(container: AppContainer, artist: Boolean, id: Long, back: () -> Unit,
                  openPlayer: () -> Unit, openArtist: (Long) -> Unit, openAlbum: (Long) -> Unit,
                  home: HomeViewModel, login: () -> Unit) {
    val source = if (artist) 0L else id
    val controller = container.playbackController
    val library by home.state.collectAsStateWithLifecycle()
    val uid = library.user?.userId
    val status = library.albumStatus[id]
    LaunchedEffect(id, artist, uid) {
        if (!artist && uid != null) home.checkAlbum(id)
    }
    val likes by container.favorites.ids.collectAsStateWithLifecycle()
    val playing by remember(controller) { controller.state.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(null to false)
    var data by remember(id,artist) { mutableStateOf<CatalogDetail?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable(id, artist) { mutableIntStateOf(0) }
    var albums by remember(id, artist) { mutableStateOf<List<CatalogCard>>(emptyList()) }
    var nextAlbum by remember(id, artist) { mutableStateOf<Int?>(null) }
    var albumsLoading by remember(id, artist) { mutableStateOf(false) }
    var albumsLoaded by remember(id, artist) { mutableStateOf(false) }
    var albumsFailed by remember(id, artist) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val snacks = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snacks.showSnackbar(it); message=null } }
    LaunchedEffect(id,artist,attempt) {
        if (data != null) return@LaunchedEffect
        failed = false
        try { data = container.catalog.detail(artist,id) }
        catch (e:kotlinx.coroutines.CancellationException) { throw e }
        catch (_:Exception) { failed=true }
    }
    fun loadAlbums(reset: Boolean) {
        if (!artist || albumsLoading) return
        val offset = if (reset) 0 else nextAlbum ?: return
        scope.launch {
            albumsLoading = true
            albumsFailed = false
            try {
                val page = container.catalog.artistAlbums(id, offset)
                val prev = if (reset) emptyList() else albums
                val merged = (prev + page.cards).distinctBy { it.id }
                albums = merged
                nextAlbum = page.next?.takeIf { merged.size > prev.size }
                albumsLoaded = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                albumsFailed = true
            } finally {
                albumsLoading = false
            }
        }
    }
    LaunchedEffect(id, artist, tab) {
        if (artist && tab == 1 && !albumsLoaded && !albumsLoading) loadAlbums(true)
    }
    val colors = MaterialTheme.colorScheme
    val detail = data
    val list = rememberLazyListState()
    val compact by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    Box(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(horizontal=16.dp).fillMaxWidth().height(64.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                IconButton(onClick=back,modifier=Modifier.background(colors.surfaceContainerHigh,RoundedCornerShape(16.dp))) {
                    Icon(Icons.Rounded.ArrowBack,"返回")
                }
                Surface(shape=CircleShape,color=colors.surfaceContainerHigh) {
                    Text(if(compact && detail!=null) detail.card.name else if(artist) "歌手" else "专辑",
                        Modifier.padding(horizontal=16.dp,vertical=9.dp),style=MaterialTheme.typography.titleMedium,
                        maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
            if (detail == null) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                if (failed) TextButton(onClick={attempt++}) { Text("加载失败，点击重试") } else CircularProgressIndicator()
            } else {
                val card=detail.card
                val tracks=detail.tracks
                LazyColumn(state=list, contentPadding=PaddingValues(bottom=108.dp)) {
                    item("header") {
                        Column(Modifier.fillMaxWidth().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            KusicImage(card.artwork,null,Modifier.size(if(artist) 144.dp else 192.dp),
                                shape=if(artist) CircleShape else RoundedCornerShape(22.dp))
                            Spacer(Modifier.height(14.dp))
                            Text(card.name, style = MaterialTheme.typography.titleLarge, color = colors.onSurface,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            if (!artist) {
                                Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                                    card.artists.forEach { ref -> TextButton(onClick={openArtist(ref.id)}) { Text(ref.name) } }
                                    Text(card.year,style=MaterialTheme.typography.bodySmall)
                                }
                                // Absence from a partial shelf does not mean the album isn't saved.
                                val collected = status?.collected ?: when {
                                    library.albums.any { it.id == id } -> true
                                    library.albumsLoaded && !library.albumsFailed && library.nextAlbum == null -> false
                                    else -> null
                                }
                                FilledTonalButton(
                                    enabled = status?.busy != true,
                                    onClick = {
                                        when {
                                            uid == null -> login()
                                            collected == null -> home.checkAlbum(id)
                                            else -> home.changeAlbum(card, !collected)
                                        }
                                    },
                                ) {
                                    if (status?.busy == true) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Icon(if (collected == true) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(when {
                                        uid == null -> "登录后收藏"
                                        collected == true -> "已收藏"
                                        collected == false -> "收藏专辑"
                                        status?.busy == true -> "加载中…"
                                        else -> "重试收藏状态"
                                    })
                                }
                                if (status?.failed == true) Text("操作失败，请重试", color = colors.error, style = MaterialTheme.typography.bodySmall)
                            }
                            if (card.description.isNotBlank()) {
                                var more by remember { mutableStateOf(false) }
                                Text(card.description,Modifier.clickable { more=!more }.padding(vertical=8.dp),
                                    style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,
                                    maxLines=if(more) Int.MAX_VALUE else 2,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (artist) {
                        item("tabs") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("热门歌曲") })
                                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("专辑") })
                            }
                        }
                    }
                    if (!artist || tab == 0) {
                        item("play") {
                            Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.SpaceBetween) {
                                Text(if(artist) "热门歌曲 · ${tracks.size}" else "曲目 · ${tracks.size}",style=MaterialTheme.typography.titleMedium)
                                Button(enabled=tracks.isNotEmpty(),onClick={ controller.playTrack(tracks.first(),tracks,source); openPlayer() }) {
                                    Icon(Icons.Rounded.PlayArrow,null); Text("播放全部")
                                }
                            }
                        }
                        if (tracks.isEmpty()) item { Text("暂无歌曲",Modifier.padding(24.dp)) }
                        itemsIndexed(tracks,key={_,song->song.id}) { i, song ->
                            TrackRow(track=song, isCurrent=playing.first==song.id, isPlaying=playing.second,
                                liked=song.id in likes, number=if(artist) null else i+1,
                                onClick={controller.playFromRow(song,tracks,source); openPlayer()},
                                onToggleLike={container.favorites.toggle(song.id) { message=it }})
                        }
                    } else {
                        when {
                            albumsLoading && albums.isEmpty() -> item("albums_loading") {
                                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                            albumsFailed && albums.isEmpty() -> item("albums_retry") {
                                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                    TextButton(onClick = { loadAlbums(true) }) { Text("加载失败，点击重试") }
                                }
                            }
                            albums.isEmpty() -> item("albums_empty") {
                                Text("暂无专辑", Modifier.padding(24.dp), color = colors.onSurfaceVariant)
                            }
                            else -> {
                                items((albums.size + 1) / 2, key = { row -> "album_row:${albums[row * 2].id}" }) { row ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        AlbumTile(albums[row * 2], Modifier.weight(1f), openAlbum)
                                        val right = albums.getOrNull(row * 2 + 1)
                                        if (right == null) Spacer(Modifier.weight(1f)) else AlbumTile(right, Modifier.weight(1f), openAlbum)
                                    }
                                }
                                if (nextAlbum != null || albumsFailed) item("albums_more") {
                                    TextButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !albumsLoading,
                                        onClick = { loadAlbums(false) },
                                    ) {
                                        Text(
                                            when {
                                                albumsLoading -> "加载中…"
                                                albumsFailed -> "重试"
                                                else -> "加载更多"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snacks,Modifier.align(Alignment.BottomCenter).padding(bottom=92.dp))
    }
}
