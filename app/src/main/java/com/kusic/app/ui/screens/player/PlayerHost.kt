package com.kusic.app.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.ui.components.*
import kotlinx.coroutines.flow.*

@Composable
internal fun PlayerHost(expanded: Boolean, showTabs: Boolean, onArtist: (Long)->Unit, onAlbum: (Long)->Unit, expand: (Boolean) -> Unit) {
    val vm: PlayerViewModel = viewModel()
    val ui: Triple<com.kusic.app.model.Track?,Boolean,Boolean>? by remember(vm) { vm.state.map { Triple(it.playback.currentTrack,it.playback.isPlaying || it.playback.pendingPlay,it.playback.isBuffering) }
        .distinctUntilChanged() }.collectAsStateWithLifecycle(null)
    val track = ui?.first ?: return
    var buffering by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(track.id,ui?.third) {
        if (ui?.third==true) kotlinx.coroutines.delay(250)
        buffering=ui?.third==true
    }
    val view = LocalView.current
    DisposableEffect(expanded) {
        val activity = view.context as? android.app.Activity
        val bars = activity?.let { androidx.core.view.WindowCompat.getInsetsController(it.window,view) }
        val light = bars?.isAppearanceLightStatusBars == true
        val nav = bars?.isAppearanceLightNavigationBars == true
        if (expanded) { bars?.isAppearanceLightStatusBars=false; bars?.isAppearanceLightNavigationBars=false }
        onDispose { if(expanded) { bars?.isAppearanceLightStatusBars=light; bars?.isAppearanceLightNavigationBars=nav } }
    }
    val focus = LocalFocusManager.current
    var queue by remember { mutableStateOf(false) }
    var lyrics by rememberSaveable { mutableStateOf(false) }
    val target = if (expanded) 1f else 0f
    var drag by remember { mutableStateOf<Float?>(null) }
    val settle = remember { Animatable(target) }
    LaunchedEffect(target, drag == null) {
        if (drag == null) settle.animateTo(target, tween(if (expanded) 420 else 330))
    }
    val p = drag ?: settle.value
    val l by animateFloatAsState(if (lyrics) 1f else 0f, tween(370), label = "lyrics")
    BackHandler(expanded) { expand(false) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val lift by animateDpAsState(if (showTabs) com.kusic.app.ui.navigation.TabBarHeight else 0.dp,
        tween(280), label = "miniPlayerInset")
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val tone = artworkColor(track.thumbCoverUrl)
    val surface = MaterialTheme.colorScheme.background
    val barColor = lerp(MaterialTheme.colorScheme.surface, tone, if (surface.luminance() < .35f) .40f else .09f)
    val large = p > .05f && !lyrics
    if (large && expanded) WarmArtwork(vm)
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        val travel = with(density) { height.toPx() * .72f }
        val speed = with(density) { 650.dp.toPx() }
        val vertical = rememberDraggableState { dy -> drag = ((drag ?: settle.value) - dy / travel).coerceIn(0f,1f) }
        val spread = com.kusic.app.ui.waveSpread(p)
        val inset = 12.dp * (1f - spread)
        val panelWidth = width - inset * 2
        val miniY = height - bottom - lift - 80.dp
        val panelTop = miniY * (1f - p)
        val panelHeight = height - panelTop - (bottom + lift + 12.dp) * (1f - spread)
        val topRadius = 26.dp * (1f - p)
        val shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius,
            bottomStart = 26.dp * (1f - spread), bottomEnd = 26.dp * (1f - spread))
        var available by remember(width,height) { mutableStateOf((height-top-bottom-280.dp).coerceAtLeast(1.dp)) }
        val side = minOf(width * .85f, 360.dp, (available-32.dp).coerceAtLeast(1.dp))
        val endSize = side + (40.dp-side)*l
        val size = 48.dp + (endSize-48.dp)*p
        val left = (width-side)/2
        val y = top + 56.dp + (available-side)*.47f
        val imgX = left + (56.dp-left)*l
        val imgY = y + (top+8.dp-y)*l
        val open = { focus.clearFocus(); expand(true) }
        var dx by remember { mutableFloatStateOf(0f) }
        val swipe = Modifier.draggable(rememberDraggableState { dx += it }, Orientation.Horizontal,
            onDragStopped = { v ->
                if (kotlin.math.abs(dx)>speed*.08f || kotlin.math.abs(v)>speed) {
                    if ((if (kotlin.math.abs(v)>speed) v else dx)<0) vm.playNext() else vm.playPrevious()
                }
                dx = 0f
            })
        val pull = Modifier.draggable(vertical, Orientation.Vertical,
            onDragStopped = { velocity ->
                val fraction = drag ?: settle.value
                settle.snapTo(fraction)
                val show = com.kusic.app.ui.expandAfterDrag(fraction, velocity, speed)
                drag = null
                if (show) open() else expand(false)
            })
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = lift + bottom).fillMaxWidth().height(116.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent,surface))))
        Surface(Modifier.offset(x=inset,y=panelTop).size(panelWidth,panelHeight)
            .then(if (lyrics && expanded) Modifier else pull), shape=shape, color=lerp(barColor, tone, spread), contentColor=MaterialTheme.colorScheme.onSurface, shadowElevation=5.dp*(1-spread)) {
            Box(Modifier.fillMaxSize()) {
                if (p < .26f) Box(Modifier.graphicsLayer { alpha=(1-4*p).coerceAtLeast(0f) }.then(swipe)) {
                    MiniPlayerBar(track,ui?.second==true,vm,{queue=true},open)
                }
                if (p > 0f) Box(Modifier.requiredSize(width,height).graphicsLayer {
                    alpha = (p / .40f).coerceAtMost(1f)
                }) {
                    MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFBBC6FF),onSurfaceVariant=Color(0xFFD5D6DE))) {
                        CompositionLocalProvider(LocalContentColor provides Color.White) {
                            PlayerScreen(onArtist, onAlbum, lyrics,{ lyrics=it }, if (lyrics && expanded) pull else Modifier,
                                Modifier.onSizeChanged { available = with(density) { it.height.toDp() } },tone,vm) { expand(false) }
                        }
                    }
                }
            }
        }
        val zoom by animateFloatAsState(if (ui?.second==true || buffering) 1f else .95f,tween(270),label="artScale")
        Box(Modifier.offset(x=22.dp+(imgX-22.dp)*p,y=miniY+10.dp+(imgY-miniY-10.dp)*p)
            .size(size).graphicsLayer { translationX=dx*.45f; scaleX=1f+(zoom-1f)*p*(1-l); scaleY=scaleX }.then(pull).then(swipe)
            .clip(RoundedCornerShape(12.dp+10.dp*p*(1-l)))
            .clickable(interactionSource=remember { androidx.compose.foundation.interaction.MutableInteractionSource() },indication=null) {
                if (p<.5f) open() else lyrics=!lyrics
            }) {
            PlayerArtwork(track, large)
            if (buffering) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp),color=Color.White)
        }
    }
    if (queue) {
        val items by remember(vm) { vm.state.map { it.playback.queue to it.playback.playMode }
            .distinctUntilChanged() }.collectAsStateWithLifecycle(vm.state.value.playback.let { it.queue to it.playMode })
        val heart by remember(vm) { vm.state.map { it.playback.heartMode }.distinctUntilChanged() }.collectAsStateWithLifecycle(vm.state.value.playback.heartMode)
        val fm by remember(vm) { vm.state.map { it.playback.fmMode }.distinctUntilChanged() }.collectAsStateWithLifecycle(vm.state.value.playback.fmMode)
        QueueBottomSheet(items.first, track.id, items.second, vm::selectTrack, vm::cyclePlayMode, tone, heart, fm) { queue = false }
    }
}
