package com.kusic.app.ui.screens.catalog

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusic.app.AppContainer
import com.kusic.app.model.*
import com.kusic.app.ui.components.*
import kotlinx.coroutines.flow.*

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
                  openPlayer: () -> Unit, openArtist: (Long) -> Unit) {
    val controller = container.playbackController
    val likes by container.favorites.ids.collectAsStateWithLifecycle()
    val playing by remember(controller) { controller.state.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(null to false)
    var data by remember(id,artist) { mutableStateOf<CatalogDetail?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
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
                            Text(card.name,style=MaterialTheme.typography.titleLarge)
                            if (!artist) {
                                Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                                    card.artists.forEach { ref -> TextButton(onClick={openArtist(ref.id)}) { Text(ref.name) } }
                                    Text(card.year,style=MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (card.description.isNotBlank()) {
                                var more by remember { mutableStateOf(false) }
                                Text(card.description,Modifier.clickable { more=!more }.padding(vertical=8.dp),
                                    style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,
                                    maxLines=if(more) Int.MAX_VALUE else 2,overflow=TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item("play") {
                        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.SpaceBetween) {
                            Text(if(artist) "热门歌曲 · ${tracks.size}" else "曲目 · ${tracks.size}",style=MaterialTheme.typography.titleMedium)
                            Button(enabled=tracks.isNotEmpty(),onClick={ controller.playTrack(tracks.first(),tracks,0L); openPlayer() }) {
                                Icon(Icons.Rounded.PlayArrow,null); Text("播放全部")
                            }
                        }
                    }
                    if (tracks.isEmpty()) item { Text("暂无歌曲",Modifier.padding(24.dp)) }
                    itemsIndexed(tracks,key={_,song->song.id}) { i, song ->
                        TrackRow(track=song, isCurrent=playing.first==song.id, isPlaying=playing.second,
                            liked=song.id in likes, number=if(artist) null else i+1,
                            onClick={controller.playFromRow(song,tracks,0L); openPlayer()},
                            onToggleLike={container.favorites.toggle(song.id) { message=it }})
                    }
                }
            }
        }
        SnackbarHost(snacks,Modifier.align(Alignment.BottomCenter).padding(bottom=92.dp))
    }
}
