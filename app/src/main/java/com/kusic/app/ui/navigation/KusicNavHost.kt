package com.kusic.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kusic.app.AppContainer
import com.kusic.app.ui.components.MiniPlayerBar
import com.kusic.app.ui.components.QueueBottomSheet
import com.kusic.app.ui.screens.home.HomeScreen
import com.kusic.app.ui.screens.login.LoginScreen
import com.kusic.app.ui.screens.player.PlayerScreen
import com.kusic.app.ui.screens.playlist.PlaylistDetailScreen
import com.kusic.app.ui.screens.search.SearchScreen
import com.kusic.app.ui.theme.KusicMotion
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun KusicNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playbackController = container.playbackController
    val playbackStateFlow = playbackController.state
    val currentTrack by remember {
        playbackStateFlow.map { it.currentTrack }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playbackStateFlow.value.currentTrack)
    val isPlaying by remember {
        playbackStateFlow.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playbackStateFlow.value.isPlaying)
    val queue by remember {
        playbackStateFlow.map { it.queue }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playbackStateFlow.value.queue)
    val playMode by remember {
        playbackStateFlow.map { it.playMode }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playbackStateFlow.value.playMode)

    val snackbarHostState = remember { SnackbarHostState() }
    var showGlobalQueueSheet by remember { mutableStateOf(false) }
    val showMiniPlayer = currentTrack != null &&
        currentRoute != "player" &&
        currentRoute != "login"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                slideInHorizontally(
                    animationSpec = tween(KusicMotion.MEDIUM_MS),
                ) { fullWidth -> fullWidth / 6 } +
                    fadeIn(animationSpec = tween(KusicMotion.MEDIUM_MS))
            },
            exitTransition = {
                slideOutHorizontally(
                    animationSpec = tween(KusicMotion.MEDIUM_MS),
                ) { fullWidth -> -fullWidth / 8 } +
                    fadeOut(animationSpec = tween(KusicMotion.FAST_MS))
            },
            popEnterTransition = {
                slideInHorizontally(
                    animationSpec = tween(KusicMotion.MEDIUM_MS),
                ) { fullWidth -> -fullWidth / 6 } +
                    fadeIn(animationSpec = tween(KusicMotion.MEDIUM_MS))
            },
            popExitTransition = {
                slideOutHorizontally(
                    animationSpec = tween(KusicMotion.MEDIUM_MS),
                ) { fullWidth -> fullWidth / 8 } +
                    fadeOut(animationSpec = tween(KusicMotion.FAST_MS))
            },
        ) {
            composable("home") {
                HomeScreen(
                    onOpenSearch = { navController.navigate("search") },
                    onOpenPlaylist = { playlist ->
                        val encodedName = Uri.encode(playlist.name)
                        navController.navigate("playlist/${playlist.id}/$encodedName")
                    },
                    onOpenLogin = { navController.navigate("login") },
                )
            }
            composable(
                route = "playlist/{id}/{name}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("name") { type = NavType.StringType },
                ),
            ) { entry ->
                val playlistId = entry.arguments?.getLong("id") ?: 0L
                val playlistName = entry.arguments?.getString("name").orEmpty()
                PlaylistDetailScreen(
                    playlistId = playlistId,
                    playlistName = playlistName,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("search") {
                SearchScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "player",
                enterTransition = {
                    slideInVertically(animationSpec = tween(320)) { fullHeight -> fullHeight } +
                        fadeIn(animationSpec = tween(220))
                },
                exitTransition = {
                    slideOutVertically(animationSpec = tween(260)) { fullHeight -> fullHeight } +
                        fadeOut(animationSpec = tween(180))
                },
                popEnterTransition = {
                    slideInVertically(animationSpec = tween(320)) { fullHeight -> fullHeight } +
                        fadeIn(animationSpec = tween(220))
                },
                popExitTransition = {
                    slideOutVertically(animationSpec = tween(260)) { fullHeight -> fullHeight } +
                        fadeOut(animationSpec = tween(180))
                },
            ) {
                PlayerScreen(onBack = { navController.popBackStack() })
            }
            composable("login") {
                LoginScreen(
                    onBack = { navController.popBackStack() },
                    onLoginSuccess = { navController.popBackStack() },
                )
            }
        }

        AnimatedVisibility(
            visible = showMiniPlayer,
            enter = slideInVertically(animationSpec = KusicMotion.crispSpring()) { fullHeight -> fullHeight } +
                fadeIn(animationSpec = tween(200)),
            exit = slideOutVertically(animationSpec = tween(200)) { fullHeight -> fullHeight } +
                fadeOut(animationSpec = tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val track = currentTrack
            if (track != null) {
                MiniPlayerBar(
                    track = track,
                    isPlaying = isPlaying,
                    onTogglePlayPause = { playbackController.togglePlayPause() },
                    onOpenQueue = { showGlobalQueueSheet = true },
                    onClick = { navController.navigate("player") },
                    positionMsProvider = { playbackStateFlow.value.positionMs },
                    durationMs = track.durationMs,
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showMiniPlayer) 88.dp else 16.dp),
        )

        if (showGlobalQueueSheet) {
            QueueBottomSheet(
                queue = queue,
                currentTrackId = currentTrack?.id,
                playMode = playMode,
                onSelectTrack = { track -> playbackController.selectTrack(track) },
                onCyclePlayMode = { playbackController.cyclePlayMode() },
                onDismiss = { showGlobalQueueSheet = false },
            )
        }
    }
}
