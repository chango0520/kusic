package com.kusic.app.player

/** Main-thread per-play timer: seek and metadata changes never advance it. */
internal class ListeningClock {
    private var since: Long? = null
    private var elapsed = 0L
    private var sent = false

    fun sample(now: Long, playing: Boolean): Int? {
        if (sent) return null
        since?.let { elapsed += (now - it).coerceAtLeast(0L) }
        since = if (playing) now else null
        if (elapsed < 15_000L) return null
        sent = true
        return (elapsed / 1000L).toInt()
    }
}
