package com.kusic.app.ui.screens.playlist
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.activity.compose.BackHandler

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistName: String,
    viewModel: PlaylistDetailViewModel = viewModel(),
    onBack: () -> Unit = {},
    onOpenPlayer: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(playlistId) { viewModel.load(playlistId, playlistName) }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    val band = statusTop + with(density) { maxOf(60.dp, 22.sp.toDp() + 30.dp) }
    val edge = with(density) { band.toPx() }
    val span = with(density) { 48.dp.toPx() }
    var center by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val fold by remember(edge, span) { derivedStateOf {
        if (listState.firstVisibleItemIndex > 0) 1f else {
            com.kusic.app.ui.titleFold(edge, span, center)
        }
    } }
    val compactTitle by remember(edge, span) { derivedStateOf { fold >= .5f } }
    var filtering by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val exitFilter = {
        focus.clearFocus()
        keyboard?.hide()
        filtering = false
        viewModel.onQueryChange("")
    }
    val dismiss by rememberUpdatedState(exitFilter)
    // Observe taps without consuming the event: track clicks, scrolling and likes keep working.
    val outside = Modifier.onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(filtering) {
        if (!filtering) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (bounds.contains(down.position + origin)) return@awaitEachGesture
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.size > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                if (!change.pressed) {
                    if (change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) dismiss()
                    break
                }
            } while (true)
        }
    }
    BackHandler(enabled = filtering) { exitFilter() }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.undo.collectLatest { id ->
            val result = snackbarHostState.showSnackbar(
                message = "已从我喜欢的音乐移除", actionLabel = "撤销",
                duration = androidx.compose.material3.SnackbarDuration.Short,
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) viewModel.restore(id)
        }
    }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { message -> snackbarHostState.showSnackbar(message) }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(outside)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = band + 8.dp,
                bottom = navBottom + 96.dp,
            ),
        ) {
            item(key = "header") {
                PlaylistHeader(
                    titleModifier = Modifier.onGloballyPositioned { center = it.positionInRoot().y + it.size.height / 2f }
                        .graphicsLayer { alpha = (1f - fold / .55f).coerceIn(0f,1f) },
                    state = state,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "actions") {
                PlaylistActions(
                    state = state,
                    filtering = filtering,
                    onFilter = { filtering = true },
                    onBounds = { bounds = it },
                    onHeart = { scope.launch { if (viewModel.startHeart()) onOpenPlayer() } },
                    onPlayAll = { viewModel.playAll(); onOpenPlayer() },
                    onQueryChange = viewModel::onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (state.isLoading && state.tracks.isEmpty()) {
                items(6) { TrackRowSkeleton() }
            } else {
                item(key = "empty") {
                    val empty = state.displayedTracks.isEmpty()
                    AnimatedContent(
                        targetState = empty,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(KusicMotion.FAST_MS)) togetherWith
                                fadeOut(animationSpec = tween(KusicMotion.FAST_MS))
                        },
                        label = "playlistEmptyState",
                    ) { isEmpty ->
                        if (isEmpty) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (state.tracks.isEmpty()) "暂无歌曲" else "没有匹配的歌曲",
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        } else {
                            Spacer(Modifier.height(0.dp))
                        }
                    }
                }
                items(
                    items = state.displayedTracks,
                    key = { track -> track.id },
                ) { track ->
                    TrackRow(
                        track = track,
                        isCurrent = state.currentTrackId == track.id,
                        isPlaying = state.currentTrackId == track.id && state.isPlaying,
                        liked = track.id in state.likedSongIds,
                        onClick = { viewModel.playTrack(track); onOpenPlayer() },
                        onToggleLike = { viewModel.toggleLike(track) },
                        modifier = Modifier.animateItem(fadeInSpec = null),
                    )
                }
            }
        }

        val bg = MaterialTheme.colorScheme.background
        val face = MaterialTheme.colorScheme.surfaceContainerHigh
        Box(Modifier.fillMaxWidth().height(band + 20.dp).background(Brush.verticalGradient(
            0f to bg, (band.value / (band.value + 20)) to bg, 1f to bg.copy(alpha = 0f)
        )))
        Row(Modifier.fillMaxWidth().height(band).statusBarsPadding().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { if (filtering) exitFilter() else onBack() }) {
                Box(Modifier.size(42.dp).background(face, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ArrowBack, "返回", modifier = Modifier.size(22.dp))
                }
            }
            Surface(modifier = Modifier.graphicsLayer {
                alpha = ((fold - .35f) / .65f).coerceIn(0f, 1f)
                translationY = 6.dp.toPx() * (1 - fold)
                scaleX = .96f + fold * .04f; scaleY = scaleX
            }.then(if (!compactTitle) Modifier.clearAndSetSemantics {} else Modifier),
                shape = RoundedCornerShape(50), color = face, shadowElevation = 2.dp) {
                Text(state.name.ifBlank { playlistName }, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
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
private fun PlaylistHeader(
    titleModifier: Modifier,
    state: PlaylistDetailUiState,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                listOf(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                    Color.Transparent,
                ),
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KusicImage(
                model = state.coverUrl,
                contentDescription = state.name,
                modifier = Modifier
                    .size(116.dp)
                    .shadow(4.dp, KusicShapes.medium),
                shape = KusicShapes.medium,
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = state.name,
                    modifier = titleModifier,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.creatorName.isNotBlank()) {
                    Text(
                        text = state.creatorName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.description.isNotBlank()) {
                    Text(
                        text = state.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistActions(
    filtering: Boolean,
    onFilter: () -> Unit,
    onBounds: (Rect) -> Unit,
    state: PlaylistDetailUiState,
    onHeart: () -> Unit,
    onPlayAll: () -> Unit,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(if (filtering) 1f else 0f, tween(260), label = "filterWidth")
    val requester = remember { FocusRequester() }
    BoxWithConstraints(modifier.height(48.dp), contentAlignment = Alignment.CenterEnd) {
        if (progress < .6f) {
            Row(Modifier.align(Alignment.CenterStart).padding(end=54.dp),verticalAlignment=Alignment.CenterVertically) {
            Button(
                onClick = onPlayAll, enabled = !filtering && state.tracks.isNotEmpty(),
                shape = KusicShapes.extraLarge,
                modifier = Modifier.weight(1f, fill=false).graphicsLayer {
                    alpha = (1 - progress / .6f).coerceIn(0f,1f)
                    translationX = -12.dp.toPx() * progress
                },
            ) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.tracks.isEmpty() || state.favoriteList) "播放全部" else "播放全部 · ${state.tracks.size} 首", maxLines = 1)
            }
            if (state.favoriteList) TextButton(onClick=onHeart,
                enabled=!filtering && !state.heartLoading && state.tracks.isNotEmpty(),
                modifier=Modifier.graphicsLayer { alpha = (1f-progress/.6f).coerceIn(0f,1f) }) {
                Icon(Icons.Rounded.Favorite, null,Modifier.size(18.dp),tint=Color(0xFFE05577))
                Spacer(Modifier.width(5.dp))
                Text(if(state.heartLoading) "加载中" else "心动",maxLines=1)
            }
            }
        }
        Surface(
            modifier = Modifier.width(48.dp + (maxWidth - 48.dp) * progress).height(48.dp)
                .onGloballyPositioned { onBounds(it.boundsInRoot()) },
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            if (filtering && progress > .5f) {
                LaunchedEffect(Unit) { requester.requestFocus() }
                PlaylistFilterField(state.query, onQueryChange, requester)
            } else {
                Box(Modifier.fillMaxSize().clickable(enabled = !filtering, onClick = onFilter).padding(start=13.dp),
                    contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Rounded.Search, "在歌单中搜索", Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun PlaylistFilterField(
    query: String,
    onQueryChange: (String) -> Unit,
    requester: FocusRequester,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "在歌单中搜索",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            BasicTextField(
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().focusRequester(requester),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清空",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
