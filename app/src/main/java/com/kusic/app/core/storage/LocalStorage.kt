package com.kusic.app.core.storage

import android.content.Context
import com.kusic.app.model.AppSettings
import com.kusic.app.model.HeartMemory
import com.kusic.app.model.StartupCache
import com.kusic.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class LocalStorage(context: Context) {

    private val rootDir = File(context.filesDir, "kusic")
    private val playlistsDir = File(rootDir, "playlists")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun loadSessionCookies(): Map<String, String> = withContext(Dispatchers.IO) {
        readJson(File(rootDir, "session.json"), emptyMap<String, String>())
    }

    suspend fun saveSessionCookies(cookies: Map<String, String>) = withContext(Dispatchers.IO) {
        writeJson(File(rootDir, "session.json"), cookies)
    }

    suspend fun clearSession() = withContext(Dispatchers.IO) {
        runCatching { File(rootDir, "session.json").delete() }
        Unit
    }

    suspend fun loadRecent(uid: Long): List<Track> = withContext(Dispatchers.IO) {
        readJson(File(rootDir, "recent_$uid.json"), emptyList<Track>()).take(30)
    }

    suspend fun saveRecent(uid: Long, tracks: List<Track>) = withContext(Dispatchers.IO) {
        writeJson(File(rootDir, "recent_$uid.json"), tracks)
    }

    suspend fun loadHeartMemory(uid: Long): HeartMemory = withContext(Dispatchers.IO) {
        readJson(File(rootDir, "heart_memory_$uid.json"), HeartMemory())
    }

    suspend fun saveHeartMemory(uid: Long, memory: HeartMemory) = withContext(Dispatchers.IO) {
        writeJson(File(rootDir, "heart_memory_$uid.json"), memory)
    }

    suspend fun loadHistory(): List<String> = withContext(Dispatchers.IO) {
        readJson(File(rootDir, "search_history.json"), emptyList<String>())
    }

    suspend fun saveHistory(words: List<String>) = withContext(Dispatchers.IO) {
        writeJson(File(rootDir, "search_history.json"), words)
    }

    suspend fun loadSettings(): AppSettings = withContext(Dispatchers.IO) {
        readJson(File(rootDir, "settings.json"), AppSettings())
    }

    suspend fun saveSettings(settings: AppSettings) = withContext(Dispatchers.IO) {
        writeJson(File(rootDir, "settings.json"), settings)
    }

    suspend fun loadStartupCache(): StartupCache = withContext(Dispatchers.IO) {
        readJson(File(rootDir, "startup_cache.json"), StartupCache())
    }

    suspend fun saveStartupCache(cache: StartupCache, currentIndex: Int? = null) =
        withContext(Dispatchers.IO) {
            val queue = if (currentIndex != null && cache.lastQueue.isNotEmpty()) {
                val start = maxOf(0, currentIndex - 15).coerceAtMost(cache.lastQueue.size)
                val end = minOf(cache.lastQueue.size, start + 50)
                cache.lastQueue.subList(start, end).toList()
            } else {
                cache.lastQueue
            }
            writeJson(File(rootDir, "startup_cache.json"), cache.copy(lastQueue = queue))
        }

    suspend fun loadPlaylistTracks(playlistId: Long): List<Track> = withContext(Dispatchers.IO) {
        readJson(File(playlistsDir, "$playlistId.json"), emptyList<Track>())
    }

    suspend fun savePlaylistTracks(playlistId: Long, tracks: List<Track>) =
        withContext(Dispatchers.IO) {
            writeJson(File(playlistsDir, "$playlistId.json"), tracks)
        }

    private inline fun <reified T> readJson(file: File, default: T): T {
        val text = runCatching {
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        }.getOrNull() ?: return default
        return runCatching { json.decodeFromString<T>(text) }.getOrDefault(default)
    }

    private inline fun <reified T> writeJson(file: File, value: T) {
        runCatching {
            writeAtomic(file, json.encodeToString(value))
        }
    }

    private fun writeAtomic(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
