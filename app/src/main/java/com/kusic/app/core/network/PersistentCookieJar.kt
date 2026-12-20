package com.kusic.app.core.network

import com.kusic.app.core.storage.LocalStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

class PersistentCookieJar(
    private val localStorage: LocalStorage,
    private val scope: CoroutineScope,
    initialCookies: Map<String, String> = emptyMap(),
) : CookieJar {

    private val cookies = ConcurrentHashMap<String, String>()
    private val persistMutex = Mutex()

    init {
        initialCookies.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) {
                cookies[name] = value
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!isNeteaseHost(url.host)) return emptyList()
        val effective = DEFAULT_COOKIES.toMutableMap()
        effective.putAll(cookies)
        return effective.mapNotNull { (name, value) ->
            if (value.isBlank()) return@mapNotNull null
            runCatching {
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain("music.163.com")
                    .path("/")
                    .build()
            }.getOrNull()
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        var authChanged = false
        for (cookie in cookies) {
            if (cookie.value.isBlank()) continue
            val previous = this.cookies.put(cookie.name, cookie.value)
            if (cookie.name in AUTH_COOKIE_NAMES && previous != cookie.value) {
                authChanged = true
            }
        }
        if (authChanged) {
            persist()
        }
    }

    fun getCookie(name: String): String? = cookies[name]?.takeIf { it.isNotBlank() }

    fun setManualMusicU(musicU: String) {
        val trimmed = musicU.trim()
        if (trimmed.isBlank()) return
        val value = if (trimmed.startsWith("MUSIC_U=")) {
            trimmed.substringAfter("MUSIC_U=").substringBefore(";").trim()
        } else {
            trimmed
        }
        if (value.isBlank()) return
        cookies["MUSIC_U"] = value
        persist()
    }

    fun clearAuthCookies() {
        cookies.remove("MUSIC_U")
        cookies.remove("__csrf")
        scope.launch {
            persistMutex.withLock {
                localStorage.clearSession()
            }
        }
    }

    private fun persist() {
        scope.launch {
            persistMutex.withLock {
                localStorage.saveSessionCookies(cookies.toMap())
            }
        }
    }

    private fun isNeteaseHost(host: String): Boolean =
        host == "music.163.com" || host.endsWith(".music.163.com")

    companion object {
        private val DEFAULT_COOKIES = mapOf(
            "os" to "pc",
            "appver" to "3.0.18.203152",
            "channel" to "netease",
        )
        private val AUTH_COOKIE_NAMES = setOf("MUSIC_U", "__csrf", "MUSIC_A")
    }
}
