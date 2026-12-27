package com.kusic.app.core.network

import com.kusic.app.model.*
import com.kusic.app.player.HeartCandidate
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.ZoneOffset

private fun JsonObject.number(k: String) = (get(k) as? JsonPrimitive)?.longOrNull ?: 0L
private fun JsonObject.text(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonArray?.artists() = this.orEmpty().filterIsInstance<JsonObject>().mapNotNull {
    val id = it.number("id")
    val name = it.text("name")
    if (id > 0 && name.isNotBlank()) ArtistRef(id, name) else null
}.distinctBy { it.id }

internal fun JsonObject.card(): CatalogCard? {
    val id = number("id")
    if (id <= 0 || text("name").isBlank()) return null
    val refs = (get("artists") as? JsonArray).artists().ifEmpty {
        (get("artist") as? JsonObject)?.let { JsonArray(listOf(it)).artists() }.orEmpty()
    }
    val year = number("publishTime").takeIf { it > 0 }?.let {
        Instant.ofEpochMilli(it).atOffset(ZoneOffset.ofHours(8)).year.toString()
    }.orEmpty()
    return CatalogCard(id, text("name"), ensureHttps(text("picUrl").ifBlank { text("img1v1Url") }),
        refs, year, text("briefDesc").ifBlank { text("description") })
}

internal fun JsonArray.tracks() = filterIsInstance<JsonObject>().mapNotNull { row ->
    val song = row["songInfo"] as? JsonObject ?: row
    if (song.number("id") > 0 && song.text("name").isNotBlank()) parseTrack(song) else null
}.distinctBy { it.id }

internal fun JsonObject.recentTracks(): List<Track> {
    val rows = requireNotNull((get("data") as? JsonObject)?.get("list") as? JsonArray)
    return JsonArray(rows.mapNotNull { (it as? JsonObject)?.get("data") as? JsonObject }).tracks()
}

internal fun JsonObject.subscription(): Boolean? {
    val value = (get("isSub") ?: get("subscribed")) as? JsonPrimitive ?: return null
    return value.booleanOrNull ?: when (value.intOrNull) {
        1 -> true
        0 -> false
        else -> null
    }
}

internal fun JsonArray.heartCandidates(): List<HeartCandidate> = filterIsInstance<JsonObject>().mapNotNull { row ->
    val song = row["songInfo"] as? JsonObject ?: row
    if (song.number("id") > 0 && song.text("name").isNotBlank()) {
        HeartCandidate(
            track = parseTrack(song),
            recommended = (row["recommended"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    } else null
}.distinctBy { it.track.id }

internal fun JsonArray.personalizedNewSongs(): List<Track> = filterIsInstance<JsonObject>().mapNotNull { row ->
    val song = row["song"] as? JsonObject ?: return@mapNotNull null
    if (song.number("id") <= 0L || song.text("name").isBlank()) return@mapNotNull null
    val parsed = parseTrack(song)
    val fallbackCover = ensureHttps(row.text("picUrl"))
    if (parsed.coverUrl.isBlank() && fallbackCover.isNotBlank()) {
        parsed.copy(coverUrl = fallbackCover)
    } else {
        parsed
    }
}.distinctBy { it.id }

internal fun JsonObject.parseSuggestion(query: String): SearchSuggestion {
    val result = this["result"] as? JsonObject ?: return SearchSuggestion()
    val artists = (result["artists"] as? JsonArray).orEmpty()
        .filterIsInstance<JsonObject>()
        .mapNotNull { it.card() }
        .distinctBy { it.id }
        .take(4)
    val albums = (result["albums"] as? JsonArray).orEmpty()
        .filterIsInstance<JsonObject>()
        .mapNotNull { it.card() }
        .distinctBy { it.id }
        .take(4)
    val songs = (result["songs"] as? JsonArray)?.tracks()?.take(4).orEmpty()
    val trimmed = query.trim()
    val keywords = linkedSetOf<String>()
    artists.forEach { if (it.name.isNotBlank() && !it.name.equals(trimmed, ignoreCase = true)) keywords.add(it.name) }
    songs.forEach { if (it.name.isNotBlank() && !it.name.equals(trimmed, ignoreCase = true)) keywords.add(it.name) }
    albums.forEach { if (it.name.isNotBlank() && !it.name.equals(trimmed, ignoreCase = true)) keywords.add(it.name) }
    return SearchSuggestion(
        keywords = keywords.take(4),
        artists = artists,
        albums = albums,
        songs = songs,
    )
}

private fun JsonObject?.checked() = this?.takeIf { it.number("code") == 200L } ?: error("catalog unavailable")

class Catalog(private val api: NeteaseApiClient) {
    suspend fun search(word: String, kind: Category, offset: Int): CatalogPage = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("s", word); put("type", kind.type); put("offset", offset); put("limit", 30); put("total", true)
        }
        val requests = listOf<suspend () -> JsonObject?>(
            { api.postEApi("/api/cloudsearch/pc", payload) },
            { api.postWeApi("/weapi/cloudsearch/pc", payload) },
            { api.postWeApi("/weapi/search/get", payload) },
        )
        var valid = false
        for (fetch in requests) {
            ensureActive()
            val res = fetch() ?: continue
            if (res.number("code") != 200L) continue
            val result = res["result"] as? JsonObject ?: continue
            valid = true
            val rows = result[kind.field] as? JsonArray ?: continue
            val next = (offset + rows.size).takeIf { rows.size >= 30 }
            if (kind == Category.SONG) return@withContext CatalogPage(songs = rows.tracks(), next = next)
            return@withContext CatalogPage(cards = rows.filterIsInstance<JsonObject>().mapNotNull { it.card() }.distinctBy { it.id }, next = next)
        }
        check(valid)
        CatalogPage()
    }

    suspend fun suggest(keyword: String): SearchSuggestion = withContext(Dispatchers.IO) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return@withContext SearchSuggestion()
        val root = api.postWeApi("/weapi/search/suggest/web", buildJsonObject { put("s", trimmed) })
            ?: return@withContext SearchSuggestion()
        if (root.number("code") != 200L) return@withContext SearchSuggestion()
        val raw = root.parseSuggestion(trimmed)
        val missingCoverIds = raw.songs.filter { it.coverUrl.isBlank() }.map { it.id }
        if (missingCoverIds.isEmpty()) return@withContext raw
        val detailsById = runCatching { api.fetchSongDetails(missingCoverIds) }
            .getOrDefault(emptyList())
            .associateBy { it.id }
        if (detailsById.isEmpty()) return@withContext raw
        raw.copy(songs = raw.songs.map { song -> detailsById[song.id] ?: song })
    }

    suspend fun detail(artist: Boolean, id: Long): CatalogDetail = withContext(Dispatchers.IO) {
        val kind = if (artist) "artist" else "album"
        val root = api.postWeApi("/weapi/v1/$kind/$id", buildJsonObject {}).checked()
        val info = requireNotNull((root[kind] as? JsonObject)?.card()?.takeIf { it.id == id })
        val songs = (root[if (artist) "hotSongs" else "songs"] as? JsonArray)?.tracks().orEmpty()
        CatalogDetail(info, if (artist) songs else songs.map {
            it.copy(albumId=id, albumName=info.name, coverUrl=it.coverUrl.ifBlank { info.image })
        })
    }

    suspend fun artistAlbums(artistId: Long, offset: Int, limit: Int = 20): CatalogPage = withContext(Dispatchers.IO) {
        val root = api.postWeApi("/weapi/artist/albums/$artistId", buildJsonObject {
            put("limit", limit); put("offset", offset); put("total", true)
        }).checked()
        val rows = (root["hotAlbums"] as? JsonArray).orEmpty()
        val cards = rows.filterIsInstance<JsonObject>().mapNotNull { it.card() }.distinctBy { it.id }
        val hasMore = (root["more"] as? JsonPrimitive)?.booleanOrNull ?: (rows.size >= limit)
        CatalogPage(
            cards = cards,
            next = (offset + rows.size).takeIf { rows.isNotEmpty() && hasMore },
        )
    }

    suspend fun dailyRecommendations(): List<Track> = withContext(Dispatchers.IO) {
        val root = api.postWeApi("/weapi/v3/discovery/recommend/songs", buildJsonObject {}).checked()
        val data = root["data"] as? JsonObject
        (data?.get("dailySongs") as? JsonArray)?.tracks().orEmpty()
    }

    suspend fun personalFm(): List<Track> = withContext(Dispatchers.IO) {
        val fmRoot = api.postWeApi("/weapi/v1/radio/get", buildJsonObject {})
        val fmTracks = if (fmRoot?.number("code") == 200L) {
            (fmRoot["data"] as? JsonArray)?.tracks().orEmpty()
        } else {
            emptyList()
        }
        fmTracks.ifEmpty { newSongs() }
    }

    suspend fun newSongs(): List<Track> = withContext(Dispatchers.IO) {
        val fallbackRoot = api.postWeApi("/weapi/personalized/newsong", buildJsonObject {
            put("type", "recommend"); put("limit", 12); put("areaId", 0)
        })
        if (fallbackRoot?.number("code") == 200L) {
            (fallbackRoot["result"] as? JsonArray)?.personalizedNewSongs().orEmpty()
        } else {
            emptyList()
        }
    }

    suspend fun recentSongs(): List<Track> = withContext(Dispatchers.IO) {
        api.postWeApi("/weapi/play-record/song/list", buildJsonObject { put("limit", 300) })
            .checked().recentTracks()
    }

    suspend fun albumCollected(id: Long): Boolean? = withContext(Dispatchers.IO) {
        api.postWeApi("/weapi/album/detail/dynamic", buildJsonObject { put("id", id) })
            .checked().subscription()
    }

    suspend fun setAlbumCollected(id: Long, collect: Boolean) = withContext(Dispatchers.IO) {
        val action = if (collect) "sub" else "unsub"
        api.postWeApi("/weapi/album/$action", buildJsonObject { put("id", id) }).checked()
        Unit
    }

    suspend fun collected(offset: Int): CatalogPage = withContext(Dispatchers.IO) {
        val root = api.postWeApi("/weapi/album/sublist", buildJsonObject {
            put("limit", 20); put("offset", offset); put("total", true)
        }).checked()
        val rows = requireNotNull(root["data"] as? JsonArray)
        CatalogPage(cards = rows.filterIsInstance<JsonObject>().mapNotNull { it.card() }.distinctBy { it.id },
            next = (offset + rows.size).takeIf { rows.isNotEmpty() && ((root["hasMore"] as? JsonPrimitive)?.booleanOrNull ?: (rows.size >= 20)) })
    }

    suspend fun heartCandidates(seed: Long, playlist: Long): List<HeartCandidate> = withContext(Dispatchers.IO) {
        val root = api.postWeApi("/weapi/playmode/intelligence/list", buildJsonObject {
            put("songId",seed); put("playlistId",playlist); put("startMusicId",seed)
            put("type","fromPlayOne"); put("count",3)
        }).checked()
        requireNotNull(root["data"] as? JsonArray).heartCandidates()
    }

    suspend fun heart(seed: Long, playlist: Long): List<Track> = heartCandidates(seed, playlist).map { it.track }
}
