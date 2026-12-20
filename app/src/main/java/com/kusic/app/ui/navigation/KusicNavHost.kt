package com.kusic.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kusic.app.AppContainer
import com.kusic.app.ui.components.MiniPlayerBar
import com.kusic.app.ui.screens.home.HomeScreen
import com.kusic.app.ui.screens.login.LoginScreen
import com.kusic.app.ui.screens.player.PlayerScreen
import com.kusic.app.ui.screens.playlist.PlaylistDetailScreen
import com.kusic.app.ui.screens.search.SearchScreen

@Composable
fun KusicNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playbackState by container.playbackController.state.collectAsStateWithLifecycle()
    val showMiniPlayer = playbackState.currentTrack != null &&
        currentRoute != "player" &&
        currentRoute != "login"

    Scaffold(
        bottomBar = {
            val track = playbackState.currentTrack
            if (showMiniPlayer && track != null) {
                MiniPlayerBar(
                    track = track,
                    isPlaying = playbackState.isPlaying,
                    onTogglePlayPause = { container.playbackController.togglePlayPause() },
                    onOpenQueue = { navController.navigate("player") },
                    onClick = { navController.navigate("player") },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(innerPadding),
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
            composable("player") {
                PlayerScreen(onBack = { navController.popBackStack() })
            }
            composable("login") {
                LoginScreen(
                    onBack = { navController.popBackStack() },
                    onLoginSuccess = { navController.popBackStack() },
                )
            }
        }
    }
}
