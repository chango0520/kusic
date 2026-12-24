package com.kusic.app.core.network

import com.kusic.app.core.crypto.NeteaseCrypto
import com.kusic.app.core.lyric.LrcParser
import com.kusic.app.model.AudioQuality
import com.kusic.app.model.LyricLine
import com.kusic.app.model.Playlist
import com.kusic.app.model.Track
import com.kusic.app.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ResolvedSongUrl(
    val url: String,
    val actualQuality: AudioQuality,
    val sizeBytes: Long,
    val trialEndSec: Int? = null,
)

sealed interface SongUrlResult {
    data class Ready(val resolved: ResolvedSongUrl) : SongUrlResult
    data object Unavailable : SongUrlResult
    data object NetworkError : SongUrlResult
}

fun ensureHttps(url: String?): String {
    val trimmed = url?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    return if (trimmed.startsWith("http://", ignoreCase = true)) {
        "https://" + trimmed.substring(7)
    } else {
        trimmed
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.long(key: String, default: Long = 0L): Long =
    (this[key] as? JsonPrimitive)?.longOrNull ?: default

private fun JsonObject.int(key: String, default: Int = 0): Int =
    (this[key] as? JsonPrimitive)?.intOrNull ?: default

class NeteaseApiClient(private val cookieJar: PersistentCookieJar) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://music.163.com/")
                .header("Origin", "https://music.163.com")
                .build()
            chain.proceed(request)
        }
        .build()

    private val urlCache = ConcurrentHashMap<String, Pair<Long, ResolvedSongUrl>>()

    suspend fun postWeApi(path: String, payload: JsonObject): JsonObject? {
        val csrf = cookieJar.getCookie("__csrf") ?: ""
        val withCsrf = buildJsonObject {
            payload.forEach { (key, value) -> put(key, value) }
            put("csrf_token", csrf)
        }
        val encrypted = NeteaseCrypto.encryptWeApi(withCsrf.toString())
        val form = FormBody.Builder()
            .add("params", encrypted.getValue("params"))
            .add("encSecKey", encrypted.getValue("encSecKey"))
            .build()
        return execute(Request.Builder().url(BASE_WEB + path).post(form).build())
    }

    suspend fun postEApi(apiPath: String, payload: JsonObject): JsonObject? {
        val encrypted = NeteaseCrypto.encryptEApi(apiPath, payload.toString())
        val form = FormBody.Builder()
            .add("params", encrypted.getValue("params"))
            .build()
        val path = apiPath.replace("/api/", "/eapi/")
        return execute(Request.Builder().url(BASE_EAPI + path).post(form).build())
    }

    suspend fun createQrKey(): String? {
        val res = postWeApi(
            "/weapi/login/qrcode/unikey",
            buildJsonObject { put("type", 3) }
        )
        return res?.str("unikey")?.takeIf { it.isNotBlank() }
    }

    suspend fun checkQrStatus(key: String): Int {
        val res = postWeApi(
            "/weapi/login/qrcode/client/login",
            buildJsonObject {
                put("key", key)
                put("type", 3)
            }
        )
        return res?.int("code") ?: -1
    }

    suspend fun refreshUserProfile(): UserProfile? {
        val res = postWeApi("/weapi/nuser/account/get", buildJsonObject { })
        val profile = res?.get("profile") as? JsonObject
        val user = profile?.let {
            val userId = it.long("userId")
            if (userId > 0L) {
                UserProfile(
                    userId = userId,
                    nickname = it.str("nickname"),
                    avatarUrl = ensureHttps(it.str("avatarUrl")),
                    vipType = it.int("vipType"),
                )
            } else {
                null
            }
        }
        if (user == null) {
            ensureGuestCookie()
        }
        return user
    }

    suspend fun ensureGuestCookie() {
        if (!cookieJar.getCookie("MUSIC_U").isNullOrEmpty()) return
        if (!cookieJar.getCookie("MUSIC_A").isNullOrEmpty()) return
        val deviceId = UUID.randomUUID().toString().replace("-", "").uppercase(Locale.ROOT)
        val username = Base64.getEncoder()
            .encodeToString("$deviceId 1".toByteArray(Charsets.UTF_8))
        postWeApi(
            "/weapi/register/anonimous",
            buildJsonObject { put("username", username) }
        )
    }

    suspend fun getUserPlaylists(uid: Long): List<Playlist> {
        val res = postWeApi(
            "/weapi/user/playlist",
            buildJsonObject {
                put("uid", uid)
                put("limit", 100)
                put("offset", 0)
                put("includeVideo", true)
            }
        )
        val arr = res?.get("playlist") as? JsonArray ?: return emptyList()
        return arr.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val creator = obj["creator"] as? JsonObject
            Playlist(
                id = obj.long("id"),
                name = obj.str("name"),
                coverUrl = ensureHttps(obj.str("coverImgUrl").ifBlank { obj.str("picUrl") }),
                trackCount = obj.int("trackCount"),
                playCount = obj.long("playCount"),
                creatorName = creator?.str("nickname").orEmpty(),
                description = obj.str("description"),
                isMine = creator?.long("userId") == uid,
                favorites = obj.int("specialType") == 5 && creator?.long("userId") == uid,
            )
        }
    }

    suspend fun getPersonalizedPlaylists(limit: Int = 12): List<Playlist> {
        val res = postWeApi(
            "/weapi/personalized/playlist",
            buildJsonObject {
                put("limit", limit)
                put("total", true)
                put("n", 1000)
            }
        )
        val arr = res?.get("result") as? JsonArray ?: return emptyList()
        return arr.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            Playlist(
                id = obj.long("id"),
                name = obj.str("name"),
                coverUrl = ensureHttps(obj.str("picUrl").ifBlank { obj.str("coverImgUrl") }),
                trackCount = obj.int("trackCount"),
                playCount = obj.long("playCount"),
            )
        }
    }

    suspend fun getPlaylistTracks(playlistId: Long): List<Track> {
        val detail = postWeApi(
            "/weapi/v6/playlist/detail",
            buildJsonObject {
                put("id", playlistId)
                put("n", 1000)
                put("s", 8)
            }
        ) ?: return emptyList()
        val playlist = detail["playlist"] as? JsonObject ?: return emptyList()
        val ids = (playlist["trackIds"] as? JsonArray)?.mapNotNull { element ->
            (element as? JsonObject)?.long("id")?.takeIf { it > 0L }
        }.orEmpty()

        if (ids.isEmpty()) {
            val tracks = playlist["tracks"] as? JsonArray ?: return emptyList()
            return tracks.mapNotNull { element ->
                (element as? JsonObject)?.let { parseTrack(it) }
            }
        }

        return coroutineScope {
            ids.chunked(SONG_DETAIL_BATCH)
                .map { chunk -> async { fetchSongDetails(chunk) } }
                .awaitAll()
                .flatten()
        }
    }

    internal suspend fun fetchSongDetails(ids: List<Long>): List<Track> {
        val c = buildJsonArray {
            ids.forEach { id -> add(buildJsonObject { put("id", id) }) }
        }.toString()
        val res = postWeApi(
            "/weapi/v3/song/detail",
            buildJsonObject { put("c", c) }
        ) ?: return emptyList()
        val songs = res["songs"] as? JsonArray ?: return emptyList()
        return songs.mapNotNull { element ->
            (element as? JsonObject)?.let { parseTrack(it) }
        }
    }

    suspend fun getLikedSongIds(uid: Long): Set<Long> {
        val res = postWeApi(
            "/weapi/song/like/get",
            buildJsonObject { put("uid", uid) }
        )
        val arr = res?.get("ids") as? JsonArray ?: return emptySet()
        return arr.mapNotNull { element ->
            (element as? JsonPrimitive)?.longOrNull
        }.toSet()
    }

    suspend fun toggleLikeSong(trackId: Long, like: Boolean): Boolean {
        val res = postWeApi(
            "/weapi/radio/like",
            buildJsonObject {
                put("alg", "itembased")
                put("trackId", trackId)
                put("like", like)
                put("time", "3")
            }
        )
        return res?.int("code") == 200
    }

    suspend fun searchSongs(keyword: String, limit: Int = 30): List<Track> {
        val cloudPayload = buildJsonObject {
            put("s", keyword)
            put("type", 1)
            put("limit", limit)
            put("offset", 0)
            put("total", true)
        }
        extractSearchSongs(postEApi("/api/cloudsearch/pc", cloudPayload)).let {
            if (it.isNotEmpty()) return it
        }
        extractSearchSongs(postWeApi("/weapi/cloudsearch/pc", cloudPayload)).let {
            if (it.isNotEmpty()) return it
        }
        val legacyPayload = buildJsonObject {
            put("s", keyword)
            put("type", 1)
            put("limit", limit)
            put("offset", 0)
        }
        return extractSearchSongs(postWeApi("/weapi/search/get", legacyPayload))
    }

    private fun extractSearchSongs(response: JsonObject?): List<Track> {
        val result = response?.get("result") as? JsonObject ?: return emptyList()
        val songs = result["songs"] as? JsonArray ?: return emptyList()
        return songs.mapNotNull { element ->
            (element as? JsonObject)?.let { parseTrack(it) }
        }
    }

    suspend fun getLyrics(songId: Long): List<LyricLine> {
        val res = postWeApi(
            "/weapi/song/lyric",
            buildJsonObject {
                put("id", songId)
                put("lv", -1)
                put("kv", -1)
                put("tv", -1)
            }
        ) ?: return emptyList()
        val lrc = (res["lrc"] as? JsonObject)?.str("lyric") ?: ""
        val tlyric = (res["tlyric"] as? JsonObject)?.str("lyric") ?: ""
        return LrcParser.parse(lrc, tlyric)
    }

    fun invalidateSongUrl(id: Long, quality: AudioQuality) {
        urlCache.remove("${id}_${quality.name}")
    }

    suspend fun getSongUrl(songId: Long, quality: AudioQuality): ResolvedSongUrl? =
        (getSongUrlDetailed(songId, quality) as? SongUrlResult.Ready)?.resolved

    suspend fun getSongUrlDetailed(songId: Long, quality: AudioQuality): SongUrlResult =
        withContext(Dispatchers.IO) {
            val key = "${songId}_${quality.name}"
            val now = System.currentTimeMillis()
            val cached = urlCache[key]
            if (cached != null) {
                if (now - cached.first < URL_CACHE_TTL_MS) {
                    return@withContext SongUrlResult.Ready(cached.second)
                }
                urlCache.remove(key)
            }

            val result = resolveSongUrlInternal(songId, quality)
            if (result is SongUrlResult.Ready) {
                if (urlCache.size > 50) {
                    val cutoff = now - URL_CACHE_TTL_MS
                    urlCache.entries.removeIf { it.value.first < cutoff }
                    if (urlCache.size > 50) {
                        urlCache.clear()
                    }
                }
                urlCache[key] = now to result.resolved
            }
            result
        }

    private suspend fun resolveSongUrlInternal(
        songId: Long,
        quality: AudioQuality,
    ): SongUrlResult {
        val ids = "[$songId]"
        val encodeType = if (quality.prefersFlac) "flac" else "mp3"
        var responded = false

        postWeApi(
            "/weapi/song/enhance/player/url/v1",
            buildJsonObject {
                put("ids", ids)
                put("level", quality.apiLevel)
                put("encodeType", encodeType)
            }
        )?.let {
            responded = true
            extractResolvedUrl(it)?.let { resolved -> return SongUrlResult.Ready(resolved) }
        }

        for (br in listOf(320000, 128000)) {
            postWeApi(
                "/weapi/song/enhance/player/url",
                buildJsonObject {
                    put("ids", ids)
                    put("br", br)
                }
            )?.let {
                responded = true
                extractResolvedUrl(it)?.let { resolved -> return SongUrlResult.Ready(resolved) }
            }
        }

        if (quality != AudioQuality.STANDARD) {
            postWeApi(
                "/weapi/song/enhance/player/url/v1",
                buildJsonObject {
                    put("ids", ids)
                    put("level", "standard")
                    put("encodeType", "mp3")
                }
            )?.let {
                responded = true
                extractResolvedUrl(it)?.let { resolved -> return SongUrlResult.Ready(resolved) }
            }
        }
        return if (responded) SongUrlResult.Unavailable else SongUrlResult.NetworkError
    }

    private fun extractResolvedUrl(response: JsonObject): ResolvedSongUrl? {
        val data = response["data"] as? JsonArray ?: return null
        for (element in data) {
            val item = element as? JsonObject ?: continue
            val url = ensureHttps(item.str("url"))
            if (url.isBlank()) continue
            val level = item.str("level").takeIf { it.isNotBlank() }
            val br = item.long("br")
            val size = item.long("size")
            val trialEnd = (item["freeTrialInfo"] as? JsonObject)
                ?.get("end")
                ?.let { (it as? JsonPrimitive)?.intOrNull }
            return ResolvedSongUrl(
                url = url,
                actualQuality = AudioQuality.fromApiLevel(level, br),
                sizeBytes = size,
                trialEndSec = trialEnd,
            )
        }
        return null
    }

    private suspend fun execute(request: Request): JsonObject? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                json.parseToJsonElement(body) as? JsonObject
            }
        }.getOrNull()
    }

    companion object {
        const val BASE_WEB = "https://music.163.com"
        const val BASE_EAPI = "https://interface3.music.163.com"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val SONG_DETAIL_BATCH = 500
        private const val URL_CACHE_TTL_MS = 720_000L
    }
}

internal fun parseTrack(obj: JsonObject): Track {
    val id = obj.long("id")
    val name = obj.str("name")

    val artistArray = (obj["ar"] as? JsonArray) ?: (obj["artists"] as? JsonArray)
    val artists = artistArray?.mapNotNull { element ->
        (element as? JsonObject)?.str("name")?.takeIf { it.isNotBlank() }
    }?.joinToString(" / ").orEmpty()

    val album = (obj["al"] as? JsonObject) ?: (obj["album"] as? JsonObject)
    val albumId = album?.long("id") ?: 0L
    val albumName = album?.str("name").orEmpty()
    val coverUrl = ensureHttps(album?.str("picUrl"))

    val durationMs = (obj["dt"] as? JsonPrimitive)?.longOrNull ?: obj.long("duration")
    val fee = obj.int("fee")

    return Track(
        id = id,
        name = name,
        artists = artists,
        artistRefs = artistArray.artists(),
        albumId = albumId,
        albumName = albumName,
        coverUrl = coverUrl,
        durationMs = durationMs,
        fee = fee,
    )
}
