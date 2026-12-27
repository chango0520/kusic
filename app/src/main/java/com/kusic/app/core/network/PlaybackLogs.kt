package com.kusic.app.core.network

import com.kusic.app.core.crypto.NeteaseCrypto
import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal fun playbackLog(songId: Long, sourceId: Long, seconds: Long?): JsonObject {
    val source = sourceId.takeIf { it > 0 }?.toString().orEmpty()
    return buildJsonObject {
        put("action", if (seconds == null) "startplay" else "play")
        putJsonObject("json") {
            put("id", songId)
            put("type", "song")
            put("content", "id=$source")
            put("mainsite", "1")
            put("mainsiteWeb", "1")
            if (seconds != null) {
                put("time", seconds)
                put("download", 0)
                put("wifi", 0)
                put("end", "playend")
                put("source", "list")
                put("sourceId", source)
            }
        }
    }
}

/** Isolated from the web client: the log endpoint uses its own profile and a fixed login snapshot. */
internal class PlaybackLogs {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    fun send(log: JsonObject, deviceId: String, token: String, csrf: String?) {
        val path = "/api/feedback/weblog"
        val fields = buildMap {
            put("os", "osx")
            put("osver", "15.5")
            put("appver", "3.1.10.5100")
            put("channel", "netease")
            put("deviceId", deviceId)
            put("MUSIC_U", token)
            if (csrf != null) put("__csrf", csrf)
        }
        val header = buildJsonObject {
            fields.forEach { (name, value) -> put(name, value) }
            put("versioncode", "140")
            put("buildver", (System.currentTimeMillis() / 1000).toString())
            put("resolution", "1920x1080")
            put("requestId", Random.nextInt(20000000, 30000000).toString())
        }
        val payload = buildJsonObject {
            put("logs", JsonArray(listOf(log)).toString())
            put("header", header.toString())
        }
        val params = NeteaseCrypto.encryptEApi(path, payload.toString()).getValue("params")
        val request = Request.Builder()
            .url("https://clientlog.music.163.com/eapi/feedback/weblog")
            .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            .header("Cookie", fields.entries.joinToString("; ") { "${it.key}=${it.value}" })
            .post(FormBody.Builder().add("params", params).build())
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful)
            val root = Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
            check(root["code"]?.jsonPrimitive?.intOrNull == 200)
        }
    }
}
