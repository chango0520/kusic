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
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.kusic.app.ui.screens.playlist.PlaylistDetailScreen
import com.kusic.app.ui.screens.search.SearchScreen
import com.kusic.app.ui.theme.KusicMotion
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

@Composable
fun KusicNavHost(container: AppContainer, openFromSession: Boolean, consumeSessionRequest: () -> Unit) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playbackController = container.playbackController
    val playbackStateFlow = playbackController.state
    val currentTrack by remember {
        playbackStateFlow.map { it.currentTrack }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = playbackStateFlow.value.currentTrack)
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(currentTrack) { if (currentTrack == null) expanded = false }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val openPlayer = { focus.clearFocus(); expanded = true }
    androidx.compose.runtime.LaunchedEffect(openFromSession) {
        if (openFromSession) {
            // Allow the service/queue to reconnect on cold start, but never arm a later unrelated play.
            val song = kotlinx.coroutines.withTimeoutOrNull(3000L) {
                playbackStateFlow.first { it.currentTrack != null }
            }
            if (song != null) openPlayer()
            consumeSessionRequest()
        }
    }
    val openArtist: (Long) -> Unit = { id -> navController.navigate("artist/$id") { launchSingleTop=true } }
    val openAlbum: (Long) -> Unit = { id -> navController.navigate("album/$id") { launchSingleTop=true } }
    val showMiniPlayer = currentTrack != null &&
        currentRoute != "player" &&
        (currentRoute != "login" || expanded)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize().then(if(expanded && showMiniPlayer) Modifier.clearAndSetSemantics {} else Modifier),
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
            composable("home",
                exitTransition = {
                    if (targetState.destination.route?.startsWith("playlist/") == true)
                        slideOutHorizontally(tween(330)) { -it / 10 } else null
                },
                popEnterTransition = {
                    if (initialState.destination.route?.startsWith("playlist/") == true)
                        slideInHorizontally(tween(280)) { -it / 10 } else null
                },
            ) {
                HomeScreen(
                    onOpenPlayer = openPlayer,
                    onOpenAlbum = openAlbum,
                    onOpenDaily = { navController.navigate("daily") { launchSingleTop = true } },
                    onOpenSettings = { navController.navigate("settings") },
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
                enterTransition = { slideInHorizontally(tween(330)) { it } },
                popExitTransition = { slideOutHorizontally(tween(280)) { it } },
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("name") { type = NavType.StringType },
                ),
            ) { entry ->
                val playlistId = entry.arguments?.getLong("id") ?: 0L
                val playlistName = entry.arguments?.getString("name").orEmpty()
                PlaylistDetailScreen(
                    onOpenPlayer = openPlayer,
                    playlistId = playlistId,
                    playlistName = playlistName,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("search") {
                SearchScreen(openArtist = openArtist, openAlbum = openAlbum, onOpenPlayer = openPlayer, onBack = { navController.popBackStack() })
            }
            composable(
                route = "daily",
                enterTransition = { slideInHorizontally(tween(330)) { it } },
                popExitTransition = { slideOutHorizontally(tween(280)) { it } },
            ) {
                com.kusic.app.ui.screens.daily.DailyRecommendScreen(
                    container = container,
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = openPlayer,
                )
            }
            listOf("artist", "album").forEach { kind ->
                composable("$kind/{id}", arguments=listOf(navArgument("id") { type=NavType.LongType }),
                    enterTransition={ slideInHorizontally(tween(330)) { it } },
                    popExitTransition={ slideOutHorizontally(tween(280)) { it } },
                ) { entry ->
                    com.kusic.app.ui.screens.catalog.CatalogScreen(container, kind == "artist",
                        entry.arguments?.getLong("id") ?: 0L, { navController.popBackStack() }, openPlayer, openArtist, openAlbum)
                }
            }
            composable("settings",
                enterTransition = { slideInHorizontally(tween(330)) { it } },
                popExitTransition = { slideOutHorizontally(tween(280)) { it } },
            ) { entry ->
                val owner = remember(entry) { navController.getBackStackEntry("home") }
                com.kusic.app.ui.screens.settings.SettingsScreen(
                    container = container,
                    home = androidx.lifecycle.viewmodel.compose.viewModel(viewModelStoreOwner = owner),
                    back = { navController.popBackStack() },
                    login = { navController.navigate("login") { popUpTo("home") } },
                )
            }
            composable("login") {
                LoginScreen(
                    onBack = { navController.popBackStack() },
                    onLoginSuccess = { navController.popBackStack() },
                )
            }
        }

        if (showMiniPlayer) com.kusic.app.ui.screens.player.PlayerHost(expanded,
            onArtist = { expanded=false; openArtist(it) }, onAlbum = { expanded=false; openAlbum(it) }
        ) { expanded = it }
    }
}
