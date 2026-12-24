package com.kusic.app.ui.screens.search
import com.kusic.app.model.Category
import com.kusic.app.ui.screens.catalog.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.key
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.layout.imePadding
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.ui.components.KusicImage
import com.kusic.app.ui.components.TrackRow
import com.kusic.app.ui.components.TrackRowSkeleton
import com.kusic.app.ui.theme.KusicMotion
import com.kusic.app.ui.theme.KusicShapes

private enum class SearchContentState {
    Idle,
    Searching,
    Empty,
    Results,
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    openArtist: (Long)->Unit,
    openAlbum: (Long)->Unit,
    viewModel: SearchViewModel = viewModel(),
    onBack: () -> Unit = {},
    onOpenPlayer: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val contentState = when {
        state.isSearching -> SearchContentState.Searching
        !state.hasSearched -> SearchContentState.Idle
        state.page.songs.isEmpty() && state.page.cards.isEmpty() -> SearchContentState.Empty
        else -> SearchContentState.Results
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "返回",
                )
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = "搜索歌曲、歌手或专辑",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.onQueryChange("") },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        val scroll = key(state.query) { Category.entries.map { rememberLazyListState() } }
        if (state.hasSearched) {
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp), horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Category.entries.forEach { kind ->
                    FilterChip(selected=state.category==kind, onClick={viewModel.select(kind)}, label={Text(kind.title)})
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (contentState) {
                SearchContentState.Idle -> {
                    val trimmed = state.query.trim()
                    if (trimmed.isNotEmpty()) {
                        val suggestion = state.suggestion
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = navBottom + 96.dp),
                        ) {
                            item(key = "search_direct") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.search(trimmed) }
                                        .padding(horizontal = 20.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "搜索 “$trimmed”",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            items(suggestion.keywords, key = { "kw:$it" }) { word ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.search(word) }
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = word,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (suggestion.artists.isNotEmpty()) {
                                item(key = "sug_artist_header") {
                                    Text(
                                        text = "歌手",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                    )
                                }
                                items(suggestion.artists, key = { "sug_artist:${it.id}" }) { artist ->
                                    ArtistRow(artist, openArtist)
                                }
                            }
                            if (suggestion.albums.isNotEmpty()) {
                                item(key = "sug_album_header") {
                                    Text(
                                        text = "专辑",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                    )
                                }
                                items(suggestion.albums, key = { "sug_album:${it.id}" }) { album ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { openAlbum(album.id) }
                                            .padding(horizontal = 20.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        KusicImage(
                                            model = album.thumbnail,
                                            contentDescription = album.name,
                                            modifier = Modifier.size(44.dp),
                                            shape = KusicShapes.small,
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = album.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (album.subtitle.isNotBlank()) {
                                                Text(
                                                    text = album.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            if (suggestion.songs.isNotEmpty()) {
                                item(key = "sug_song_header") {
                                    Text(
                                        text = "单曲",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                    )
                                }
                                items(suggestion.songs, key = { "sug_song:${it.id}" }) { track ->
                                    TrackRow(
                                        track = track,
                                        isCurrent = state.currentTrackId == track.id,
                                        isPlaying = state.currentTrackId == track.id && state.isPlaying,
                                        liked = track.id in state.likedSongIds,
                                        onClick = { viewModel.playSuggestedTrack(track); onOpenPlayer() },
                                        onToggleLike = { viewModel.toggleLike(track) },
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp).padding(bottom = navBottom + 92.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (state.history.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "搜索历史",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = viewModel::clearHistory) {
                                        Text("清空")
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    state.history.forEach { keyword ->
                                        InputChip(
                                            selected = false,
                                            onClick = { viewModel.search(keyword) },
                                            label = { Text(keyword, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            trailingIcon = {
                                                IconButton(onClick = { viewModel.removeHistory(keyword) }, modifier = Modifier.size(32.dp)) {
                                                    Icon(Icons.Rounded.Close, "删除 $keyword", Modifier.size(16.dp))
                                                }
                                            },
                                            shape = KusicShapes.extraLarge,
                                            colors = InputChipDefaults.inputChipColors(
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            ),
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Text(
                                        text = "搜索歌曲、歌手或专辑",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                SearchContentState.Searching -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp),
                    ) {
                        repeat(6) { TrackRowSkeleton() }
                    }
                }
                SearchContentState.Empty -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SearchOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                text = state.errorMessage ?: "没有找到相关${state.category.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (state.errorMessage != null) TextButton(onClick={viewModel.select(state.category)}) { Text("重试") }
                        }
                    }
                }
                SearchContentState.Results -> {
                    LazyColumn(
                        state = scroll[state.category.ordinal],
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = navBottom + 96.dp),
                    ) {
                        items(
                            items = state.page.songs,
                            key = { track -> track.id },
                        ) { track ->
                            TrackRow(
                                track = track,
                                isCurrent = state.currentTrackId == track.id,
                                isPlaying = state.currentTrackId == track.id && state.isPlaying,
                                liked = track.id in state.likedSongIds,
                                onClick = { viewModel.playTrack(track); onOpenPlayer() },
                                onToggleLike = { viewModel.toggleLike(track) },
                                modifier = Modifier,
                            )
                        }
                        if (state.category==Category.ARTIST) {
                            items(state.page.cards,key={it.id}) { ArtistRow(it,openArtist) }
                        } else if (state.category==Category.ALBUM) {
                            val cards = state.page.cards
                            items((cards.size+1)/2) { row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=9.dp), horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                                    AlbumTile(cards[row*2],Modifier.weight(1f),openAlbum)
                                    val right = cards.getOrNull(row*2+1)
                                    if (right==null) Spacer(Modifier.weight(1f)) else AlbumTile(right,Modifier.weight(1f),openAlbum)
                                }
                            }
                        }
                        if (state.page.next!=null) item {
                            TextButton(modifier=Modifier.fillMaxWidth(),enabled=!state.loadingMore,
                                onClick={ viewModel.select(state.category,true) }) {
                                Text(if(state.loadingMore) "加载中…" else if(state.errorMessage!=null) "重试" else "加载更多")
                            }
                        }
                    }
                }
            }
        }
    }
}
