package com.kusic.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kusic.app.AppContainer
import com.kusic.app.model.Playlist
import com.kusic.app.ui.screens.home.*
import com.kusic.app.ui.screens.search.SearchScreen
import com.kusic.app.ui.theme.KusicMotion
import kotlinx.coroutines.launch

internal val TabBarHeight = 66.dp

private enum class MainTab(val title: String, val icon: ImageVector) {
    Home("首页", Icons.Rounded.Home),
    Search("搜索", Icons.Rounded.Search),
    Library("我的", Icons.Rounded.Person),
}

@Composable
internal fun MainTabs(
    container: AppContainer,
    expanded: Boolean,
    onOpenPlayer: () -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenDaily: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenLogin: () -> Unit,
    home: HomeViewModel = viewModel(),
) {
    var selected by rememberSaveable { mutableStateOf(MainTab.Home) }
    val pages = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val state by home.state.collectAsStateWithLifecycle()
    val snacks = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val message: (String) -> Unit = { text -> scope.launch { snacks.showSnackbar(text) } }
    LaunchedEffect(home, state.user?.userId) { home.onVisible() }
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let {
            snacks.showSnackbar(it)
            home.clearError()
        }
    }
    fun select(tab: MainTab) {
        focus.clearFocus()
        selected = tab
    }
    BackHandler(!expanded && selected != MainTab.Home) { select(MainTab.Home) }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = selected,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(280)) { direction * it / 8 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { -direction * it / 10 } + fadeOut(tween(140)))
                },
                label = "mainPages",
            ) { tab ->
                pages.SaveableStateProvider(tab.name) {
                    when (tab) {
                        MainTab.Home -> HomeScreen(container, home, state, onOpenPlayer, onOpenDaily, onOpenRecent, onOpenPlaylist, message)
                        MainTab.Search -> SearchScreen(onOpenArtist, onOpenAlbum, message, onOpenPlayer = onOpenPlayer)
                        MainTab.Library -> LibraryScreen(home, state, onOpenAlbum, onOpenSettings, onOpenRecent, onOpenPlaylist, onOpenLogin)
                    }
                }
            }
            SnackbarHost(snacks, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
        }
        TabBar(selected, ::select)
    }
}

@Composable
private fun TabBar(selected: MainTab, select: (MainTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(TabBarHeight).background(colors.surface).selectableGroup()) {
        MainTab.entries.forEach { tab ->
            val active = selected == tab
            val progress by animateFloatAsState(if (active) 1f else 0f, KusicMotion.crispSpring(), label = "tabIcon")
            val tint by animateColorAsState(if (active) colors.primary else colors.onSurfaceVariant, label = "tabTint")
            Column(
                Modifier.weight(1f).fillMaxHeight().selectable(active, role = Role.Tab) { select(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.size(56.dp, 32.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress; scaleX = .55f + .45f * progress }
                        .background(colors.primary.copy(alpha = .12f), CircleShape))
                    Icon(tab.icon, null, Modifier.size(24.dp).graphicsLayer {
                        scaleX = .92f + .08f * progress; scaleY = scaleX
                    }, tint = tint)
                }
                Text(tab.title, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
            }
        }
    }
}
