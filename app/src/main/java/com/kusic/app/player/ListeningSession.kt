package com.kusic.app.player

/** A single play, not a song ID: repeating the same song starts a fresh session. */
internal class ListeningSession(
    val uid: Long,
    val songId: Long,
    val sourceId: Long,
    private val durationMs: Long,
    startedAt: Long,
) {
    private var since: Long? = startedAt
    private var listenedMs = 0L

    // Media3 isPlaying excludes buffering and audio-focus pauses. Seeking never adds time.
    fun playing(active: Boolean, now: Long) {
        if (active == (since != null)) return
        since?.let { listenedMs += (now - it).coerceAtLeast(0L) }
        since = if (active) now else null
    }

    fun playedSeconds(now: Long): Long? {
        playing(false, now)
        val minimum = if (durationMs > 0) minOf(30_000L, durationMs / 2) else 30_000L
        return (listenedMs / 1000).takeIf { it > 0 && listenedMs >= minimum }
    }
}
