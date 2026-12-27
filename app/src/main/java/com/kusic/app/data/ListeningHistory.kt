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
    private var session: ListeningSession? = null
    private val pending = Channel<Event>(capacity = 24)
    private class Event(val play: ListeningSession, val seconds: Long?, val token: String)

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
                val play = event.play
                if (!uploading.value || play.uid != auth.user.value?.userId || event.token != cookies.getCookie("MUSIC_U")) continue
                runCatching {
                    val log = playbackLog(play.songId, play.sourceId, event.seconds)
                    client.send(log, deviceId, event.token, cookies.getCookie("__csrf"))
                }
            }
        }
    }

    fun setEnabled(value: Boolean) {
        uploading.value = value
        if (!value) session = null
        prefs.edit().putBoolean("upload", value).apply()
    }

    fun accountChanged(uid: Long?) {
        if (session?.uid != uid) session = null
    }

    fun start(track: Track, sourceId: Long) {
        val uid = auth.user.value?.userId ?: return
        val token = cookies.getCookie("MUSIC_U") ?: return
        if (!uploading.value || uid <= 0 || track.id <= 0) return
        val play = ListeningSession(uid, track.id, sourceId, track.durationMs, SystemClock.elapsedRealtime())
        session = play
        pending.trySend(Event(play, null, token))
    }

    fun playing(active: Boolean) {
        session?.playing(active, SystemClock.elapsedRealtime())
    }

    fun finish() {
        val play = session ?: return
        session = null
        val seconds = play.playedSeconds(SystemClock.elapsedRealtime()) ?: return
        val token = cookies.getCookie("MUSIC_U") ?: return
        pending.trySend(Event(play, seconds, token))
    }
}
