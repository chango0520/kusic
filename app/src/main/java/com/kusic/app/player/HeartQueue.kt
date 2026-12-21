package com.kusic.app.player

import com.kusic.app.model.Track

/** Keep the server order. Limit both retained history and total queue size. */
internal fun extendHeartQueue(old: List<Track>, index: Int, batch: List<Track>): List<Track> {
    if (index !in old.indices) return old
    val ids = old.mapTo(hashSetOf()) { it.id }
    val added = batch.filter { it.id > 0 && ids.add(it.id) }
    if (added.isEmpty()) return old
    return (old.drop((index - 32).coerceAtLeast(0)) + added).take(300)
}
