package com.kusic.app

import android.content.Context
import com.kusic.app.core.network.NeteaseApiClient
import com.kusic.app.core.network.PersistentCookieJar
import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.data.AuthRepository
import com.kusic.app.data.MusicRepository
import com.kusic.app.player.PlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val themes = com.kusic.app.data.ThemePreferences(appContext)
    val updates = com.kusic.app.data.ReleaseUpdates(appContext)
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val localStorage: LocalStorage = LocalStorage(appContext)
    val searchHistory by lazy { com.kusic.app.data.SearchHistory(localStorage) }
    val catalog: com.kusic.app.core.network.Catalog
    val cookieJar: PersistentCookieJar
    val apiClient: NeteaseApiClient
    val authRepository: AuthRepository
    val musicRepository: MusicRepository
    val recent: com.kusic.app.data.RecentPlays
    val heartHistory: com.kusic.app.data.HeartHistory
    val favorites: com.kusic.app.data.Favorites
    val listeningHistory: com.kusic.app.data.ListeningHistory
    val playbackController: PlaybackController

    init {
        val initialCookies = runBlocking(Dispatchers.IO) {
            localStorage.loadSessionCookies()
        }
        cookieJar = PersistentCookieJar(localStorage, appScope, initialCookies)
        apiClient = NeteaseApiClient(cookieJar)
        catalog = com.kusic.app.core.network.Catalog(apiClient)
        authRepository = AuthRepository(apiClient, localStorage, cookieJar)
        musicRepository = MusicRepository(apiClient, localStorage)
        recent = com.kusic.app.data.RecentPlays(localStorage, authRepository)
        heartHistory = com.kusic.app.data.HeartHistory(localStorage, authRepository)
        favorites = com.kusic.app.data.Favorites(authRepository, musicRepository)
        listeningHistory = com.kusic.app.data.ListeningHistory(appContext, authRepository, cookieJar, appScope)
        playbackController = PlaybackController(
            history = listeningHistory,
            catalog = catalog,
            recent = recent,
            heartHistory = heartHistory,
            context = appContext,
            musicRepository = musicRepository,
            authRepository = authRepository,
            localStorage = localStorage,
        )
    }
}
