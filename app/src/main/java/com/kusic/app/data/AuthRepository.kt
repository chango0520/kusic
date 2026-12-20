package com.kusic.app.data

import com.kusic.app.core.network.NeteaseApiClient
import com.kusic.app.core.network.PersistentCookieJar
import com.kusic.app.core.storage.LocalStorage
import com.kusic.app.model.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AuthRepository(
    private val api: NeteaseApiClient,
    private val localStorage: LocalStorage,
    private val cookieJar: PersistentCookieJar,
) {
    private val _user = MutableStateFlow<UserProfile?>(null)
    val user: StateFlow<UserProfile?> = _user.asStateFlow()

    val isLoggedIn: Boolean
        get() = !cookieJar.getCookie("MUSIC_U").isNullOrEmpty()

    suspend fun createQrKey(): String? = api.createQrKey()

    suspend fun checkQrStatus(key: String): Int = api.checkQrStatus(key)

    suspend fun refreshProfile(): UserProfile? {
        val profile = api.refreshUserProfile()
        _user.value = profile
        return profile
    }

    suspend fun loginWithManualCookie(musicU: String): UserProfile? {
        cookieJar.setManualMusicU(musicU)
        val profile = refreshProfile()
        if (profile == null) {
            cookieJar.clearAuthCookies()
        }
        return profile
    }

    suspend fun logout() {
        cookieJar.clearAuthCookies()
        _user.value = null
    }
}
