package com.kusic.app.data

import android.content.Context
import android.os.SystemClock
import com.kusic.app.core.network.PersistentCookieJar
import com.kusic.app.core.network.PlaybackLogs
import com.kusic.app.core.network.playbackLog
import com.kusic.app.model.Track
import com.kusic.app.player.ListeningSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.SecureRandom

class ListeningHistory(
    context: Context,
    private val auth: AuthRepository,
    private val cookies: PersistentCookieJar,
    ioScope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("listening", Context.MODE_PRIVATE)
    private val uploading = MutableStateFlow(prefs.getBoolean("upload", true))
    val enabled = uploading.asStateFlow()
    private val failed = MutableStateFlow(false)
    val uploadFailed = failed.asStateFlow()
    private var session: Upload? = null
    private var owner: Long? = null
    @Volatile private var revision = 0L
    private val pending = Channel<Event>(capacity = 24)
    private class Upload(val play: ListeningSession, val token: String, val revision: Long)
    private class Event(val upload: Upload, val seconds: Long?)

    init {
        // Keep requests ordered without ever blocking playback or persisting failed uploads.
        ioScope.launch {
            val client = PlaybackLogs()
            val deviceId by lazy {
                prefs.getString("device", null) ?: ByteArray(26).also { SecureRandom().nextBytes(it) }
                    .joinToString("") { "%02X".format(it) }
                    .also { prefs.edit().putString("device", it).apply() }
            }
            for (event in pending) {
                val upload = event.upload
                val play = upload.play
                if (!uploading.value || upload.revision != revision || play.uid != auth.user.value?.userId ||
                    upload.token != cookies.getCookie("MUSIC_U")) continue
                val result = runCatching {
                    val log = playbackLog(play.songId, play.sourceId, event.seconds)
                    client.send(log, deviceId, upload.token, cookies.getCookie("__csrf"))
                }
                if (upload.revision == revision) failed.value = result.isFailure
            }
        }
    }

    fun setEnabled(value: Boolean) {
        uploading.value = value
        if (!value) invalidate()
        prefs.edit().putBoolean("upload", value).apply()
    }

    fun accountChanged(uid: Long?) {
        if (owner == uid) return
        owner = uid
        invalidate()
    }

    private fun invalidate() {
        revision++
        session = null
        failed.value = false
        while (pending.tryReceive().isSuccess) Unit
    }

    fun start(track: Track, sourceId: Long) {
        val uid = auth.user.value?.userId ?: return
        val token = cookies.getCookie("MUSIC_U") ?: return
        if (!uploading.value || uid <= 0 || track.id <= 0) return
        val play = ListeningSession(uid, track.id, sourceId, track.durationMs, SystemClock.elapsedRealtime())
        val upload = Upload(play, token, revision)
        if (pending.trySend(Event(upload, null)).isSuccess) session = upload
        else failed.value = true
    }

    fun playing(active: Boolean) {
        session?.play?.playing(active, SystemClock.elapsedRealtime())
    }

    fun finish() {
        val upload = session ?: return
        session = null
        val seconds = upload.play.playedSeconds(SystemClock.elapsedRealtime()) ?: return
        if (pending.trySend(Event(upload, seconds)).isFailure) failed.value = true
    }
}
