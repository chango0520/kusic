package com.kusic.app.data

import com.kusic.app.core.network.NeteaseApiClient
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

private fun JsonObject.number(field: String) = (this[field] as? JsonPrimitive)?.longOrNull ?: 0L
private fun JsonObject.text(field: String) = (this[field] as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun summarizeCatalog(response: JsonObject?, albums: Boolean): String {
    if (response == null) return "没有有效响应，请检查网络"
    val code = response.number("code")
    if (code == 301L) return "301 · 请重新登录"
    if (code != 200L) return "业务码 $code · 请求未成功"
    val rows = response["data"] as? JsonArray ?: return "200 · 未找到预期的 data 列表"
    if (rows.isEmpty()) return "200 · 返回 0 条，暂不能确认字段"
    val items = rows.mapNotNull { it as? JsonObject }
    val count = items.count { it.number("id") > 0 || (!albums && (it["songInfo"] as? JsonObject)?.number("id")?.let { n -> n > 0 } == true) }
    val full = items.count { row ->
        val info = if (albums) row else (row["songInfo"] as? JsonObject) ?: row
        info.number("id") > 0 && info.text("name").isNotBlank() && if (albums) {
            info.text("picUrl").isNotBlank() && ((info["artists"] as? JsonArray)?.isNotEmpty() == true || info["artist"] is JsonObject)
        } else {
            (info["ar"] is JsonArray || info["artists"] is JsonArray) && (info["al"] is JsonObject || info["album"] is JsonObject)
        }
    }
    return "200 · 样本 ${rows.size} 条 · 有效 ID $count · 详情齐全 $full"
}

/** Read-only, explicit user gesture only. No response bodies or identifiers leave the client UI. */
class CatalogChecks(private val api: NeteaseApiClient) {
    suspend fun run(albums: Boolean, playlistId: Long?): String = withContext(Dispatchers.IO) {
        if (albums) {
            return@withContext summarizeCatalog(api.postWeApi("/weapi/album/sublist", buildJsonObject {
                put("limit", 5); put("offset", 0); put("total", true)
            }), true)
        }
        val pid = playlistId ?: return@withContext "未找到喜欢歌单，请返回首页刷新"
        // Use a real seed from the user's own playlist without fetching all its songs.
        val detail = api.postWeApi("/weapi/v6/playlist/detail", buildJsonObject {
            put("id", pid); put("n", 1); put("s", 0)
        }) ?: return@withContext "喜欢歌单未响应"
        if (detail.number("code") != 200L) return@withContext "喜欢歌单返回 ${detail.number("code")}"
        val playlist = detail["playlist"] as? JsonObject
        val seed = listOf("trackIds", "tracks").firstNotNullOfOrNull { field ->
            ((playlist?.get(field) as? JsonArray)?.firstOrNull() as? JsonObject)?.number("id")?.takeIf { it > 0 }
        } ?: return@withContext "没有可用的种子歌曲，请先收藏一首歌"
        ensureActive()
        summarizeCatalog(api.postWeApi("/weapi/playmode/intelligence/list",buildJsonObject {
            put("songId",seed); put("playlistId",pid); put("startMusicId",seed)
            put("type","fromPlayOne"); put("count",3)
        }), false)
    }
}
